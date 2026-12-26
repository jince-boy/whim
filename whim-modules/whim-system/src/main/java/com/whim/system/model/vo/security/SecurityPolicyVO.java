package com.whim.system.model.vo.security;

import com.whim.system.model.entity.SysSecurityPolicy;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 防护策略视图。
 */
@Data
@AutoMapper(target = SysSecurityPolicy.class, convertGenerate = false)
public class SecurityPolicyVO {
    private Long id;
    private String ruleCode;
    private String ruleName;
    private Integer windowMinutes;
    private Integer burstSeconds;
    private Integer maxDurationMinutes;
    private Integer resetMinutes;
    private Integer triggerCount;
    private String actionType;
    private Integer durationMinutes;
    private Integer ratePerMinute;
    private Boolean notifyAdmin;
    private Boolean enabled;
    private Integer revision;
}
