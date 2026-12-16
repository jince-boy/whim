package com.whim.plugin.service.impl;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginCapability;
import com.whim.plugin.sdk.PluginOperationRegistry;
import com.whim.plugin.sdk.WhimOrganizationService;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugin.sdk.model.vo.EmployeeSummaryVO;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import com.whim.core.exception.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.stream.Stream;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 以独立 Spring 容器装配明确受信任的 Java 插件入口。
 */
@Service
@RequiredArgsConstructor
public class TrustedPluginJavaRuntime {

    private final PluginPackagePartService packages;
    private final PluginOrganizationService organization;
    private final JsonMapper mapper;
    private final Validator validator;

    /**
     * 校验候选包可装配并注册全部已声明操作，或者执行一个已获授权的操作。
     * 调用者须先校验管理员配置的精确摘要，以及当前调用的角色权限。
     *
     * @param installationId 安装记录主键
     * @param digest 已允许执行的安装包摘要
     * @param manifest 已校验的插件清单
     * @param grants 当前安装授权
     * @param operation 操作码；启用预检时为 null
     * @param input 当前操作的 JSON 参数
     * @return 操作返回的 JSON；预检无返回值
     */
    public JsonNode executePlugin(Long installationId, String digest, JsonNode manifest, JsonNode grants,
                                  String operation, JsonNode input) {
        String entryName = manifest.get("backendEntry").asString();
        // 只注入经过授权的门面，不向插件容器继承宿主 Bean；同一进程仍只接受可信包。
        Thread caller = Thread.currentThread();
        AtomicBoolean invoking = new AtomicBoolean();
        WhimOrganizationService organizationCapability = (name, status) -> {
            if (Thread.currentThread() != caller || !invoking.get() || !hasOrganizationGrant(grants)) {
                throw new AccessDeniedException("插件没有组织目录读取授权");
            }
            return organization.getDepartments(name, status);
        };
        try {
            Path archive = packages.getVerifiedArchive(installationId, digest);
            try {
                Path directory = Files.createTempDirectory("whim-trusted-plugin-");
                try {
                    List<URL> libraries = extractClassPath(archive, directory);
                    try (URLClassLoader loader = new URLClassLoader(libraries.toArray(URL[]::new), WhimPlugin.class.getClassLoader());
                         AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
                        Class<? extends WhimPlugin> entry = Class.forName(entryName, false, loader).asSubclass(WhimPlugin.class);
                        if (entry.getClassLoader() != loader) {
                            throw new IllegalArgumentException("插件 Java 入口必须来自当前安装包");
                        }
                        context.setClassLoader(loader);
                        context.getBeanFactory().registerSingleton("whimOrganizationService", organizationCapability);
                        context.register(entry);
                        context.refresh();
                        WhimPlugin plugin = context.getBean(entry);
                        Map<String, BiFunction<PluginCallContext, JsonNode, JsonNode>> handlers = new HashMap<>();
                        PluginOperationRegistry registry = new PluginOperationRegistry() {
                            /**
                             * 将已声明的操作绑定到类型化 Java 处理器。
                             *
                             * @param code 本地操作码
                             * @param requestType 请求类型
                             * @param responseType 响应类型
                             * @param handler 类型化处理器
                             * @param <I> 请求类型
                             * @param <O> 响应类型
                             */
                            @Override
                            public <I, O> void registerOperation(String code, Class<I> requestType, Class<O> responseType,
                                                                 BiFunction<PluginCallContext, I, O> handler) {
                                if (!manifest.get("operations").has(code) || handlers.containsKey(code)) {
                                    throw new IllegalArgumentException("插件 Java 操作未在清单声明或重复注册：" + code);
                                }
                                handlers.put(code, (call, body) -> {
                                    I request = requestType == Void.class ? null : mapper.treeToValue(body, requestType);
                                    if (request != null) {
                                        Set<ConstraintViolation<I>> violations = validator.validate(request);
                                        if (!violations.isEmpty()) {
                                            throw new ConstraintViolationException(violations);
                                        }
                                    }
                                    O response = handler.apply(call, request);
                                    return responseType == Void.class || response == null ? mapper.getNodeFactory().nullNode() : mapper.valueToTree(response);
                                });
                            }
                        };
                        try {
                            plugin.start(registry);
                            if (handlers.size() != manifest.get("operations").size()) {
                                throw new IllegalArgumentException("Java 插件须注册清单中的全部操作");
                            }
                            if (operation == null) {
                                return mapper.getNodeFactory().nullNode();
                            }
                            PluginCallContext call = new PluginCallContext() {
                                /**
                                 * 获取调用的能力授权状态。
                                 *
                                 * @param capability 宿主能力
                                 * @return 已授权时为 true
                                 */
                                @Override
                                public boolean isCapabilityGranted(PluginCapability capability) {
                                    return capability == PluginCapability.ORGANIZATION_READ && hasOrganizationGrant(grants);
                                }

                                /**
                                 * 当前 Java 运行方式不开放员工摘要。
                                 *
                                 * @param ids 员工 ID
                                 * @return 不返回数据
                                 */
                                @Override
                                public List<EmployeeSummaryVO> getEmployeeSummariesByIds(List<Long> ids) {
                                    throw new AccessDeniedException("当前插件未获员工摘要授权");
                                }

                                /**
                                 * 获取当前调用的组织目录服务。
                                 *
                                 * @return 经宿主授权的服务
                                 */
                                @Override
                                public WhimOrganizationService getOrganizationService() {
                                    return organizationCapability;
                                }
                            };
                            invoking.set(true);
                            try {
                                return handlers.get(operation).apply(call, input);
                            } finally {
                                invoking.set(false);
                            }
                        } finally {
                            plugin.stop();
                        }
                    }
                } finally {
                    try (Stream<Path> paths = Files.walk(directory)) {
                        for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(path);
                        }
                    }
                }
            } finally {
                Files.deleteIfExists(archive);
            }
        } catch (IOException | ClassNotFoundException | LinkageError exception) {
            throw new IllegalArgumentException("无法加载可信 Java 插件，请核对入口和依赖版本", exception);
        }
    }

    /**
     * 从校验后的 ZIP 解出 Java 类与插件自己的依赖，不写其他包内资源。
     *
     * @param archive 已验证摘要的 ZIP
     * @param directory 当前调用专用的临时目录
     * @return 插件类和依赖的加载位置
     * @throws IOException 读取或创建文件失败
     */
    private List<URL> extractClassPath(Path archive, Path directory) throws IOException {
        List<URL> classPath = new ArrayList<>();
        Path classes = Files.createDirectory(directory.resolve("classes"));
        classPath.add(classes.toUri().toURL());
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive.toFile())) {
            for (java.util.zip.ZipEntry item : zip.stream().filter(entry -> !entry.isDirectory()).toList()) {
                String name = item.getName();
                if (!name.startsWith("classes/") && !name.matches("lib/[A-Za-z0-9_.-]+\\.jar")) {
                    continue;
                }
                Path file = directory.resolve(name).normalize();
                if (!file.startsWith(directory)) {
                    throw new IOException("插件类路径超出临时目录");
                }
                Files.createDirectories(file.getParent());
                try (java.io.InputStream content = zip.getInputStream(item)) {
                    Files.copy(content, file);
                }
                if (name.startsWith("lib/")) {
                    classPath.add(file.toUri().toURL());
                }
            }
        }
        return classPath;
    }

    /**
     * 判断组织目录能力是否在本次已批准权限中。
     *
     * @param grants 当前授予的能力码
     * @return 已批准组织读取时为 true
     */
    private boolean hasOrganizationGrant(JsonNode grants) {
        for (JsonNode grant : grants) {
            if ("organization.read".equals(grant.asString())) {
                return true;
            }
        }
        return false;
    }
}
