package com.whim.system.model.dto.security;

import com.whim.system.model.entity.SysSecurityPolicy;
import lombok.Builder;
import lombok.Getter;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 登录策略的执行结果，区分本次请求是否被拒绝和是否需要记录新的策略命中。
 */
@Getter
@Builder
public final class LoginPolicyResultDTO {
    // 仅检查已有处置时不重复写安全事件，正常请求也不必分配新的结果对象。
    public static final LoginPolicyResultDTO ALLOWED = LoginPolicyResultDTO.builder().build();
    public static final LoginPolicyResultDTO DENIED = LoginPolicyResultDTO.builder().denied(true).build();

    private final boolean denied;
    // 仅本次达到阈值时附带策略快照和命中信息，供独立事务写入事件。
    private final SysSecurityPolicy policy;
    private final String ipAddress;
    private final String username;
    private final String groupKey;
    private final String restrictionKey;
    private final long expiresAt;
    private final long windowEndsAt;
    private final int durationMinutes;
}
