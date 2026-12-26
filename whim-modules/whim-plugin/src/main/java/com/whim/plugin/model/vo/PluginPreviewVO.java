package com.whim.plugin.model.vo;

import lombok.Value;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 仅从上传归档读取的预览资料，不执行插件类、脚本或迁移。
 */
@Value
public class PluginPreviewVO {
    JsonNode manifest;
    String sha256;
    String author;
    String description;
    JsonNode compatibility;
    Map<String, String> migrations;
    JsonNode current;
}
