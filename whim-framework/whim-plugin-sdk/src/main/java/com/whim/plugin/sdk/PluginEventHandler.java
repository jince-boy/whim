package com.whim.plugin.sdk;

import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 接收已声明来源和名称的提交后事件。
 */
public interface PluginEventHandler {
    /**
     * 处理独立的事件正文。
     *
     * @param source 发布插件标识
     * @param event 事件名称
     * @param payload 事件正文
     */
    void receive(String source, String event, JsonNode payload);
}
