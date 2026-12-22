package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 构建期操作注册表，逐项调用插件的声明方法并校验操作边界。
 */
@Getter(AccessLevel.PACKAGE)
public final class PluginOperationRegistry {
    private final Map<String, Map<String, Object>> operations = new LinkedHashMap<>();

    /**
     * 注册返回业务结果的后台操作。
     *
     * @param code 操作码
     * @param request 请求模型工厂
     * @param handler 生成查询和响应映射的业务方法
     * @param <I> 请求模型类型
     */
    public <I extends PluginRequest> void registerOperation(String code, Supplier<I> request,
            BiFunction<PluginCallContext, I, ? extends PluginResult> handler) {
        register(code, null, null, request.get(), handler);
    }

    /**
     * 注册后台变更操作。
     *
     * @param code 操作码
     * @param request 请求模型工厂
     * @param handler 生成写入规则的业务方法
     * @param <I> 请求模型类型
     */
    public <I extends PluginRequest> void registerCommand(String code, Supplier<I> request,
            BiConsumer<PluginCallContext, I> handler) {
        register(code, null, null, request.get(), (context, input) -> {
            handler.accept(context, input);
            return null;
        });
    }

    /**
     * 登记单独授权的公开查询。
     *
     * @param code 操作码
     * @param title 操作名称
     * @param request 请求模型工厂
     * @param handler 生成公开查询的业务方法
     * @param <I> 请求模型类型
     */
    public <I extends PluginRequest> void registerQuery(String code, String title, Supplier<I> request,
            BiFunction<PluginCallContext, I, ? extends PluginResult> handler) {
        register(code, title, "query", request.get(), handler);
    }

    /**
     * 登记只返回宿主业务附件的公开下载。
     *
     * @param code 操作码
     * @param title 操作名称
     * @param request 请求模型工厂
     * @param handler 生成附件查询的业务方法
     * @param <I> 请求模型类型
     */
    public <I extends PluginRequest> void registerDownload(String code, String title, Supplier<I> request,
            BiConsumer<PluginCallContext, I> handler) {
        register(code, title, "download", request.get(), (context, input) -> {
            handler.accept(context, input);
            return null;
        });
    }

    /**
     * 在独立上下文中生成每个操作的后端声明。
     *
     * @param code 操作码
     * @param title 公开操作标题
     * @param kind 公开入口类型，后台操作为空
     * @param input 构建期请求模型
     * @param handler 声明方法
     * @param <I> 请求模型类型
     */
    private <I extends PluginRequest> void register(String code, String title, String kind, I input,
            BiFunction<PluginCallContext, I, ? extends PluginResult> handler) {
        Map<String, Object> operation = new LinkedHashMap<>();
        if (operations.putIfAbsent(code, operation) != null) {
            throw new IllegalArgumentException("插件操作重复：" + code);
        }
        PluginCallContext context = new PluginCallContext();
        PluginResult result = handler.apply(context, input);
        if (context.getStatements().isEmpty()) {
            throw new IllegalArgumentException("存储操作没有声明模板：" + code);
        }
        if (kind != null) {
            operation.put("title", title);
            operation.put("public", kind);
        }
        operation.put("action", PluginCapability.PLUGIN_STORAGE.getCode());
        operation.putAll(context.getPermissions());
        if (result != null) {
            operation.put("output", result.getOutput());
        }
        operation.put("fields", input.getFields());
        operation.put("statements", context.getStatements());
    }
}
