package com.whim.plugin.worker;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 只解释宿主定义的表单字段，不加载第三方类、脚本、表达式或自定义反序列化器。
 */
@RequiredArgsConstructor
final class PluginInstance {
    private final JsonNode manifest;

    /**
     * 逐项绑定已声明字段。返回普通数据，宿主自行确定操作、授权对象及访问范围。
     *
     * @param request 本次操作和原始输入
     * @return 经过类型和大小校验的业务参数
     */
    JsonNode bindInput(JsonNode request) {
        JsonNode operation = manifest.path("operations").path(request.get("operation").asString());
        JsonNode input = request.get("input");
        JsonNode fields = operation.path("fields");
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        if ("files.download".equals(operation.path("action").asString(""))) {
            if (input.size() != 1 || !input.path("fileKey").isString()
                    || !input.get("fileKey").asString().matches("[0-9a-f]{32}")) {
                throw new IllegalArgumentException("请提供有效的附件标识");
            }
            return result.put("fileKey", input.get("fileKey").asString());
        }
        if (!operation.isObject() || !input.isObject() || input.propertyNames().stream().anyMatch(key -> !fields.has(key))) {
            throw new IllegalArgumentException("请求包含未声明的字段");
        }
        for (Map.Entry<String, JsonNode> field : fields.properties()) {
            String key = field.getKey();
            JsonNode rule = field.getValue();
            JsonNode value = input.path(key);
            if (value.isMissingNode() || value.isNull()) {
                if (rule.get("required").asBoolean()) {
                    throw new IllegalArgumentException("缺少必填字段：" + key);
                }
                if (rule.has("initial")) {
                    result.set(key, rule.get("initial"));
                } else {
                    result.putNull(key);
                }
                continue;
            }
            // 公开查询的参数来自查询串，整数与后台 JSON 使用相同的十进制范围。
            switch (rule.get("type").asString()) {
                case "text" -> {
                    String text = value.isString() ? value.asString().strip() : null;
                    if (text == null || text.length() > rule.path("maxLength").asInt(4096)
                            || rule.get("required").asBoolean() && text.isEmpty()
                            || rule.has("options") && !rule.get("options").has(text)) {
                        throw new IllegalArgumentException(rule.get("title").asString() + "内容无效");
                    }
                    result.put(key, text);
                }
                case "integer" -> {
                    long number = parseInteger(value);
                    if (number < rule.path("min").asLong(Long.MIN_VALUE)
                            || number > rule.path("max").asLong(Long.MAX_VALUE)) {
                        throw new IllegalArgumentException(rule.get("title").asString() + "超出允许范围");
                    }
                    result.put(key, number);
                }
                case "boolean" -> {
                    if (!value.isBoolean()) {
                        throw new IllegalArgumentException("需要布尔字段");
                    }
                    result.set(key, value);
                }
                case "ids" -> {
                    if (!value.isArray() || value.isEmpty() || value.size() > 100) {
                        throw new IllegalArgumentException("请选择 1 至 100 个账号");
                    }
                    value.forEach(item -> result.withArrayProperty(key).add(parseInteger(item)));
                }
                default -> throw new IllegalArgumentException("不支持的字段类型");
            }
        }
        return result;
    }

    /**
     * 拒绝小数截断和越界整数，保留长整数精度。
     *
     * @param value 数字或十进制字符串
     * @return 有符号长整数
     */
    private long parseInteger(JsonNode value) {
        if ((value.isString() || value.isIntegralNumber()) && value.asString().matches("-?[0-9]{1,19}")) {
            try {
                return Long.parseLong(value.asString());
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("整数超出范围", exception);
            }
        }
        throw new IllegalArgumentException("需要有效整数");
    }
}
