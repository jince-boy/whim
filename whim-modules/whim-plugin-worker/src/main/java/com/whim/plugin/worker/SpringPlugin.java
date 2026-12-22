package com.whim.plugin.worker;

import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.plugin.sdk.WhimPluginApplication;
import com.whim.plugin.sdk.config.PluginAutoConfiguration;
import com.whim.plugin.sdk.runtime.PluginAuthentication;
import com.whim.plugin.sdk.runtime.PluginHostClients;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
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
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 在已隔离的进程中装配单个 Spring 插件，通过管道调用登记的 JSON 控制器。
 */
@RequiredArgsConstructor
final class SpringPlugin implements AutoCloseable {
    private final HostChannel channel;
    private final Map<String, HandlerMethod> handlers = new HashMap<>();
    private final ClassLoader parent = SpringPlugin.class.getClassLoader();
    private final JsonMapper protocolMapper = JsonMapper.builder().build();
    private JsonMapper mapper;
    private URLClassLoader loader;
    private ConfigurableApplicationContext context;
    private Validator validator;

    /**
     * 以公共框架为父加载器启动插件，业务入口必须来自当前包的主 JAR。
     *
     * @param startup 宿主核对过的入口和操作注册表
     * @throws IOException 运行文件读取失败
     * @throws ClassNotFoundException 入口类不存在
     */
    void start(JsonNode startup) throws IOException, ClassNotFoundException {
        Path backend = Path.of("backend");
        URL main = backend.resolve("plugin.jar").toUri().toURL();
        List<URL> libraries = new ArrayList<>();
        libraries.add(main);
        try (Stream<Path> paths = Files.list(backend)) {
            for (Path path : paths.filter(file -> file.getFileName().toString().startsWith("dependency-")).sorted().toList()) {
                libraries.add(path.toUri().toURL());
            }
        }
        loader = new URLClassLoader(libraries.toArray(URL[]::new), parent);
        Thread.currentThread().setContextClassLoader(loader);
        Class<?> entry = Class.forName(startup.get("backendEntry").asString(), false, loader);
        if (entry.getClassLoader() != loader || !main.equals(entry.getProtectionDomain().getCodeSource().getLocation())) {
            throw new IllegalArgumentException("插件入口必须来自当前业务 JAR");
        }

        // 不开放监听端口。宿主只传递已核准的操作和业务参数，插件没有宿主应用的环境变量。
        SpringApplication application = new SpringApplication(entry);
        if (!entry.isAnnotationPresent(WhimPluginApplication.class)) {
            application.addPrimarySources(List.of(PluginAutoConfiguration.class));
        }
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setBannerMode(Banner.Mode.OFF);
        application.setLogStartupInfo(false);
        application.setRegisterShutdownHook(false);
        application.addInitializers(container -> {
            PluginHostClients.register(container.getBeanFactory(), channel::call);
            if (startup.has("database")) {
                PluginDataSource.configure(container, startup.get("database"), channel);
            }
        });
        context = application.run();
        if (startup.has("database")) {
            PluginDataSource.verify(context, startup.get("database").get("schema").asString());
        }
        validator = context.getBean(Validator.class);
        mapper = context.getBean(JsonMapper.class).rebuild().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setApplicationContext(context);
        mapping.afterPropertiesSet();
        for (Map.Entry<String, JsonNode> operation : startup.get("operations").properties()) {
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
                // 管道只支持明确、无额外匹配条件的接口，不能忽略请求头或媒体类型条件调用另一个方法。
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
     * 使用本次请求的身份调用插件控制器，并向宿主返回结果或业务错误。
     *
     * @param request 操作码及本次业务参数
     * @throws ReflectiveOperationException 控制器不能被调用
     * @throws IOException 结果回传失败
     */
    void handleRequest(JsonNode request) throws ReflectiveOperationException, IOException {
        try {
            JsonNode result;
            if (request.has("identity")) {
                UserInfo user = protocolMapper.treeToValue(request.get("identity"), UserInfo.class);
                result = PluginAuthentication.invoke(user, () -> invokeController(request));
            } else {
                result = invokeController(request);
            }
            channel.send(Map.of("type", "result", "data", result));
        } catch (DataAccessException | TransactionException exception) {
            // 只返回错误类别，不暴露数据库细节，也不重试可能已写入的业务操作。
            channel.send(Map.of("type", "databaseError"));
        } catch (IllegalArgumentException exception) {
            channel.send(Map.of("type", "invalid", "message", Objects.toString(exception.getMessage(), "插件参数错误")));
        }
    }

    /**
     * 调用 Spring 代理后的控制器，保留权限、事务和参数校验。
     *
     * @param request 本次业务操作
     * @return 已序列化的业务结果
     * @throws ReflectiveOperationException 控制器无法调用
     */
    private JsonNode invokeController(JsonNode request) throws ReflectiveOperationException {
        HandlerMethod handler = handlers.get(request.path("operation").asString(""));
        JsonNode input = request.path("input");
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
     * 先结束插件 Bean 的生命周期，再释放校验器和私有依赖。
     *
     * @throws IOException 关闭类加载器失败
     */
    @Override
    public void close() throws IOException {
        try {
            if (context != null) {
                context.close();
            }
        } finally {
            Thread.currentThread().setContextClassLoader(parent);
            if (loader != null) {
                loader.close();
            }
        }
    }
}
