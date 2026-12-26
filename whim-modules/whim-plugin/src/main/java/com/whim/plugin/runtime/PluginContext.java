package com.whim.plugin.runtime;

import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.json.module.BigNumberJacksonModule;
import com.whim.json.utils.JsonUtils;
import com.whim.plugin.database.PluginTableDatabase;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.execution.PluginAutomation;
import com.whim.plugin.runtime.execution.PluginBindings;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.runtime.host.PluginHostServices;
import com.whim.plugin.sdk.PluginDeadline;
import com.whim.plugin.sdk.PluginLifecycle;
import com.whim.plugin.sdk.PluginResourceRegistry;
import com.whim.plugin.sdk.WhimPluginApplication;
import com.whim.plugin.sdk.runtime.HostTransport;
import com.whim.plugin.sdk.runtime.PluginAuthentication;
import com.whim.plugin.sdk.runtime.PluginHostClients;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.CachedIntrospectionResults;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.util.ClassUtils;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 单一版本的运行上下文，隔离业务类、私有依赖和 Mapper，复用宿主公共服务。
 */
@Slf4j
@RequiredArgsConstructor
final class PluginContext implements AutoCloseable {
    final String digest;
    PluginBindings bindings;
    private final JsonNode operations;
    final Set<String> grants;
    final String tablePrefix;
    private final PluginHostServices host;
    private final PluginTableDatabase tables;
    private final PluginAutomation automation;
    private final Map<String, HandlerMethod> handlers = new HashMap<>();
    private final GenericApplicationContext services = new GenericApplicationContext();
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final JsonMapper mapper = JsonMapper.builder().addModule(new BigNumberJacksonModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private final List<PluginLifecycle> listeners = new ArrayList<>();
    private final List<AutoCloseable> resources = new ArrayList<>();
    private final AtomicInteger failures = new AtomicInteger();
    private boolean closed;
    private URLClassLoader loader;
    private Path directory;
    private Validator validator;

    /**
     * 将归档展开到本实例临时目录，绑定有限的父容器后建立控制器映射。
     *
     * @param archive 验证过的插件包
     * @param previous 升级前版本，普通启动时为空
     * @param installing 是否首次启用
     * @param inspect 仅在本地检查装配时禁止执行业务生命周期
     * @throws IOException 归档读取或入口加载失败
     */
    void start(JavaPluginPackage archive, String previous, boolean installing, boolean inspect) throws IOException {
        directory = Files.createTempDirectory("whim-module-");
        archive.stage(directory);
        Path backend = directory.resolve("backend");
        URL main = backend.resolve("plugin.jar").toUri().toURL();
        List<URL> libraries = new ArrayList<>();
        libraries.add(main);
        try (Stream<Path> paths = Files.list(backend)) {
            for (Path path : paths.filter(file -> file.getFileName().toString().startsWith("dependency-")).sorted().toList()) {
                libraries.add(path.toUri().toURL());
            }
        }
        loader = new PluginClassLoader(libraries.toArray(URL[]::new));
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            Class<?> entry = Class.forName(archive.getManifest().get("backendEntry").asString(), false, loader);
            if (entry.getClassLoader() != loader || !main.equals(entry.getProtectionDomain().getCodeSource().getLocation())
                    || !entry.isAnnotationPresent(WhimPluginApplication.class)) {
                throw new IllegalArgumentException("插件入口必须来自业务 JAR 并标注 @WhimPluginApplication");
            }
            // 不把宿主整个 BeanFactory 当作父容器，防止同类型 Mapper、登录上下文或路由互相覆盖。
            HostTransport transport = (service, input) -> {
                if (host == null || !PluginAuthentication.hasIdentity() || !grants.contains(service)) {
                    throw new AccessDeniedException("当前插件操作未获准调用此宿主服务");
                }
                return mapper.valueToTree(host.invoke(service, mapper.valueToTree(input), digest));
            };
            services.setClassLoader(loader);
            PluginHostClients.register(services.getBeanFactory(), transport);
            services.getBeanFactory().registerSingleton("pluginJsonMapper", mapper);
            // 让插件自己的静态工具绑定本次映射器，子容器不得覆盖宿主的全局 JSON 配置。
            services.registerBean("jsonUtilsInitializer", loader.loadClass(JsonUtils.Initializer.class.getName()), mapper);
            services.getBeanFactory().registerSingleton("pluginDeadline", (PluginDeadline) PluginExecution::checkRequestDeadline);
            services.getBeanFactory().registerSingleton("pluginResourceRegistry", (PluginResourceRegistry) this::registerResource);
            bindings = new PluginBindings(digest, grants, archive.getManifest(), loader, automation);
            bindings.registerServices(services);
            services.refresh();
            context.setClassLoader(loader);
            context.setParent(services);
            context.register(entry);
            // 没有授权业务表的插件不注册数据源、事务管理器或 Mapper。
            if (tablePrefix != null) {
                PluginPersistence.register(context, tablePrefix, main, tables);
            }
            // 父容器刷新会重置 Spring 的泛型缓存。所有 Bean 共享 Object.getClass() 的返回类型，
            // 先按宿主类型解析，避免其他容器的属性描述长期持有第一个插件的 Mapper 扫描器。
            ResolvableType.forMethodReturnType(ClassUtils.getMethod(Object.class, "getClass"));
            context.refresh();
            validator = context.getBean("pluginValidator", Validator.class);
            registerControllers();
            bindings.bindExtensions(context);
            if (inspect) {
                return;
            }
            for (PluginLifecycle listener : context.getBeanProvider(PluginLifecycle.class).orderedStream().toList()) {
                if (previous != null) {
                    listener.onUpgrade(previous);
                } else if (installing) {
                    listener.onInstall();
                }
                listeners.add(listener);
                listener.onEnable();
            }
        } catch (ClassNotFoundException | LinkageError exception) {
            throw new IOException("无法加载插件入口或私有依赖", exception);
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    /**
     * 仅登记清单中声明的实际插件控制器，停用后随上下文一起撤下。
     */
    private void registerControllers() {
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setApplicationContext(context);
        mapping.afterPropertiesSet();
        for (Map.Entry<String, JsonNode> operation : operations.properties()) {
            JsonNode route = operation.getValue();
            String method = route.get("method").asString();
            String path = route.get("path").asString();
            for (Map.Entry<RequestMappingInfo, HandlerMethod> item : mapping.getHandlerMethods().entrySet()) {
                RequestMappingInfo info = item.getKey();
                if (!info.getPatternValues().contains(path)
                        || info.getMethodsCondition().getMethods().stream().noneMatch(value -> value.name().equals(method))) {
                    continue;
                }
                HandlerMethod handler = item.getValue().createWithResolvedBean();
                // 插件仅支持明确、无额外匹配条件的接口，不能忽略请求头或媒体类型条件调用另一个方法。
                if (!AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), RestController.class)
                        || handler.getBeanType().getClassLoader() != loader
                        || handler.getMethod().getParameterCount() > 1
                        || !info.getHeadersCondition().isEmpty() || !info.getParamsCondition().isEmpty()
                        || !info.getConsumesCondition().isEmpty() || !info.getProducesCondition().isEmpty()
                        || !info.getVersionCondition().isEmpty()
                        || info.getCustomCondition() != null || handlers.putIfAbsent(operation.getKey(), handler) != null) {
                    throw new IllegalArgumentException("插件操作必须唯一映射到无参数或单个请求对象的控制器方法");
                }
            }
            if (!handlers.containsKey(operation.getKey())) {
                throw new IllegalArgumentException("插件操作缺少对应的控制器方法");
            }
        }
    }

