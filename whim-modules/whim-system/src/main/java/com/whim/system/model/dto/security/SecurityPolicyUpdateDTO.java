package com.whim.system.model.dto.security;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import com.whim.system.model.entity.SysSecurityPolicy;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 防护策略修改参数。
 */
@Data
@AutoMapper(target = SysSecurityPolicy.class, reverseConvertGenerate = false)
public class SecurityPolicyUpdateDTO {
    @NotNull(message = "策略编号不能为空")
    private Long id;
    @NotNull(message = "统计窗口不能为空")
    @Min(value = 1, message = "参数必须大于零")
    @Max(value = 1440, message = "参数超过允许上限")
    private Integer windowMinutes;
    @NotNull(message = "触发阈值不能为空")
    @Min(value = 1, message = "参数必须大于零")
    @Max(value = 99999, message = "参数超过允许上限")
    private Integer triggerCount;
    @NotNull(message = "处置方式不能为空")
    private String actionType;
    @NotNull(message = "处置时长不能为空")
    @Min(value = 1, message = "参数必须大于零")
    @Max(value = 1440, message = "参数超过允许上限")
    private Integer durationMinutes;
    @NotNull(message = "限流配额不能为空")
    @Min(value = 1, message = "参数必须大于零")
    @Max(value = 99999, message = "参数超过允许上限")
    private Integer ratePerMinute;
    @NotNull(message = "通知开关不能为空")
    private Boolean notifyAdmin;
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;
    @NotNull(message = "策略版本不能为空")
    private Integer revision;
}
