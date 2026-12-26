package com.whim.system.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysSecurityEvent extends BaseEntity {
    private Long id;
    private String groupKey;
    private String ruleCode;
    private String ruleName;
    private String ipAddress;
    private String username;
    private String actionType;
    private Integer policyRevision;
    /** 首次命中时的策略参数，后续编辑策略不改变历史处置。 */
    private Integer windowSeconds;
    private Integer triggerCount;
    private Integer durationMinutes;
    private Integer ratePerMinute;
    private Integer challengeLength;
    private String restrictionKey;
    private LocalDateTime restrictionExpiresAt;
    private LocalDateTime windowEndsAt;
    private LocalDateTime historyClearedAt;
    private String reason;
    private Long hitCount;
    private LocalDateTime firstTime;
    private LocalDateTime lastTime;
    @TableLogic
    private Long deleted;
}
