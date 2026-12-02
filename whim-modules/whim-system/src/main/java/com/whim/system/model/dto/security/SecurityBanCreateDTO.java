package com.whim.system.model.dto.security;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 人工封禁参数。
 */
@Data
public class SecurityBanCreateDTO {
    @NotBlank(message = "封禁地址不能为空")
    @Size(max = 64, message = "封禁地址过长")
    private String address;
    private boolean permanent;
    @Min(value = 1, message = "至少封禁一分钟")
    @Max(value = 43200, message = "单次封禁最多三十天")
    private Integer durationMinutes;
    @NotBlank(message = "请填写封禁原因")
    @Size(max = 255, message = "封禁原因最多255字")
    private String reason;
}
