package com.whim.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.DateUtils;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.mapper.SysSecurityEventMapper;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.entity.SysSecurityBan;
import com.whim.system.model.entity.SysSecurityEvent;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.entity.SysUser;
import com.whim.system.model.enums.SysUserStatus;
import com.whim.system.model.vo.security.SecurityEventVO;
import com.whim.system.service.ISysNoticeService;
import com.whim.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.redisson.client.RedisException;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件的查询、聚合及首次处置。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityEventService extends ServiceImpl<SysSecurityEventMapper, SysSecurityEvent> {
    private final SecurityBanService banService;
    private final SecurityPolicyService policyService;
    private final ISysNoticeService noticeService;
    private final ISysUserService userService;

    /**
     * 分页查询近期命中记录。
     *
     * @param query 筛选及分页条件
     * @return 安全事件分页
     */
    public PageDataVO<SecurityEventVO> getSecurityEventPage(SecurityEventQueryDTO query) {
        Page<SysSecurityEvent> page = lambdaQuery().isNull(SysSecurityEvent::getHistoryClearedAt)
                .eq(query.getId() != null, SysSecurityEvent::getId, query.getId())
                .eq(StringUtils.isNotBlank(query.getIpAddress()), SysSecurityEvent::getIpAddress, StringUtils.trim(query.getIpAddress()))
                .eq(StringUtils.isNotBlank(query.getRuleCode()), SysSecurityEvent::getRuleCode, query.getRuleCode())
                .orderByDesc(SysSecurityEvent::getLastTime, SysSecurityEvent::getId).page(query.getPage());
        return getSecurityEventPageWithStatus(page);
    }

    /**
     * 填充同一批事件的当前风控状态，供列表展示和清理资格判断共用。
     *
     * @param page 本次查询的事件
     * @return 含处置状态的事件分页
     */
    private PageDataVO<SecurityEventVO> getSecurityEventPageWithStatus(Page<SysSecurityEvent> page) {
        List<Long> blockedEvents = page.getRecords().stream().filter(row -> "BLOCK".equals(row.getActionType()))
                .map(SysSecurityEvent::getId).toList();
        // 只看本事件创建的封禁，避免同一 IP 的人工封禁或其他策略改变历史事件的状态。
        Map<Long, SysSecurityBan> bans = blockedEvents.isEmpty() ? Map.of() : banService.lambdaQuery()
                .select(SysSecurityBan::getEventId, SysSecurityBan::getExpiresAt, SysSecurityBan::getReleasedAt)
                .in(SysSecurityBan::getEventId, blockedEvents).list().stream()
                .collect(Collectors.toMap(SysSecurityBan::getEventId, Function.identity()));

        LocalDateTime now = DateUtils.currentDateTime();
        List<SysSecurityEvent> pending = page.getRecords().stream().filter(row -> row.getRestrictionKey() != null
                && row.getRestrictionExpiresAt().isAfter(now)).toList();
        Set<String> ruleCodes = pending.stream().map(SysSecurityEvent::getRuleCode).collect(Collectors.toSet());
        Map<String, SysSecurityPolicy> policies = ruleCodes.isEmpty() ? Map.of() : policyService.lambdaQuery()
                .select(SysSecurityPolicy::getRuleCode, SysSecurityPolicy::getRevision, SysSecurityPolicy::getTriggerCount)
                .eq(SysSecurityPolicy::getEnabled, true).in(SysSecurityPolicy::getRuleCode, ruleCodes).list().stream()
                .collect(Collectors.toMap(SysSecurityPolicy::getRuleCode, Function.identity()));
        // 策略变更后旧版本的键即使尚未过期也不再执行。只批量读取本页仍可能有效的键。
        String[] keys = pending.stream().filter(row -> {
            SysSecurityPolicy policy = policies.get(row.getRuleCode());
            return policy != null && policy.getRevision().equals(row.getPolicyRevision());
        }).map(SysSecurityEvent::getRestrictionKey).distinct().toArray(String[]::new);
        Map<String, String> states = getRestrictionStates(keys);
        LocalDateTime checkedAt = DateUtils.currentDateTime();
        return new PageDataVO<>(page.convert(row -> {
            SecurityEventVO view = BeanConvertUtils.convert(row, SecurityEventVO.class);
            SysSecurityBan ban = bans.get(row.getId());
            if (ban != null) {
                view.setRestrictionExpiresAt(ban.getExpiresAt());
                view.setReleasedAt(ban.getReleasedAt());
            }
            view.setRestrictionStatus(getRestrictionStatus(row, ban, policies.get(row.getRuleCode()), states, checkedAt));
            if ("ACTIVE".equals(view.getRestrictionStatus())) {
                long remainingNanos = Duration.between(checkedAt, view.getRestrictionExpiresAt()).toNanos();
                view.setRemainingSeconds(Math.toIntExact(Math.ceilDiv(remainingNanos, 1_000_000_000L)));
            }
            return view;
        }));
    }

    /**
     * 批量读取当前页涉及的运行时计数和处置标记。
     *
     * @param keys 仍可能生效的 Redis 键
     * @return 当前键值，读取失败时为 null
     */
    private Map<String, String> getRestrictionStates(String[] keys) {
        if (keys.length == 0) {
            return Map.of();
        }
        try {
            return RedisUtils.getClient().getBuckets(StringCodec.INSTANCE).get(keys);
        } catch (RedisException exception) {
            // 运行状态暂不可查时仍可查阅历史事件和数据库中的封禁记录。
            log.warn("查询安全事件的实时风控状态失败", exception);
            return null;
        }
    }

    /**
     * 按本次处置的执行记录确定风控状态。
     *
     * @param event 命中事件
     * @param ban 本事件创建的封禁
     * @param policy 当前启用的策略
     * @param states 当前页的 Redis 计数和处置标记，查询失败时为空引用
     * @param now 查询时刻
     * @return 本次处置状态
     */
    private String getRestrictionStatus(SysSecurityEvent event, SysSecurityBan ban, SysSecurityPolicy policy,
                                        Map<String, String> states, LocalDateTime now) {
        if ("LOG".equals(event.getActionType())) {
            return "NONE";
        }
        if ("BLOCK".equals(event.getActionType())) {
            if (ban == null) {
                return "UNKNOWN";
            }
            if (ban.getReleasedAt() != null) {
                return "RELEASED";
            }
            return ban.getExpiresAt().isAfter(now) ? "ACTIVE" : "ENDED";
        }
        LocalDateTime expiresAt = event.getRestrictionExpiresAt();
        if (expiresAt == null) {
            // 升级前的窗口和处置时长最多为一天。超过上限即可确认结束，具体到期时刻仍未知。
            return event.getLastTime().plusDays(1).isAfter(now) ? "UNKNOWN" : "ENDED";
        }
        if (!expiresAt.isAfter(now)) {
            return "ENDED";
        }
        if (policy == null || !policy.getRevision().equals(event.getPolicyRevision())) {
            return "INACTIVE";
        }
        if (states == null) {
            return "UNKNOWN";
        }
        String state = states.get(event.getRestrictionKey());
        if (state == null) {
            return "INACTIVE";
        }
        if ("REJECT".equals(event.getActionType())) {
            return Long.parseLong(state) >= policy.getTriggerCount() ? "ACTIVE" : "INACTIVE";
        }
        // 兼容旧处置标记；新标记用绝对到期时间区分同一主体先后建立的处置期。
        return "1".equals(state) || Long.parseLong(state) == DateUtils.toDate(expiresAt).getTime() ? "ACTIVE" : "INACTIVE";
    }

    /**
     * 独立于登录事务保存事件、自动封禁和通知。
     *
     * @param policy 命中时的策略快照
     * @param groupKey 本次聚合窗口标识
     * @param ip 首次或后续命中的来源地址
     * @param username 参与本次命中的账号名
     * @param restrictionKey 当前窗口计数或限时处置的 Redis 键
     * @param expiresAt Redis 返回的到期毫秒时间戳，无此期限时为零
     * @param windowEndsAt 本次命中的统计窗口结束毫秒时间戳
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void addSecurityEvent(SysSecurityPolicy policy, String groupKey, String ip, String username,
                                 String restrictionKey, long expiresAt, long windowEndsAt) {
        SysSecurityEvent event = new SysSecurityEvent();
        event.setId(IdWorker.getId());
        event.setGroupKey(groupKey);
        event.setRuleCode(policy.getRuleCode());
        event.setRuleName(policy.getRuleName());
        event.setIpAddress(ip);
        event.setUsername(StringUtils.left(username, 128));
        event.setActionType(policy.getActionType());
        event.setPolicyRevision(policy.getRevision());
        event.setRestrictionKey(restrictionKey);
        event.setWindowEndsAt(DateUtils.toLocalDateTime(new Date(windowEndsAt)));
        event.setRestrictionExpiresAt(expiresAt == 0 ? null : DateUtils.toLocalDateTime(new Date(expiresAt)));
        event.setReason(policy.getRuleName() + "，统计窗口 " + policy.getWindowMinutes() + " 分钟，阈值 " + policy.getTriggerCount()
                + switch (policy.getActionType()) {
                    case "LIMIT" -> "，限流 " + policy.getRatePerMinute() + " 次/分钟，持续 " + policy.getDurationMinutes() + " 分钟";
                    case "BLOCK", "COOLDOWN" -> "，处置时长 " + policy.getDurationMinutes() + " 分钟";
                    default -> "";
                });
        LocalDateTime now = LocalDateTime.now();
        event.setFirstTime(now);
        event.setLastTime(now);
        baseMapper.addSecurityEventHit(event);
        // 唯一键更新会持有行锁；只有真正插入该行的事务负责创建封禁与管理员通知。
        if (!"BLOCK".equals(policy.getActionType()) && !policy.getNotifyAdmin()) {
            return;
        }
        Long firstId = lambdaQuery().select(SysSecurityEvent::getId).eq(SysSecurityEvent::getGroupKey, groupKey).one().getId();
        if (!firstId.equals(event.getId())) {
            return;
        }
        if ("BLOCK".equals(policy.getActionType())) {
            banService.addSecurityBan(ip, policy.getDurationMinutes(), event.getReason(), event.getId());
        }
        if (policy.getNotifyAdmin()) {
            Set<Long> recipients = userService.lambdaQuery().select(SysUser::getId)
                    .eq(SysUser::getSuperAdministrator, true).eq(SysUser::getStatus, SysUserStatus.ENABLED.getCode())
                    .list().stream().map(SysUser::getId).collect(Collectors.toSet());
            if (!recipients.isEmpty()) {
                noticeService.addSystemMessages(recipients, "安全策略命中提醒", event.getReason() + "，来源 IP：" + ip);
            }
        }
    }

    /**
     * 分批清理统计窗口已结束且处置已结束的事件历史。
     *
     * @return 是否清理了历史记录
     */
    public boolean clearSecurityEventHistory() {
        LocalDateTime cutoff = DateUtils.currentDateTime();
        LocalDateTime legacyCutoff = cutoff.minusDays(1);
        long lastId = 0L;
        boolean cleared = false;
        // 使用固定时间和主键游标；清理上一批后不会跳过下一批，同期新增的事件留给下次清理。
        while (true) {
            Page<SysSecurityEvent> page = lambdaQuery().isNull(SysSecurityEvent::getHistoryClearedAt)
                    .gt(SysSecurityEvent::getId, lastId).le(SysSecurityEvent::getLastTime, cutoff)
                    .and(window -> window.le(SysSecurityEvent::getWindowEndsAt, cutoff)
                            .or(legacy -> legacy.isNull(SysSecurityEvent::getWindowEndsAt)
                                    .le(SysSecurityEvent::getLastTime, legacyCutoff)))
                    .orderByAsc(SysSecurityEvent::getId).page(new Page<>(1, 500, false));
            if (page.getRecords().isEmpty()) {
                return cleared;
            }
            lastId = page.getRecords().getLast().getId();
            // 未确认状态和仍在执行的处置继续保留。带上命中次数，防止覆盖并发到达的新处置。
            Map<Long, Long> hits = getSecurityEventPageWithStatus(page).getData().stream()
                    .filter(event -> switch (event.getRestrictionStatus()) {
                        case "NONE", "ENDED", "RELEASED", "INACTIVE" -> true;
                        default -> false;
                    }).collect(Collectors.toMap(SecurityEventVO::getId, SecurityEventVO::getHitCount));
            if (!hits.isEmpty() && baseMapper.clearSecurityEventHistory(hits, cutoff) > 0) {
                cleared = true;
            }
        }
    }
}
