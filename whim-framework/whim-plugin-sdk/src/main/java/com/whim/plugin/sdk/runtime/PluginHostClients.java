package com.whim.plugin.sdk.runtime;

import com.whim.plugin.sdk.HostOperation;
import com.whim.plugin.sdk.HostServiceCatalog;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 按宿主公共契约注册可直接注入的 Java 接口，保留泛型响应类型。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginHostClients {
    /**
     * 为本次 Spring 应用创建服务代理。授予哪些方法始终由宿主在请求时判定。
     *
     * @param beans 插件独立的 Bean 工厂
     * @param transport 运行器管道
     */
    public static void register(ConfigurableListableBeanFactory beans, HostTransport transport) {
        JsonMapper mapper = JsonMapper.builder().build();
        beans.registerSingleton("pluginHostTransport", transport);
        for (Class<?> contract : HostServiceCatalog.getOperations().values().stream()
                .map(Method::getDeclaringClass).distinct().toList()) {
            Object client = Proxy.newProxyInstance(contract.getClassLoader(), new Class<?>[]{contract},
                    (proxy, method, arguments) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return switch (method.getName()) {
                                case "toString" -> "宿主服务代理[" + contract.getName() + "]";
                                case "hashCode" -> System.identityHashCode(proxy);
                                case "equals" -> proxy == arguments[0];
                                default -> throw new UnsupportedOperationException("未知代理方法");
                            };
                        }
                        HostOperation operation = method.getAnnotation(HostOperation.class);
                        if (operation == null) {
                            throw new UnsupportedOperationException("该方法未声明宿主授权码");
                        }
                        try {
                            JsonNode result = transport.call(operation.value(), arguments == null ? List.of() : arguments);
                            if (method.getReturnType() == void.class) {
                                return null;
                            }
                            return mapper.treeToValue(result, mapper.constructType(method.getGenericReturnType()));
                        } catch (IOException exception) {
                            throw new UncheckedIOException("调用宿主服务失败", exception);
                        }
                    });
            beans.registerSingleton(contract.getName(), client);
        }
    }
}
