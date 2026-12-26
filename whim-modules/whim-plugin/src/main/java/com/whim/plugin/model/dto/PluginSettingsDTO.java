package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 单个安装版本的完整非敏感配置。
 */
@Data
public class PluginSettingsDTO {
    @NotNull(message = "请选择插件版本")
    private Long id;
    @NotNull(message = "请填写配置")
    private JsonNode values;
}
