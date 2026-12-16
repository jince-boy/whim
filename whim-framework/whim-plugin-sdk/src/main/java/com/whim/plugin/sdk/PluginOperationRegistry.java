package com.whim.plugin.sdk;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件启动时将清单中声明的操作与 Java 处理方法关联。
 */
public interface PluginOperationRegistry {

    /**
     * 为本插件的一个本地操作码注册处理方法；未声明或重复的操作码应使启动失败。
     * 运行器通过角色权限校验后，为每次调用提供独立的上下文及已绑定的请求对象。
     *
     * @param operationCode 清单 operations 中的本地操作码
     * @param requestType 请求 DTO 类型，无请求正文时使用 Void.class
     * @param responseType 返回值类型，无返回正文时使用 Void.class
     * @param handler 接收调用上下文和请求对象的业务方法，无正文对应的值为 null
     * @param <I> 请求对象类型
     * @param <O> 返回值类型
     */
    <I, O> void registerOperation(String operationCode, Class<I> requestType, Class<O> responseType,
                                  BiFunction<PluginCallContext, I, O> handler);

    /**
     * 注册返回集合、分页等泛型结果的查询，响应由处理器的返回类型推导。
     *
     * @param operationCode 清单操作码
     * @param requestType 请求类型
     * @param handler 查询处理器
     * @param <I> 请求类型
     * @param <O> 返回类型
     */
    default <I, O> void registerQuery(String operationCode, Class<I> requestType,
                                      BiFunction<PluginCallContext, I, O> handler) {
        registerOperation(operationCode, requestType, Object.class, handler::apply);
    }

    /**
     * 注册保存或删除等无响应正文的操作。
     *
     * @param operationCode 清单操作码
     * @param requestType 请求类型
     * @param handler 写入处理器
     * @param <I> 请求类型
     */
    default <I> void registerCommand(String operationCode, Class<I> requestType,
                                     BiConsumer<PluginCallContext, I> handler) {
        registerOperation(operationCode, requestType, Void.class, (context, input) -> {
            handler.accept(context, input);
            return null;
        });
    }
}
