package com.whim.plugin.runtime;

import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.json.module.BigNumberJacksonModule;
import com.whim.plugin.config.PluginRuntimeProperties.Database;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.sdk.PluginLifecycle;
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
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionException;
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
    private final JsonNode operations;
    private final JavaGrant grant;
    private final PluginHostServices host;
    private final JdbcTemplate jdbc;
    private final Map<String, HandlerMethod> handlers = new HashMap<>();
    private final GenericApplicationContext services = new GenericApplicationContext();
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final JsonMapper mapper = JsonMapper.builder().addModule(new BigNumberJacksonModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private final List<PluginLifecycle> listeners = new ArrayList<>();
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
        loader = new URLClassLoader(libraries.toArray(URL[]::new), PluginContext.class.getClassLoader());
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
                if (host == null || !PluginAuthentication.hasIdentity() || !grant.getServices().contains(service)) {
                    throw new AccessDeniedException("当前插件操作未获准调用此宿主服务");
                }
                return mapper.valueToTree(host.invoke(service, mapper.valueToTree(input), digest));
            };
            services.setClassLoader(loader);
            PluginHostClients.register(services.getBeanFactory(), transport);
            services.getBeanFactory().registerSingleton("pluginJsonMapper", mapper);
            services.refresh();
            context.setClassLoader(loader);
            context.setParent(services);
            context.register(entry);
            Database database = grant.getDatabase();
            if (inspect && archive.getResources().keySet().stream().anyMatch(path -> path.startsWith("database/migration/"))) {
                // 离线检查只解析 Bean、Mapper 和路由。数据源不配置连接地址，任何启动期 SQL 均会失败。
                DriverManagerDataSource disconnected = new DriverManagerDataSource();
                context.getBeanFactory().registerSingleton("dataSource", disconnected);
                context.getBeanFactory().registerSingleton("transactionManager", new JdbcTransactionManager(disconnected));
                context.registerBean(PluginPersistence.class, () -> new PluginPersistence("", main));
            } else if (database != null) {
                String prefix = database.getTablePrefix();
                if (prefix != null) {
                    // 共享连接池和事务资源，绝不把宿主数据源作为插件拥有的可销毁 Bean。
                    context.getBeanFactory().registerSingleton("dataSource", jdbc.getDataSource());
                    context.getBeanFactory().registerSingleton("transactionManager", new JdbcTransactionManager(jdbc.getDataSource()));
                } else {
                    // 已部署的独立库保持原连接。开发命令也只允许显式提供的独立库。
                    DriverManagerDataSource source = new DriverManagerDataSource("jdbc:mysql://" + database.getHost()
                            + ":" + database.getPort() + "/" + database.getSchema()
                            + "?sslMode=VERIFY_IDENTITY&connectTimeout=5000&socketTimeout=15000&allowMultiQueries=false"
                            + "&allowLoadLocalInfile=false&connectionTimeZone=UTC", database.getUsername(), database.getPassword());
                    context.getBeanFactory().registerSingleton("dataSource", source);
                    context.getBeanFactory().registerSingleton("transactionManager", new JdbcTransactionManager(source));
                }
                context.registerBean(PluginPersistence.class, () -> new PluginPersistence(prefix == null ? "" : prefix, main));
            }
            context.refresh();
            validator = context.getBean("pluginValidator", Validator.class);
            registerControllers();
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
        if (!operations.has(operation) || anonymous && (!grant.getServices().contains("plugin.public")
                || !operations.get(operation).path("transport").asString("").startsWith("public"))) {
            throw new AccessDeniedException("插件操作未登记或未公开");
        }
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(loader);
            if (anonymous || host == null) {
                return invokeController(operation, input);
            }
            UserInfo identity = host.getIdentity(pluginId, operation);
            return PluginAuthentication.invoke(identity, () -> invokeController(operation, input));
        } catch (DataAccessException | TransactionException exception) {
            throw new ServiceException("插件数据库操作失败，请核对业务状态", exception);
        } catch (ReflectiveOperationException exception) {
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
     * 先关闭业务 Bean，再释放类型缓存、私有依赖与本次加载产生的临时目录。
     */
    @Override
    public void close() {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try {
            if (loader != null) {
                thread.setContextClassLoader(loader);
            }
            for (PluginLifecycle listener : listeners.reversed()) {
                try {
                    listener.onDisable();
                } catch (RuntimeException exception) {
                    log.warn("插件停用回调失败，摘要={}", digest, exception);
                }
            }
            listeners.clear();
            handlers.clear();
            context.close();
        } finally {
            thread.setContextClassLoader(original);
            services.close();
            try {
                if (loader != null) {
                    // 仅释放本次加载的实体，不能清空同名新版本或宿主的全局映射。
                    TableInfoHelper.getTableInfos().stream().map(TableInfo::getEntityType)
                            .filter(type -> type.getClassLoader() == loader).forEach(TableInfoHelper::remove);
                    CachedIntrospectionResults.clearClassLoader(loader);
                    loader.close();
                }
                if (directory != null) {
                    FileSystemUtils.deleteRecursively(directory);
                }
            } catch (IOException exception) {
                log.warn("插件临时资源清理失败，摘要={}", digest, exception);
            }
        }
    }
}
