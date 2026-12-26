package com.whim.plugin.sdk;

import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 读取当前安装版本声明的运行配置。
 */
public interface PluginSettings {
    /**
     * 读取声明的配置项，不存在时拒绝访问。
     *
     * @param key 配置项名称
     * @return 当前值或清单默认值
     */
    JsonNode get(String key);
}
