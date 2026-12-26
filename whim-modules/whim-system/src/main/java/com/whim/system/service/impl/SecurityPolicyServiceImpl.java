package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.exception.LockException;
import com.whim.core.exception.TooManyRequestsException;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.SpringUtils;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.mapper.SysSecurityPolicyMapper;
import com.whim.system.model.dto.security.LoginPolicyResultDTO;
import com.whim.system.model.dto.security.SecurityPolicyUpdateDTO;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.vo.security.SecurityPolicyOptionVO;
import com.whim.system.model.vo.security.SecurityPolicyVO;
import com.whim.system.service.ISecurityPolicyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.redisson.api.BatchOptions;
import org.redisson.api.RBatch;
import org.redisson.api.RFuture;
import org.redisson.api.RLock;
import org.redisson.client.codec.LongCodec;
import org.redisson.client.codec.StringCodec;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 系统防护策略配置、登录限流计数及处置状态维护。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityPolicyServiceImpl extends ServiceImpl<SysSecurityPolicyMapper, SysSecurityPolicy> implements ISecurityPolicyService {
    private static final Set<String> TIMED_ACTIONS = Set.of("LIMIT", "BLOCK", "COOLDOWN");
    private static final Map<String, Set<String>> ACTIONS = Map.of(
            "MULTI_FAILURE", Set.of("LOG", "LIMIT", "BLOCK"),
            "ACCOUNT_FAILURE", Set.of("LOG", "LIMIT", "COOLDOWN"),
            "LOGIN_RATE", Set.of("LOG", "LIMIT", "REJECT", "BLOCK"),
            "CAPTCHA_RATE", Set.of("LOG", "LIMIT", "REJECT", "BLOCK"),
            "CAPTCHA_BURST_RATE", Set.of("LOG", "REJECT", "LIMIT"),
            "CAPTCHA_FAILURE", Set.of("LOG", "COOLDOWN", "LIMIT"),
            "LOGIN_NAME_RATE", Set.of("LOG", "REJECT", "LIMIT"),
            "TWO_FACTOR_RATE", Set.of("LOG", "REJECT", "LIMIT"));

    private final RedisConnectionFactory redisConnectionFactory;

    /**
     * 查询全部内置策略。
     *
     * @return 策略视图列表
     */
    @Override
    public List<SecurityPolicyVO> getSecurityPolicies() {
        // 退役的字符增强规则仅供历史事件筛选，不能继续编辑或重新启用。
        return BeanConvertUtils.convertList(lambdaQuery().in(SysSecurityPolicy::getRuleCode, ACTIONS.keySet())
                .orderByAsc(SysSecurityPolicy::getId).list(), SecurityPolicyVO.class);
    }

    /**
     * 查询安全事件筛选所用的策略编码和名称，包含已停用的策略。
     *
     * @return 按策略编号排列的选项
     */
    @Override
    public List<SecurityPolicyOptionVO> getSecurityPolicyOptions() {
        // 事件查看权限只读筛选所需的两列，停用策略的历史事件仍可查询。
        List<SysSecurityPolicy> policies = lambdaQuery().select(SysSecurityPolicy::getRuleCode, SysSecurityPolicy::getRuleName)
                .orderByAsc(SysSecurityPolicy::getId).list();
        return BeanConvertUtils.convertList(policies, SecurityPolicyOptionVO.class);
    }

    /**
     * 查询指定规则中已经启用的防护策略。
     *
     * @param ruleCodes 本次检查涉及的规则编码
     * @return 按规则编码索引的已启用策略，迭代顺序为策略编号降序
     */
    @Override
    public Map<String, SysSecurityPolicy> getEnabledSecurityPoliciesByRuleCodes(Collection<String> ruleCodes) {
        if (ruleCodes.isEmpty()) {
            return Map.of();
        }
        List<SysSecurityPolicy> policies = lambdaQuery().eq(SysSecurityPolicy::getEnabled, true)
                .in(SysSecurityPolicy::getRuleCode, ruleCodes).orderByDesc(SysSecurityPolicy::getId).list();
        Map<String, SysSecurityPolicy> byCode = new LinkedHashMap<>();
        for (SysSecurityPolicy policy : policies) {
            byCode.put(policy.getRuleCode(), policy);
        }
        return byCode;
    }

    /**
     * 统计一次登录防护尝试或检查已有处置，返回请求决定和本次命中的事件信息。
     *
     * @param policy 已启用的策略
     * @param address 来源地址
     * @param username 登录名或两步验证的账号编号，验证码入口为空
     * @param countAttempt 是否将本次尝试计入统计窗口
     * @return 本次是否拒绝以及需要记录的策略命中信息
     */
    @Override
    public LoginPolicyResultDTO evaluateLoginPolicy(SysSecurityPolicy policy, String address, String username, boolean countAttempt) {
        String action = policy.getActionType();
        // 失败前只检查已有的冷却和限流。全站封禁由 IP 访问检查统一执行。
        if (!countAttempt && !"LIMIT".equals(action) && !"COOLDOWN".equals(action)) {
            return LoginPolicyResultDTO.ALLOWED;
        }
        String ruleCode = policy.getRuleCode();
        String subject = switch (ruleCode) {
            case "ACCOUNT_FAILURE", "LOGIN_NAME_RATE" -> normalizeLoginName(username);
            case "TWO_FACTOR_RATE" -> username;
            default -> address;
        };
        // 只有按来源统计不同失败账号时，才需要为去重集合计算账号摘要。
        String accountHash = countAttempt && "MULTI_FAILURE".equals(ruleCode)
                ? DigestUtils.sha256Hex(normalizeLoginName(username)) : null;
        String prefix = getPolicyPrefix(policy, subject);
        boolean requestRule = ruleCode.endsWith("_RATE");
        if (!countAttempt) {
            long activeUntil = RedisUtils.getAtomicValue(prefix + "active");
            if (activeUntil == 0L) {
                return LoginPolicyResultDTO.ALLOWED;
            }
            // 冷却检查只读主节点，不扣减配额，也不延长冷却时间。
            if ("COOLDOWN".equals(action)) {
                return activeUntil > RedisUtils.getServerTimeMillis(redisConnectionFactory, prefix)
                        ? LoginPolicyResultDTO.DENIED : LoginPolicyResultDTO.ALLOWED;
            }
        }
        boolean hit = false;
        boolean denied = false;
        long expiresAt = 0L;
        int duration = policy.getDurationMinutes();
        long windowMillis = Duration.ofSeconds(policy.calculateWindowSeconds()).toMillis();
        long nextWindow;
        long windowEndsAt;

        // 不同账号或来源独立计数。同一主体的多个实例共同决定本次是否建立处置。
        RLock lock = lockPolicySubject(prefix);
        try {
            long now = RedisUtils.getServerTimeMillis(redisConnectionFactory, prefix);
            long windowNumber = now / windowMillis;
            nextWindow = windowNumber + 1;
            windowEndsAt = nextWindow * windowMillis;
            RBatch changes = RedisUtils.getClient().createBatch(BatchOptions.defaults()
                    .executionMode(BatchOptions.ExecutionMode.IN_MEMORY_ATOMIC));
            if (countAttempt) {
                long count = addWindowAttempt(changes, prefix, windowNumber, windowEndsAt, accountHash, policy.getTriggerCount());
                // 请求频率允许用满配额，凭据错误达到阈值即触发策略。
                hit = requestRule ? count > policy.getTriggerCount() : count >= policy.getTriggerCount();
            }
            // 只有本次命中或需要扣减限流配额时才读取处置状态。
            boolean checkQuota = "LIMIT".equals(action) && (requestRule || !countAttempt);
            if (checkQuota || (hit && TIMED_ACTIONS.contains(action))) {
                // 只有新一轮处置才递增，冷却中的重试不会续期。到期后重新累计完整的失败阈值。
                expiresAt = RedisUtils.getAtomicValue(prefix + "active");
                if (hit && policy.getMaxDurationMinutes() > 0) {
                    long previous = RedisUtils.getAtomicValue(prefix + "duration");
                    long nextDuration = expiresAt > now ? previous : previous * 2;
                    duration = (int) Math.min(policy.getMaxDurationMinutes(), Math.max(duration, nextDuration));
                }
                if (hit && expiresAt <= now) {
                    expiresAt = now + Duration.ofMinutes(duration).toMillis();
                    startRestriction(changes, prefix, expiresAt, duration, policy);
                }
            } else if (hit && "REJECT".equals(action)) {
                expiresAt = windowEndsAt;
                denied = true;
            }
            RFuture<Long> quotaUsed = null;
            // 失败规则在下一次尝试前扣减配额，记录本次失败时不重复扣减。
            if (checkQuota && expiresAt > now) {
                Duration lifetime = Duration.ofMillis(Math.min(60_000L, expiresAt - now));
                quotaUsed = RedisUtils.incrAtomicValueAsync(changes, prefix + "quota", lifetime);
            }
            // 窗口计数、首次处置及本次配额一起提交，避免只记了失败次数却漏掉冷却或扣减。
            changes.execute();
            if (quotaUsed != null) {
                denied = quotaUsed.resultNow() > policy.getRatePerMinute();
            }
        } finally {
            lock.unlock();
        }

        if (!hit) {
            return denied ? LoginPolicyResultDTO.DENIED : LoginPolicyResultDTO.ALLOWED;
        }
        // 同一统计窗口可能先后触发多轮处置，按到期时间区分每轮的事件和实际时长。
        boolean block = "BLOCK".equals(action);
        String restrictionKey = expiresAt == 0 || block ? null : prefix + ("REJECT".equals(action) ? "count" : "active");
        String groupKey = DigestUtils.sha256Hex(prefix + nextWindow + ":" + expiresAt);
        // 两步验证按账号编号计数，编号不能作为用户名展示在事件里。
        return LoginPolicyResultDTO.builder().denied(denied).policy(policy).ipAddress(address)
                .username("TWO_FACTOR_RATE".equals(ruleCode) ? null : username)
                .groupKey(groupKey).restrictionKey(restrictionKey).expiresAt(block ? 0 : expiresAt)
                .windowEndsAt(windowEndsAt).durationMinutes(duration).build();
    }

    /**
     * 验证码答对后清除当前来源的连续错误次数，保留已有处置和签发配额。
     *
     * @param policy 本次验证码失败策略
     * @param address 来源地址
     */
    @Override
    public void clearCaptchaFailures(SysSecurityPolicy policy, String address) {
        clearPolicyState(getPolicyPrefix(policy, address), List.of("count"));
    }

    /**
     * 在凭据变更提交后释放账号限制，保留来源封禁和验证器的独立配额。
     *
     * @param username 已经核验身份的账号名称
     */
    @Override
    public void clearAccountRestrictionsAfterCommit(String username) {
        String subject = normalizeLoginName(username);
        // 只释放当前策略版本，管理员之后保存的新版本不受本次操作影响。
        List<String> prefixes = getEnabledSecurityPoliciesByRuleCodes(List.of("ACCOUNT_FAILURE", "LOGIN_NAME_RATE"))
                .values().stream().map(policy -> getPolicyPrefix(policy, subject)).toList();
        // 事务回滚时保留原处置，提交后逐条释放账号限制。
        SpringUtils.runAfterCommit(() -> {
            for (String prefix : prefixes) {
                try {
                    clearPolicyState(prefix, List.of("count", "window", "quota", "active", "duration"));
                } catch (RuntimeException exception) {
                    // 密码已经生效，缓存故障时保留有限期限制，不影响后续会话撤销。
                    log.warn("凭据变更后清除账号限制失败，原限制将在到期时解除", exception);
                }
            }
        });
    }

    /**
     * 修改指定版本的防护策略。
     *
     * @param parameter 阈值、处置动作和当前版本
     */
    @Override
    public void updateSecurityPolicy(SecurityPolicyUpdateDTO parameter) {
        SysSecurityPolicy current = lambdaQuery().select(SysSecurityPolicy::getRuleCode, SysSecurityPolicy::getMaxDurationMinutes)
                .eq(SysSecurityPolicy::getId, parameter.getId()).one();
        if (current == null || !ACTIONS.getOrDefault(current.getRuleCode(), Set.of()).contains(parameter.getActionType())) {
            throw new IllegalArgumentException("该策略不支持所选处置方式");
        }
        // 单独修改基础时长时仍要校验已保存的延长上限。
        int maximum = parameter.getMaxDurationMinutes() == null ? current.getMaxDurationMinutes() : parameter.getMaxDurationMinutes();
        if (TIMED_ACTIONS.contains(parameter.getActionType())
                && maximum > 0 && maximum < parameter.getDurationMinutes()) {
            throw new IllegalArgumentException("逐级延长的上限不能小于基础处置时长");
        }
        // 使用版本作为更新条件，防止覆盖其他管理员的修改；新版本独立统计命中次数。
        SysSecurityPolicy change = BeanConvertUtils.convert(parameter, SysSecurityPolicy.class);
        if (!updateById(change)) {
            throw new IllegalArgumentException("策略已被更新，请刷新后重试");
        }
    }

    /**
     * 隔离策略版本和统计主体，策略保存后旧处置自动失效。
     *
     * @param policy 防护策略
     * @param subject 规范化账号或来源地址
     * @return 同一主体的 Redis 键前缀
     */
    private static String getPolicyPrefix(SysSecurityPolicy policy, String subject) {
        return "security:{" + policy.getId() + ":" + policy.getRevision() + ":" + DigestUtils.sha256Hex(subject) + "}:";
    }

    /**
     * 与失败统计共用同一把锁，避免清理过程中并发请求只写入部分状态。
     *
     * @param prefix 策略版本与主体对应的键前缀
     * @param fields 需要清理的状态字段
     */
    private static void clearPolicyState(String prefix, List<String> fields) {
        RLock lock = lockPolicySubject(prefix);
        try {
            RedisUtils.deleteObject(fields.stream().map(prefix::concat).toList());
        } finally {
            lock.unlock();
        }
    }

    /**
     * 串行处理同一策略下同一主体的统计与恢复。
     *
     * @param prefix 策略版本与主体对应的键前缀
     * @return 由调用方在操作结束时释放的锁
     */
    private static RLock lockPolicySubject(String prefix) {
        RLock lock = RedisUtils.getClient().getLock(prefix + "lock");
        try {
            if (!lock.tryLock(5, TimeUnit.SECONDS)) {
                throw new TooManyRequestsException("登录请求过于频繁，请稍后重试");
            }
            return lock;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LockException("等待登录防护检查时被中断", exception);
        }
    }

    /**
     * 统一账号策略和跨账号去重使用的登录名。
     *
     * @param username 已提交或经数据库确认的登录名
     * @return 用于防护统计的规范登录名
     */
    private static String normalizeLoginName(String username) {
        return Normalizer.normalize(username.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    /**
     * 将当前窗口的计数或账号去重写入同一批次，并返回本次操作后的计数。
     *
     * @param changes 持有主体锁时提交的写入批次
     * @param prefix 策略和主体共用的键前缀
     * @param windowNumber 当前统计窗口编号
     * @param endsAt 窗口的结束时间戳
     * @param accountHash 需要按账号去重时传入规范账号名摘要，普通计数为空
     * @param threshold 触发阈值，也是去重集合的容量上限
     * @return 本次尝试后的次数或不同账号数
     */
    private long addWindowAttempt(RBatch changes, String prefix, long windowNumber, long endsAt,
                                  String accountHash, int threshold) {
        String windowKey = prefix + "window";
        String countKey = prefix + "count";
        boolean newWindow = RedisUtils.getAtomicValue(windowKey) != windowNumber;
        Instant deadline = Instant.ofEpochMilli(endsAt);
        if (newWindow) {
            changes.getBucket(countKey).deleteAsync();
            changes.getBucket(windowKey, LongCodec.INSTANCE).setAsync(windowNumber);
            changes.getBucket(windowKey).expireAsync(deadline);
        }
        long count;
        if (accountHash != null) {
            count = 0;
            boolean addAccount = true;
            if (!newWindow) {
                // 从主节点一起读取集合大小和成员关系，避免副本延迟导致重复账号计数。
                RBatch snapshot = RedisUtils.getClient().createBatch(BatchOptions.defaults()
                        .executionMode(BatchOptions.ExecutionMode.REDIS_WRITE_ATOMIC));
                RFuture<Integer> size = snapshot.getSet(countKey, StringCodec.INSTANCE).sizeAsync();
                RFuture<Boolean> present = snapshot.getSet(countKey, StringCodec.INSTANCE).containsAsync(accountHash);
                snapshot.execute();
                count = size.resultNow();
                addAccount = count < threshold && !present.resultNow();
            }
            if (addAccount) {
                changes.getSet(countKey, StringCodec.INSTANCE).addAsync(accountHash);
                count++;
            }
        } else {
            count = newWindow ? 1 : RedisUtils.getAtomicValue(countKey) + 1;
            changes.getAtomicLong(countKey).incrementAndGetAsync();
        }
        changes.getBucket(countKey).expireAsync(deadline);
        return count;
    }

    /**
     * 在首次命中的写入批次中建立限时处置并重置配额。
     *
     * @param changes 当前主体的写入批次
     * @param prefix 策略和主体共用的键前缀
     * @param expiresAt 本轮处置到期的毫秒时间戳
     * @param minutes 本轮实际处置分钟数
     * @param policy 本轮生效的策略
     */
    private void startRestriction(RBatch changes, String prefix, long expiresAt, int minutes, SysSecurityPolicy policy) {
        String activeKey = prefix + "active";
        changes.getBucket(activeKey, LongCodec.INSTANCE).setAsync(expiresAt);
        changes.getBucket(activeKey).expireAsync(Instant.ofEpochMilli(expiresAt));
        changes.getBucket(prefix + "quota").deleteAsync();
        if (policy.getMaxDurationMinutes() > 0) {
            changes.getBucket(prefix + "duration", LongCodec.INSTANCE).setAsync((long) minutes);
            changes.getBucket(prefix + "duration").expireAsync(Instant.ofEpochMilli(expiresAt)
                    .plus(Duration.ofMinutes(policy.getResetMinutes())));
        }
        if (!policy.getRuleCode().endsWith("_RATE")) {
            changes.getBucket(prefix + "count").deleteAsync();
        }
    }
}
