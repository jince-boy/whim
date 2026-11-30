package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import tools.jackson.databind.JsonNode;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 指定插件、操作及其声明的输入参数。
 */
@Data
public class PluginOperationDTO {
    @NotBlank
    @Pattern(regexp = "[a-z][A-Za-z0-9]{0,63}")
    private String pluginId;
    @NotBlank
    @Pattern(regexp = "[a-z][A-Za-z0-9]{0,63}")
    private String operation;
    private JsonNode input;
}
