package com.whim.system.model.vo.security;

import com.whim.system.model.entity.SysSecurityEvent;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件视图。
 */
@Data
@AutoMapper(target = SysSecurityEvent.class, convertGenerate = false)
public class SecurityEventVO {
    private Long id;
    private String ruleCode;
    private String ruleName;
    private String ipAddress;
    private String username;
    private String actionType;
    private String restrictionStatus;
    private LocalDateTime restrictionExpiresAt;
    private LocalDateTime releasedAt;
    private Integer remainingSeconds;
    private String reason;
    private Long hitCount;
    private LocalDateTime firstTime;
    private LocalDateTime lastTime;
}