    /**
     * 在当前请求线程执行插件控制器，恢复调用前的线程类加载器。
     *
     * @param pluginId 插件标识
     * @param operation 已授权的操作
     * @param input 操作参数
     * @param anonymous 是否为匿名入口
     * @return 普通业务结果
     */
    JsonNode invoke(String pluginId, String operation, JsonNode input, boolean anonymous) {
        if (!operations.has(operation) || anonymous && (!grants.contains("plugin.public")
                || !operations.get(operation).path("transport").asString("").startsWith("public"))) {
            throw new AccessDeniedException("插件操作未登记或未公开");
        }
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            PluginExecution.checkRequestDeadline();
            JsonNode result;
            if (anonymous) {
                result = invokeController(operation, input);
            } else {
                UserInfo identity = host.getIdentity(pluginId, operation);
                result = PluginAuthentication.invoke(identity, () -> invokeController(operation, input));
            }
            failures.set(0);
            return result;
        } catch (DataAccessException | TransactionException | ReflectiveOperationException | LinkageError exception) {
            // 仅统计运行故障，参数、业务拒绝和权限校验不触发告警。
            int count = failures.incrementAndGet();
            if (count == 1 || count % 5 == 0) {
                log.error("插件运行故障，插件={}，摘要={}，操作={}，连续次数={}，异常类型={}",
                        pluginId, digest, operation, count, exception.getClass().getSimpleName());
            }
            if (exception instanceof DataAccessException || exception instanceof TransactionException) {
                throw new ServiceException("插件数据库操作失败，请核对业务状态", exception);
            }
            throw new ServiceException("插件控制器执行失败", exception);
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    /**
     * 调用 Spring 代理后的控制器，保留权限、事务和参数校验。
     *
     * @param operation 登记操作名
     * @param input 本次业务参数
     * @return 已序列化的业务结果
     * @throws ReflectiveOperationException 控制器无法调用
     */
    private JsonNode invokeController(String operation, JsonNode input) throws ReflectiveOperationException {
        HandlerMethod handler = handlers.get(operation);
        if (handler == null || !input.isObject()) {
            throw new IllegalArgumentException("插件操作未登记或请求格式不正确");
        }
        Method method = handler.getMethod();
        Object[] arguments = new Object[method.getParameterCount()];
        if (arguments.length == 0 && !input.isEmpty()) {
            throw new IllegalArgumentException("当前插件操作不接受参数");
        }
        if (arguments.length == 1) {
            Parameter parameter = method.getParameters()[0];
            RequestParam query = AnnotatedElementUtils.findMergedAnnotation(parameter, RequestParam.class);
            if (query != null) {
                String name = query.name().isBlank() ? parameter.getName() : query.name();
                if (input.size() != 1 || !input.hasNonNull(name)) {
                    throw new IllegalArgumentException("请提供正确的查询参数");
                }
                input = input.get(name);
            }
            try {
                Object argument = mapper.treeToValue(input, mapper.constructType(parameter.getParameterizedType()));
                if (argument == null) {
                    throw new IllegalArgumentException("插件请求参数不能为空");
                }
                Set<ConstraintViolation<Object>> errors = validator.validate(argument);
                if (!errors.isEmpty()) {
                    throw new IllegalArgumentException("插件参数校验失败：" + errors.iterator().next().getMessage());
                }
                arguments[0] = argument;
            } catch (JacksonException exception) {
                throw new IllegalArgumentException("插件请求字段或类型无效");
            }
        }
        try {
            return mapper.valueToTree(method.invoke(handler.getBean(), arguments));
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            // 保留数据库和事务异常类型，避免将 SQL、库名或驱动错误当成参数提示。
            if (cause instanceof DataAccessException failure) {
                throw failure;
            }
            if (cause instanceof TransactionException failure) {
                throw failure;
            }
            // 保留协作式超时的宿主错误语义，不能把超时包装成请求参数错误。
            PluginExecution.checkRequestDeadline();
            if (cause instanceof UnauthenticatedException || cause instanceof AccessDeniedException
                    || cause instanceof DataAccessDeniedException || cause instanceof ServiceException
                    || cause instanceof IllegalArgumentException) {
                throw new IllegalArgumentException(cause.getMessage());
            }
            throw exception;
        }
    }

    /**
     * 通知运行版本即将卸载；停用的包不会为了卸载而重新执行。
     */
    void uninstall() {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            for (PluginLifecycle listener : listeners.reversed()) {
                listener.onUninstall();
            }
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    /**
     * 仅在当前实例还可接收资源时登记，防止异步任务在回收后留下新引用。
     *
     * @param resource 本实例拥有的可关闭资源
     */
    private synchronized void registerResource(AutoCloseable resource) {
        if (closed || resource == null) {
            throw new IllegalStateException("插件已关闭或资源为空");
        }
        resources.add(resource);
    }

    /**
     * 隔离每项清理错误，防止单个回调失败导致其他资源无法释放。
     *
     * @param description 资源类别
     * @param resource 待释放资源
     */
    private void release(String description, AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception | LinkageError | AssertionError exception) {
            log.warn("插件资源回收异常，摘要={}，资源={}", digest, description, exception);
        }
    }

    /**
     * 停止受管资源，再清理 Spring、映射缓存、私有依赖和临时文件。
     */
    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
        }
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            if (loader != null) {
                thread.setContextClassLoader(loader);
            }
            for (AutoCloseable resource : resources.reversed()) {
                release("登记资源", resource);
            }
            resources.clear();
            for (PluginLifecycle listener : listeners.reversed()) {
                release("停用回调", listener::onDisable);
            }
            listeners.clear();
            handlers.clear();
            release("业务上下文", context);
            release("服务上下文", services);
        } finally {
            thread.setContextClassLoader(original);
            if (loader != null) {
                // 同名新版本使用另一类加载器，不能全局清空映射和反射缓存。
                release("反射缓存", () -> CachedIntrospectionResults.clearClassLoader(loader));
                release("私有依赖", loader);
            }
            if (directory != null) {
                release("临时目录", () -> FileSystemUtils.deleteRecursively(directory));
            }
        }
    }
}
