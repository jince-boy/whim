package com.whim.plugin.model.dto;

import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 由 HTTP 路由和工作区版本绑定组成的插件请求，不接受客户端自选控制器。
 */
@Value
public class PluginRouteDTO {
    String pluginId;
    String method;
    String path;
    String revision;
    String activation;
    String page;
    JsonNode input;
}
