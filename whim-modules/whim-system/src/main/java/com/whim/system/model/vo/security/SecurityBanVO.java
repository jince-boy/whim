package com.whim.system.model.vo.security;

import com.whim.system.model.entity.SysSecurityBan;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 封禁记录视图。
 */
@Data
@AutoMapper(target = SysSecurityBan.class, convertGenerate = false)
public class SecurityBanVO {
    private Long id;
    private String address;
    private String entryScope;
    private Long eventId;
    private String reason;
    private LocalDateTime expiresAt;
    private LocalDateTime releasedAt;
    private Long releasedBy;
    private String releaseReason;
    private Long createBy;
    private LocalDateTime createTime;
    private String status;
}
