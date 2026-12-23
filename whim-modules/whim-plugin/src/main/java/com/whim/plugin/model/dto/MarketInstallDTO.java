package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 管理员选定的市场版本，下载地址只由官方清单提供。
 */
@Data
public class MarketInstallDTO {
    @NotBlank
    @Pattern(regexp = "[a-z][a-zA-Z0-9]{0,63}")
    private String pluginId;

    @NotBlank
    @Size(max = 128)
    private String version;

    @NotBlank
    @Pattern(regexp = "[0-9a-fA-F]{64}")
    private String sha256;
}
