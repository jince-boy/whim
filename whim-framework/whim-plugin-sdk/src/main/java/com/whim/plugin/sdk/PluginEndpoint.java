package com.whim.plugin.sdk;

import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 只面向获准依赖插件的业务服务。
 */
public interface PluginEndpoint {
    /**
     * 处理声明的插件间调用。
     *
     * @param input 输入对象
     * @return 业务响应
     */
    JsonNode invoke(JsonNode input);
}
