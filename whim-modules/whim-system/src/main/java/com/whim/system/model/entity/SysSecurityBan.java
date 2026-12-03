package com.whim.system.model.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.whim.mybatisplus.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 封禁记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysSecurityBan extends BaseEntity {
    private Long id;
    private String address;
    private String rangeStart;
    private String rangeEnd;
    private Integer addressFamily;
    private Long eventId;
    private String reason;
    private LocalDateTime expiresAt;
    private LocalDateTime releasedAt;
    private LocalDateTime historyClearedAt;
    private Long releasedBy;
    private String releaseReason;
    @TableLogic
    private Long deleted;
}
