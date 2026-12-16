package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 对外响应字段与查询结果的映射。
 */
@Getter(AccessLevel.PACKAGE)
public class PluginResult {
    private final Map<String, Object> output = new LinkedHashMap<>();

    /**
     * 映射结果字段或整组记录。
     *
     * @param name 响应字段
     * @param value 值引用
     */
    protected final void addField(String name, PluginValue value) {
        output.put(name, PluginValue.bind(value));
    }

    /**
     * 返回比较结果。
     *
     * @param name 布尔响应字段
     * @param condition 宿主比较条件
     */
    protected final void addField(String name, PluginCondition condition) {
        output.put(name, Map.of("compare", condition.getOperands()));
    }

    /**
     * 请求宿主在满足条件时生成相对下载地址。
     *
     * @param name 响应字段
     * @param operation 同插件的公开下载操作
     * @param condition 生成下载地址的前提
     */
    protected final void addDownload(String name, String operation, PluginCondition condition) {
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("download", operation);
        target.put("when", condition.getOperands());
        output.put(name, target);
    }
}
