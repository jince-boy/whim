package com.whim.plugin.worker;

import com.whim.plugin.sdk.PluginCallContext;
import com.whim.plugin.sdk.PluginOperationRegistry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 启动期间校验操作契约，运行期间负责请求绑定、校验和响应序列化。
 */
@RequiredArgsConstructor
final class PluginHandlers implements PluginOperationRegistry {
    private final JsonNode operations;
    private final JsonMapper mapper;
    private final Validator validator;
    private final Map<String, BiFunction<PluginCallContext, JsonNode, JsonNode>> handlers = new HashMap<>();
    private boolean ready;

    /**
     * 绑定清单中唯一的操作和处理器。
     *
     * @param operationCode 本地操作码
     * @param requestType 请求类型
     * @param responseType 响应类型
     * @param handler 业务处理器
     * @param <I> 请求类型
     * @param <O> 响应类型
     */
    @Override
    public synchronized <I, O> void registerOperation(String operationCode, Class<I> requestType, Class<O> responseType,
                                                       BiFunction<PluginCallContext, I, O> handler) {
        if (ready || operationCode == null || !operations.has(operationCode) || handlers.containsKey(operationCode)
                || requestType == null || responseType == null || handler == null) {
            throw new IllegalArgumentException("操作未声明、已注册、参数无效或注册期已结束：" + operationCode);
        }
        handlers.put(operationCode, (call, body) -> {
            I request = null;
            if (requestType != Void.class) {
                try {
                    request = mapper.treeToValue(body, requestType);
                } catch (JacksonException exception) {
                    throw new IllegalArgumentException("插件请求参数类型不匹配，请检查字段格式", exception);
                }
                if (request == null) {
                    throw new IllegalArgumentException("插件请求不能为空");
                }
                Set<ConstraintViolation<I>> violations = validator.validate(request);
                if (!violations.isEmpty()) {
                    throw new ConstraintViolationException(violations);
                }
            }
            O response = handler.apply(call, request);
            if (response == null || responseType == Void.class) {
                return mapper.getNodeFactory().nullNode();
            }
            if (!responseType.isInstance(response)) {
                throw new IllegalArgumentException("插件返回类型与注册类型不一致：" + operationCode);
            }
            return mapper.valueToTree(response);
        });
    }

    /**
     * 插件启动后冻结注册表，未实现的清单操作会阻止启用。
     */
    synchronized void finishRegistration() {
        if (handlers.size() != operations.size()) {
            throw new IllegalArgumentException("Java 插件须注册清单中的全部操作");
        }
        ready = true;
    }

    /**
     * 执行宿主已经授权的操作。
     *
     * @param call 操作上下文
     * @param input 请求正文
     * @return 响应正文
     */
    JsonNode invoke(PluginInvocation call, JsonNode input) {
        return handlers.get(call.getOperation()).apply(call, input);
    }
}
