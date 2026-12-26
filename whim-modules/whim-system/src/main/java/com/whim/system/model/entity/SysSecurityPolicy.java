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
    private Integer burstSeconds;
    private Integer maxDurationMinutes;
    private Integer resetMinutes;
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

    /**
     * 统一计算计数和事件快照使用的窗口长度，验证码短时刷新按秒配置。
     *
     * @return 当前策略的统计窗口秒数
     */
    public int calculateWindowSeconds() {
        return "CAPTCHA_BURST_RATE".equals(ruleCode) ? burstSeconds : windowMinutes * 60;
    }
}
