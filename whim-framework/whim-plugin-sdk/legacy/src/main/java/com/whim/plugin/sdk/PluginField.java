package com.whim.plugin.sdk;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 可用于模板参数和条件判断的输入字段。
 */
public final class PluginField extends PluginValue {
    private final Map<String, Object> definition;
    private final Map<String, String> options = new LinkedHashMap<>();
    private final Map<String, List<String>> extensions = new LinkedHashMap<>();

    /**
     * 关联字段的符号引用与约束定义。
     *
     * @param name 字段名称
     * @param definition 所属请求中的字段定义
     */
    PluginField(String name, Map<String, Object> definition) {
        super(name);
        this.definition = definition;
    }

    /**
     * 限定文本的最大长度。
     *
     * @param length 最大长度
     * @return 当前字段
     */
    PluginField limitLength(int length) {
        definition.put("maxLength", length);
        return this;
    }

    /**
     * 限定整数区间，包含边界。
     *
     * @param min 最小值
     * @param max 最大值
     * @return 当前字段
     */
    public PluginField range(int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException("最小值不能高于最大值");
        }
        definition.put("min", min);
        definition.put("max", max);
        return this;
    }

    /**
     * 允许请求省略该字段。
     *
     * @return 当前字段
     */
    public PluginField optional() {
        definition.put("required", false);
        return this;
    }

    /**
     * 声明默认整数值。
     *
     * @param value 默认值
     * @return 当前字段
     */
    public PluginField initial(int value) {
        definition.put("initial", value);
        return this;
    }

    /**
     * 登记可选值及其对应的文件扩展名限制。
     *
     * @param value 选项值
     * @param label 显示标题
     * @param suffixes 该选项允许的扩展名
     * @return 当前字段
     */
    public PluginField option(String value, String label, String... suffixes) {
        if (options.putIfAbsent(value, label) != null) {
            throw new IllegalArgumentException("字段选项重复：" + value);
        }
        definition.put("options", options);
        if (suffixes.length > 0) {
            extensions.put(value, List.of(suffixes));
            definition.put("extensions", extensions);
        }
        return this;
    }
}
