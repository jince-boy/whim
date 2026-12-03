package com.whim.system.service.impl;

import com.whim.core.exception.TooManyRequestsException;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.model.entity.SysSecurityPolicy;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.redisson.api.RScript;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 按可信来源与账号执行登录入口防护。
 */
@Service
@RequiredArgsConstructor
public class LoginProtectionService {
    private final SecurityPolicyService policyService;
    private final SecurityEventService eventService;
    private final SecurityBanService banService;

    // 每个主体的计数、去重集合、处置期和配额使用同一 Redis 分片；首次请求设置过期时间。
    private static final String EVALUATE = """
            local mode, action = ARGV[1], ARGV[2]
            local window, threshold = tonumber(ARGV[3]), tonumber(ARGV[4])
            local lease, quota = tonumber(ARGV[5]), tonumber(ARGV[6])
            local clock = redis.call('time')
            local now = tonumber(clock[1])
            local nowMillis = now * 1000 + math.floor(tonumber(clock[2]) / 1000)
            local bucket = math.floor(now / window)
            local ttl = window - now % window
            local count = 0
            if mode ~= 'CHECK' then
                if redis.call('get', KEYS[2]) ~= tostring(bucket) then
                    redis.call('del', KEYS[1])
                    redis.call('set', KEYS[2], bucket, 'EX', ttl)
                end
                if mode == 'DISTINCT' then
                    if redis.call('scard', KEYS[1]) < threshold then
                        redis.call('sadd', KEYS[1], ARGV[7])
                    end
                    count = redis.call('scard', KEYS[1])
                else
                    count = redis.call('incr', KEYS[1])
                end
                redis.call('expire', KEYS[1], ttl)
            end
            local hit = (mode == 'REQUEST' and count > threshold)
                or (mode ~= 'REQUEST' and mode ~= 'CHECK' and count >= threshold)
            local active = redis.call('get', KEYS[3])
            if hit and not active and (action == 'LIMIT' or action == 'COOLDOWN') then
                active = tostring(nowMillis + lease * 1000)
                redis.call('set', KEYS[3], active, 'EX', lease)
                redis.call('del', KEYS[4])
            end
            local denied = hit and action == 'REJECT'
            if active and (mode == 'REQUEST' or mode == 'CHECK') then
                if action == 'COOLDOWN' then
                    denied = true
                elseif action == 'LIMIT' then
                    local used = redis.call('incr', KEYS[4])
                    if used == 1 then redis.call('expire', KEYS[4], math.min(60, lease)) end
                    denied = used > quota
                end
            end
            local expiresAt = 0
            if hit and action == 'REJECT' then
                expiresAt = (bucket + 1) * window * 1000
            elseif hit and active then
                -- 升级前的处置键只存 1，沿用它的剩余期限。
                expiresAt = active == '1' and nowMillis + redis.call('pttl', KEYS[3]) or tonumber(active)
            end
            return {hit and bucket + 1 or 0, expiresAt, denied and 1 or 0}
            """;

    /**
     * 在签发验证码或验证密码前检查来源及当前处置。
     *
     * @param scope 登录或验证码入口
     * @param address 容器解析的客户端地址
     * @param username 登录账号，验证码入口为空
     */
    public void checkRequest(String scope, String address, String username) {
        boolean login = "LOGIN".equals(scope);
        List<String> codes = login ? List.of("LOGIN_RATE", "MULTI_FAILURE") : List.of("CAPTCHA_RATE");
        List<SysSecurityPolicy> policies = policyService.lambdaQuery().eq(SysSecurityPolicy::getEnabled, true)
                .in(SysSecurityPolicy::getRuleCode, codes).orderByDesc(SysSecurityPolicy::getId).list();
        for (SysSecurityPolicy policy : policies) {
            boolean requestRule = policy.getRuleCode().endsWith("_RATE");
            // 凭据错误在密码校验之后累计，入口只消费已生效的冷却或限流处置。
            if (requestRule || List.of("COOLDOWN", "LIMIT").contains(policy.getActionType())) {
                evaluatePolicy(policy, requestRule ? "REQUEST" : "CHECK", address, username);
            }
        }
    }

    /**
     * 按数据库确认的账号名称检查正在生效的处置。
     *
     * @param address 客户端地址
     * @param username 规范账号名，未知账号使用提交值
     */
    public void checkAccountRestrictions(String address, String username) {
        List<SysSecurityPolicy> policies = policyService.lambdaQuery().eq(SysSecurityPolicy::getEnabled, true)
                .eq(SysSecurityPolicy::getRuleCode, "ACCOUNT_FAILURE")
                .in(SysSecurityPolicy::getActionType, "LIMIT", "COOLDOWN").list();
        for (SysSecurityPolicy policy : policies) {
            evaluatePolicy(policy, "CHECK", address, username);
        }
    }

    /**
     * 统计凭据失败及来源尝试过的不同账号。
     *
     * @param address 客户端地址
     * @param username 登录表单中的用户名
     */
    public void addCredentialFailure(String address, String username) {
        List<SysSecurityPolicy> policies = policyService.lambdaQuery().eq(SysSecurityPolicy::getEnabled, true)
                .in(SysSecurityPolicy::getRuleCode, "MULTI_FAILURE", "ACCOUNT_FAILURE").list();
        for (SysSecurityPolicy policy : policies) {
            evaluatePolicy(policy, "MULTI_FAILURE".equals(policy.getRuleCode()) ? "DISTINCT" : "FAILURE",
                    address, username);
        }
    }

    /**
     * 原子计算当前请求的窗口计数和处置配额。
     *
     * @param policy 当前策略配置
     * @param mode 请求、错误累计或处置期检查
     * @param address 客户端地址
     * @param username 登录用户名
     */
    private void evaluatePolicy(SysSecurityPolicy policy, String mode, String address, String username) {
        String account = username == null ? "" : Normalizer.normalize(username.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String subject = "ACCOUNT_FAILURE".equals(policy.getRuleCode()) ? account : address;
        String prefix = "security:{" + policy.getId() + ":" + policy.getRevision() + ":" + DigestUtils.sha256Hex(subject) + "}:";
        List<Object> keys = List.of(prefix + "count", prefix + "window", prefix + "active", prefix + "quota");
        List<Long> result = RedisUtils.getClient().getScript(StringCodec.INSTANCE).eval(RScript.Mode.READ_WRITE, EVALUATE,
                RScript.ReturnType.LIST, keys, mode, policy.getActionType(), String.valueOf(policy.getWindowMinutes() * 60),
                policy.getTriggerCount().toString(), String.valueOf(policy.getDurationMinutes() * 60),
                policy.getRatePerMinute().toString(), DigestUtils.sha256Hex(account));
        if (result.getFirst() > 0) {
            // 同策略版本、主体和窗口只建一条事件；人工解除后不因同一条事件重复生成封禁。
            long expiresAt = result.get(1);
            String restrictionKey = expiresAt == 0 ? null : prefix + ("REJECT".equals(policy.getActionType()) ? "count" : "active");
            long windowEndsAt = result.getFirst() * policy.getWindowMinutes() * 60_000L;
            eventService.addSecurityEvent(policy, DigestUtils.sha256Hex(prefix + result.getFirst()), address, username,
                    restrictionKey, expiresAt, windowEndsAt);
            if ("BLOCK".equals(policy.getActionType())) {
                banService.checkIpAccess(address);
            }
        }
        if (result.getLast() == 1L) {
            throw new TooManyRequestsException("请求过于频繁，请稍后重试");
        }
    }
}
