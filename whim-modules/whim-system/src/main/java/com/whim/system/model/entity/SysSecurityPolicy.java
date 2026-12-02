package com.whim.system.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.Version;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 防护策略。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysSecurityPolicy extends BaseEntity {
    private Long id;
    private String ruleCode;
    private String ruleName;
    private Integer windowMinutes;
    private Integer triggerCount;
    private String actionType;
    private Integer durationMinutes;
    private Integer ratePerMinute;
    private Boolean notifyAdmin;
    private Boolean enabled;
    @Version
    private Integer revision;
    @TableLogic
    private Long deleted;
}
