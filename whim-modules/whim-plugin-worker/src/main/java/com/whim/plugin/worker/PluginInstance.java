package com.whim.plugin.worker;

import com.whim.plugin.sdk.PluginCallException;
import com.whim.plugin.sdk.PluginErrorCode;
import com.whim.plugin.sdk.WhimOrganizationService;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugin.sdk.service.EmployeeService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 单个安装版本的类加载器、Spring 容器和操作表，调用身份不保存在实例字段中。
 */
@Slf4j
final class PluginInstance implements AutoCloseable {
    private final ScopedValue<PluginInvocation> scope = ScopedValue.newInstance();
    private final String pluginId;
    private final JsonMapper mapper;
    private final Path directory;
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private URLClassLoader loader;
    private ValidatorFactory validation;
    private WhimPlugin plugin;
    private PluginHandlers handlers;
    private boolean closed;

    /**
     * 从校验过的归档加载入口，启动任一阶段失败时回收已分配资源。
     *
     * @param archive 宿主已完成来源核验或风险确认的归档
     * @param manifest 安装清单
     * @param channel 当前进程独占的宿主通信管道
     * @throws IOException 读取插件失败
     * @throws ClassNotFoundException 找不到入口类
     */
    PluginInstance(Path archive, JsonNode manifest, HostChannel channel) throws IOException, ClassNotFoundException {
        pluginId = manifest.get("pluginId").asString();
        // 插件 DTO 的编解码器和校验元数据随实例一起释放。
        mapper = channel.getMapper();
        directory = Files.createTempDirectory("whim-trusted-plugin-");
        boolean started = false;
        try {
            loader = new URLClassLoader(extractClassPath(archive), WhimPlugin.class.getClassLoader());
            Class<? extends WhimPlugin> entry = Class.forName(manifest.get("backendEntry").asString(), false, loader)
                    .asSubclass(WhimPlugin.class);
            if (entry.getClassLoader() != loader) {
                throw new IllegalArgumentException("插件 Java 入口必须来自当前安装包");
            }
            // 单例门面在调用时解析身份，禁止在构造、启动或关闭阶段读取用户数据。
            WhimOrganizationService organization = (name, status) -> getInvocation().getOrganizationService()
                    .getDepartments(name, status);
            EmployeeService employees = ids -> getInvocation().getEmployeeSummariesByIds(ids);
            context.setClassLoader(loader);
            context.getBeanFactory().registerSingleton("whimOrganizationService", organization);
            context.getBeanFactory().registerSingleton("whimEmployeeService", employees);
            Thread.currentThread().setContextClassLoader(loader);
            if (manifest.has("mappers")) {
                PluginMapperExecutor.registerMappers(context, manifest.get("mappers"), channel);
            }
            context.register(entry);
            context.refresh();
            plugin = context.getBean(entry);
            validation = Validation.buildDefaultValidatorFactory();
            handlers = new PluginHandlers(manifest.get("operations"), mapper, validation.getValidator());
            plugin.start(handlers);
            handlers.finishRegistration();
            started = true;
        } finally {
            if (!started) {
                close();
            }
        }
    }

    /**
     * 在独立作用域中执行一次操作，启动和关闭阶段都没有调用身份。
     *
     * @param request 宿主校验后的本次请求
     * @param channel 本次操作的通信管道
     * @return 操作结果
     */
    JsonNode invoke(JsonNode request, HostChannel channel) {
        PluginInvocation invocation = new PluginInvocation(scope, pluginId, request, channel);
        return ScopedValue.where(scope, invocation).call(() -> handlers.invoke(invocation, request.get("input")));
    }

    /**
     * 仅在本实例的有效操作中解析调用上下文。
     *
     * @return 当前操作上下文
     */
    private PluginInvocation getInvocation() {
        if (!scope.isBound()) {
            throw new PluginCallException(PluginErrorCode.OPERATION_FORBIDDEN, "只能在插件操作中访问宿主服务");
        }
        return scope.get();
    }

    /**
     * 只解压类资源及私有依赖，SDK 由父加载器提供。
     *
     * @param archive 已验证的 ZIP
     * @return 插件类路径
     * @throws IOException 归档或路径无效
     */
    private URL[] extractClassPath(Path archive) throws IOException {
        Path classes = Files.createDirectory(directory.resolve("classes"));
        List<URL> libraries = new ArrayList<>();
        libraries.add(classes.toUri().toURL());
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            for (ZipEntry item : zip.stream().filter(entry -> !entry.isDirectory()).toList()) {
                String name = item.getName();
                if (!name.startsWith("classes/") && !name.matches("lib/[A-Za-z0-9_.-]+\\.jar")) {
                    continue;
                }
                Path file = directory.resolve(name).normalize();
                if (!file.startsWith(directory)) {
                    throw new IOException("插件类路径超出临时目录");
                }
                Files.createDirectories(file.getParent());
                try (InputStream content = zip.getInputStream(item)) {
                    Files.copy(content, file);
                }
                if (name.startsWith("lib/")) {
                    libraries.add(file.toUri().toURL());
                }
            }
        }
        return libraries.toArray(URL[]::new);
    }

    /**
     * 按依赖顺序停止插件并回收资源，单项清理失败不影响其余资源释放。
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (plugin != null) {
            closeResource(plugin::stop);
        }
        closeResource(context);
        closeResource(validation);
        closeResource(loader);
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            log.warn("清理插件临时目录失败，插件标识={}，目录={}", pluginId, directory, exception);
        }
    }

    /**
     * 回收一个已构建的插件资源。
     *
     * @param resource 待关闭资源
     */
    private void closeResource(AutoCloseable resource) {
        if (resource != null) {
            try {
                resource.close();
            } catch (Exception | LinkageError exception) {
                log.warn("关闭插件资源失败，插件标识={}", pluginId, exception);
            }
        }
    }
}
