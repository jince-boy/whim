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
    /** 绑定用户打开工作区时看到的版本，避免切换版本后执行同名的新操作。 */
    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}", message = "插件版本摘要无效")
    private String revision;
    @Pattern(regexp = "[a-z][A-Za-z0-9]{0,63}")
    private String page;
    @NotBlank(message = "缺少插件启用标识")
    @Pattern(regexp = "[a-f0-9]{32}")
    private String activation;
    private JsonNode input;
}
