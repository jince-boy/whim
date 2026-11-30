package com.whim.plugin.model.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理员选择的安装记录、目标状态及逐项授权。
 */
@Data
public class PluginActivationDTO {
    @NotNull
    private Long id;
    @NotNull
    private Boolean enabled;
    @NotNull
    @Size(max = 32)
    private Set<@NotBlank String> grants;
}
