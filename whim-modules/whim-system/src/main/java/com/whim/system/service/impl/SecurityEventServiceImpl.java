package com.whim.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.DateUtils;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.mapper.SysSecurityEventMapper;
import com.whim.system.model.dto.security.LoginPolicyResultDTO;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.entity.SysSecurityBan;
import com.whim.system.model.entity.SysSecurityEvent;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.entity.SysUser;
import com.whim.system.model.enums.SysUserStatus;
import com.whim.system.model.vo.security.SecurityEventVO;
import com.whim.system.service.ISecurityBanService;
import com.whim.system.service.ISecurityEventService;
import com.whim.system.service.ISecurityPolicyService;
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
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件的查询、聚合及首次处置。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityEventServiceImpl extends ServiceImpl<SysSecurityEventMapper, SysSecurityEvent> implements ISecurityEventService {
    private static final int HISTORY_BATCH_SIZE = 500;

    private final ISecurityBanService banService;
    private final ISecurityPolicyService policyService;
    private final ISysNoticeService noticeService;
    private final ISysUserService userService;

    /**
     * 分页查询近期命中记录。
     *
     * @param query 筛选及分页条件
     * @return 安全事件分页
     */
    @Override
    public PageDataVO<SecurityEventVO> getSecurityEventPage(SecurityEventQueryDTO query) {
        Page<SysSecurityEvent> page = lambdaQuery().isNull(SysSecurityEvent::getHistoryClearedAt)
                .eq(query.getId() != null, SysSecurityEvent::getId, query.getId())
                .eq(StringUtils.isNotBlank(query.getIpAddress()), SysSecurityEvent::getIpAddress, StringUtils.trim(query.getIpAddress()))
                .eq(StringUtils.isNotBlank(query.getRuleCode()), SysSecurityEvent::getRuleCode, query.getRuleCode())
                .orderByDesc(SysSecurityEvent::getLastTime, SysSecurityEvent::getId).page(query.getPage());
        RestrictionSnapshot snapshot = getRestrictionSnapshot(page.getRecords());
        return new PageDataVO<>(page.convert(event -> {
            SecurityEventVO view = BeanConvertUtils.convert(event, SecurityEventVO.class);
            populateRestrictionDetails(view, event, snapshot.bans.get(event.getId()));
            String status = snapshot.getStatus(event);
            view.setRestrictionStatus(status);
            if ("ACTIVE".equals(status) && view.getRestrictionExpiresAt() != null) {
                // 仅实时倒计时向上取整，避免限制仍然生效时提前显示结束。
                long nanos = Duration.between(snapshot.checkedAt, view.getRestrictionExpiresAt()).toNanos();
                view.setRemainingSeconds(Math.toIntExact(Math.ceilDiv(nanos, 1_000_000_000L)));
            }
            return view;
        }));
    }

    /**
     * 独立于登录事务保存事件、自动封禁和通知。
     *
     * @param hit 本次命中的策略、来源和实际处置结果
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void addSecurityEvent(LoginPolicyResultDTO hit) {
        SysSecurityPolicy policy = hit.getPolicy();
        String ip = hit.getIpAddress();
        int duration = hit.getDurationMinutes();
        SysSecurityEvent event = new SysSecurityEvent();
        event.setId(IdWorker.getId());
        event.setGroupKey(hit.getGroupKey());
        event.setRuleCode(policy.getRuleCode());
        event.setRuleName(policy.getRuleName());
        event.setIpAddress(ip);
        event.setUsername(StringUtils.left(hit.getUsername(), 128));
        event.setActionType(policy.getActionType());
        event.setPolicyRevision(policy.getRevision());
        // 同一策略会逐级延长，保留本轮执行值，不能用基础时长或后续版本覆盖历史。
        event.setWindowSeconds(policy.calculateWindowSeconds());
        event.setTriggerCount(policy.getTriggerCount());
        if (!"LOG".equals(policy.getActionType()) && !"REJECT".equals(policy.getActionType())) {
            event.setDurationMinutes(duration);
        }
        if ("LIMIT".equals(policy.getActionType())) {
            event.setRatePerMinute(policy.getRatePerMinute());
        }
        event.setRestrictionKey(hit.getRestrictionKey());
        event.setWindowEndsAt(DateUtils.toLocalDateTime(new Date(hit.getWindowEndsAt())));
        event.setRestrictionExpiresAt(hit.getExpiresAt() == 0 ? null : DateUtils.toLocalDateTime(new Date(hit.getExpiresAt())));
        int seconds = event.getWindowSeconds();
        String window = seconds % 60 == 0 ? seconds / 60 + " 分钟" : seconds + " 秒";
        event.setReason(policy.getRuleName() + "，统计窗口 " + window + "，阈值 " + policy.getTriggerCount()
                + switch (policy.getActionType()) {
                    case "LIMIT" -> "，限流 " + policy.getRatePerMinute() + " 次/分钟，持续 " + duration + " 分钟";
                    case "BLOCK", "COOLDOWN" -> "，处置时长 " + duration + " 分钟";
                    default -> "";
                });
        LocalDateTime now = LocalDateTime.now();
        event.setFirstTime(now);
        event.setLastTime(now);
        baseMapper.addSecurityEventHit(event);
        // 唯一键更新会持有行锁；只有真正插入该行的事务负责创建封禁与管理员通知。
        boolean blockIp = "BLOCK".equals(policy.getActionType());
        if (!blockIp && !policy.getNotifyAdmin()) {
            return;
        }
        Long firstId = lambdaQuery().select(SysSecurityEvent::getId).eq(SysSecurityEvent::getGroupKey, hit.getGroupKey()).one().getId();
        if (!firstId.equals(event.getId())) {
            return;
        }
        if (blockIp) {
            banService.addSecurityBan(ip, duration, event.getReason(), event.getId());
        }
        if (policy.getNotifyAdmin()) {
            Set<Long> recipients = userService.lambdaQuery().select(SysUser::getId)
                    .eq(SysUser::getSuperAdministrator, true).eq(SysUser::getStatus, SysUserStatus.ENABLED.getCode())
                    .list().stream().map(SysUser::getId).collect(Collectors.toSet());
            noticeService.addSystemMessages(recipients, "安全策略命中提醒", event.getReason() + "，来源 IP：" + ip);
        }
    }

    /**
     * 分批清理统计窗口已结束且处置已结束的事件历史。
     *
     * @return 是否清理了历史记录
     */
    @Override
    public boolean clearSecurityEventHistory() {
        LocalDateTime cutoff = DateUtils.currentDateTime();
        LocalDateTime legacyCutoff = cutoff.minusDays(1);
        long lastId = 0L;
        boolean cleared = false;
        // 使用固定时间和主键游标；清理上一批后不会跳过下一批，同期新增的事件留给下次清理。
        while (true) {
            List<SysSecurityEvent> events = lambdaQuery()
                    .select(SysSecurityEvent::getId, SysSecurityEvent::getHitCount, SysSecurityEvent::getLastTime,
                            SysSecurityEvent::getActionType, SysSecurityEvent::getRuleCode, SysSecurityEvent::getPolicyRevision,
                            SysSecurityEvent::getRestrictionKey, SysSecurityEvent::getRestrictionExpiresAt)
                    .isNull(SysSecurityEvent::getHistoryClearedAt)
                    .gt(SysSecurityEvent::getId, lastId).le(SysSecurityEvent::getLastTime, cutoff)
                    .and(window -> window.le(SysSecurityEvent::getWindowEndsAt, cutoff)
                            .or(legacy -> legacy.isNull(SysSecurityEvent::getWindowEndsAt)
                                    .le(SysSecurityEvent::getLastTime, legacyCutoff)))
                    .orderByAsc(SysSecurityEvent::getId).page(new Page<>(1, HISTORY_BATCH_SIZE, false)).getRecords();
            if (events.isEmpty()) {
                return cleared;
            }
            lastId = events.getLast().getId();
            // 未确认状态和仍在执行的处置继续保留。带上命中次数，防止覆盖并发到达的新处置。
            RestrictionSnapshot snapshot = getRestrictionSnapshot(events);
            Map<Long, Long> hits = events.stream()
                    .filter(event -> switch (snapshot.getStatus(event)) {
                        case "NONE", "ENDED", "RELEASED", "INACTIVE" -> true;
                        default -> false;
                    }).collect(Collectors.toMap(SysSecurityEvent::getId, SysSecurityEvent::getHitCount));
            if (!hits.isEmpty() && baseMapper.clearSecurityEventHistory(hits, cutoff) > 0) {
                cleared = true;
            }
            if (events.size() < HISTORY_BATCH_SIZE) {
                return cleared;
            }
        }
    }

    /**
     * 根据命中时的参数与关联封禁还原本轮处置，区分原定时长和提前解封的实际时长。
     *
     * @param view 待补全的事件视图
     * @param event 首次命中时的事件记录
     * @param ban 本事件产生的全站封禁，其他处置为空
     */
    private void populateRestrictionDetails(SecurityEventVO view, SysSecurityEvent event, SysSecurityBan ban) {
        Integer minutes = event.getDurationMinutes();
        if (minutes != null) {
            view.setDurationSeconds(minutes * 60);
        }
        if (ban != null) {
            // 以实际封禁记录为准，事件聚合后的最近命中时间不能代表封禁起点。
            view.setRestrictionStartedAt(ban.getCreateTime());
            view.setRestrictionExpiresAt(ban.getExpiresAt());
            view.setReleasedAt(ban.getReleasedAt());
            if (minutes == null && ban.getExpiresAt() != null) {
                view.setDurationSeconds(getDurationSeconds(ban.getCreateTime(), ban.getExpiresAt()));
            }
            if (ban.getReleasedAt() != null) {
                view.setReleasedDurationSeconds(getDurationSeconds(ban.getCreateTime(), ban.getReleasedAt()));
            }
        } else if ("REJECT".equals(event.getActionType())) {
            // 拒绝从本窗口首次超额开始，只持续到该窗口结束。
            view.setRestrictionStartedAt(event.getFirstTime());
            if (event.getRestrictionExpiresAt() != null) {
                view.setDurationSeconds(getDurationSeconds(event.getFirstTime(), event.getRestrictionExpiresAt()));
            }
        } else if (minutes != null && event.getRestrictionExpiresAt() != null) {
            // 同一次处置可能跨统计窗口重复命中，按原定截止时间和本轮时长还原起点。
            view.setRestrictionStartedAt(event.getRestrictionExpiresAt().minusMinutes(minutes));
        }
    }

    /**
     * 按接口时间戳的秒精度计算时长，使历史记录的起止时间和时长一致。
     *
     * @param start 开始时刻
     * @param end 截止时刻
     * @return 持续秒数
     */
    private int getDurationSeconds(LocalDateTime start, LocalDateTime end) {
        long seconds = Duration.between(start.withNano(0), end.withNano(0)).getSeconds();
        return Math.toIntExact(Math.max(0L, seconds));
    }

    /**
     * 批量读取本批事件关联的封禁、启用策略和实时处置标记。
     *
     * @param events 需要判定处置状态的事件
     * @return 列表展示和历史清理共用的处置快照
     */
    private RestrictionSnapshot getRestrictionSnapshot(List<SysSecurityEvent> events) {
        List<Long> blockedEvents = events.stream().filter(row -> "BLOCK".equals(row.getActionType()))
                .map(SysSecurityEvent::getId).toList();
        Map<Long, SysSecurityBan> bans = banService.getSecurityBansByEventIds(blockedEvents);

        LocalDateTime now = DateUtils.currentDateTime();
        List<SysSecurityEvent> pending = events.stream().filter(row -> row.getRestrictionKey() != null
                && row.getRestrictionExpiresAt() != null && row.getRestrictionExpiresAt().isAfter(now)).toList();
        Set<String> ruleCodes = pending.stream().map(SysSecurityEvent::getRuleCode).collect(Collectors.toSet());
        Map<String, SysSecurityPolicy> policies = policyService.getEnabledSecurityPoliciesByRuleCodes(ruleCodes);
        // 策略变更后旧版本的键即使尚未过期也不再执行。只批量读取本页仍可能有效的键。
        String[] keys = pending.stream().filter(row -> {
            SysSecurityPolicy policy = policies.get(row.getRuleCode());
            return policy != null && policy.getRevision().equals(row.getPolicyRevision());
        }).map(SysSecurityEvent::getRestrictionKey).distinct().toArray(String[]::new);
        Map<String, String> states = Map.of();
        if (keys.length > 0) {
            try {
                states = RedisUtils.getClient().getBuckets(StringCodec.INSTANCE).get(keys);
            } catch (RedisException exception) {
                // 区分暂时无法读取和已确认键不存在，历史列表仍可展示数据库中的封禁。
                log.warn("查询安全事件的实时风控状态失败", exception);
                states = null;
            }
        }
        return new RestrictionSnapshot(bans, policies, states, DateUtils.currentDateTime());
    }

    /**
     * @author Jince
     * @date 2026/12/04
     * @description 同一批事件共用的判定时刻和处置记录。
     */
    @RequiredArgsConstructor
    private static final class RestrictionSnapshot {
        private final Map<Long, SysSecurityBan> bans;
        private final Map<String, SysSecurityPolicy> policies;
        private final Map<String, String> states;
        private final LocalDateTime checkedAt;

        /**
         * 根据事件的处置方式和执行记录判断其当前状态。
         *
         * @param event 命中事件
         * @return 本次处置状态编码
         */
        private String getStatus(SysSecurityEvent event) {
            if ("LOG".equals(event.getActionType())) {
                return "NONE";
            }
            if ("BLOCK".equals(event.getActionType())) {
                SysSecurityBan ban = bans.get(event.getId());
                if (ban == null) {
                    return "UNKNOWN";
                }
                String status = ban.getStatusAt(checkedAt);
                return "EXPIRED".equals(status) ? "ENDED" : status;
            }
            LocalDateTime expiresAt = event.getRestrictionExpiresAt();
            if (expiresAt == null) {
                // 旧事件的处置最多持续一天，超过上限后才能确认结束。
                return event.getLastTime().plusDays(1).isAfter(checkedAt) ? "UNKNOWN" : "ENDED";
            }
            if (!expiresAt.isAfter(checkedAt)) {
                return "ENDED";
            }
            SysSecurityPolicy policy = policies.get(event.getRuleCode());
            if (policy == null || !policy.getRevision().equals(event.getPolicyRevision())) {
                return "INACTIVE";
            }
            if (states == null || event.getRestrictionKey() == null) {
                // 缺少处置标记或 Redis 查询失败时保留事件，下次清理再确认状态。
                return "UNKNOWN";
            }
            String state = states.get(event.getRestrictionKey());
            if (state == null) {
                return "INACTIVE";
            }
            if ("REJECT".equals(event.getActionType())) {
                return Long.parseLong(state) >= policy.getTriggerCount() ? "ACTIVE" : "INACTIVE";
            }
            // 同一主体可以多次触发处置，只有本轮的到期时间与标记匹配时才仍有效。
            boolean sameRestriction = Long.parseLong(state) == DateUtils.toDate(expiresAt).getTime();
            return sameRestriction ? "ACTIVE" : "INACTIVE";
        }
    }
}
