package com.whim.plugin.sdk;

import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 按当前版本的授权发布事件和调用依赖服务。
 */
public interface PluginBridge {
    /**
     * 在当前事务成功提交后通知订阅插件。
     *
     * @param event 事件名称
     * @param payload 事件正文
     */
    void publish(String event, JsonNode payload);

    /**
     * 调用已声明依赖且允许访问的服务。
     *
     * @param pluginId 目标插件标识
     * @param service 服务名称
     * @param input 输入对象
     * @return 独立的响应对象
     */
    JsonNode request(String pluginId, String service, JsonNode input);
}
