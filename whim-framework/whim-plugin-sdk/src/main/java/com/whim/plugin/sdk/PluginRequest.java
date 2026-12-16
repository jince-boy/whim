package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 请求模型基类，构建期间登记输入字段，实际值仅在宿主处理请求时出现。
 */
@Getter(AccessLevel.PACKAGE)
public abstract class PluginRequest {
    private final Map<String, Map<String, Object>> fields = new LinkedHashMap<>();

    /**
     * 声明文本字段。
     *
     * @param name 字段名
     * @param title 字段标题
     * @param length 最大长度
     * @return 输入字段
     */
    protected final PluginField text(String name, String title, int length) {
        return addField(name, title, "text").limitLength(length);
    }

    /**
     * 声明整数字段。
     *
     * @param name 字段名
     * @param title 字段标题
     * @return 输入字段
     */
    protected final PluginField integer(String name, String title) {
        return addField(name, title, "integer");
    }

    /**
     * 登记独立字段。
     *
     * @param name 字段名
     * @param title 标题
     * @param type 值类型
     * @return 支持继续配置的输入字段
     */
    private PluginField addField(String name, String title, String type) {
        Map<String, Object> definition = new LinkedHashMap<>();
        if (fields.putIfAbsent(name, definition) != null) {
            throw new IllegalArgumentException("重复的请求字段：" + name);
        }
        definition.put("title", title);
        definition.put("type", type);
        definition.put("required", true);
        return new PluginField(name, definition);
    }
}
