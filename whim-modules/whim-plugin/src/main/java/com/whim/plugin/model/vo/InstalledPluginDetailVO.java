package com.whim.plugin.model.vo;

import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件安装记录和独立保存的该版本清单。
 */
@Value
public class InstalledPluginDetailVO {
    InstalledPluginVO installation;
    JsonNode manifest;
    JsonNode grants;
}
