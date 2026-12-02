package com.whim.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.system.mapper.SysSecurityEventMapper;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.entity.SysSecurityEvent;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.entity.SysUser;
import com.whim.system.model.enums.SysUserStatus;
import com.whim.system.model.vo.security.SecurityEventVO;
import com.whim.system.service.ISysNoticeService;
import com.whim.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 安全事件的查询、聚合及首次处置。
 */
@Service
@RequiredArgsConstructor
public class SecurityEventService extends ServiceImpl<SysSecurityEventMapper, SysSecurityEvent> {
    private final SecurityBanService banService;
    private final ISysNoticeService noticeService;
    private final ISysUserService userService;

    /**
     * 分页查询近期命中记录。
     *
     * @param query 筛选及分页条件
     * @return 安全事件分页
     */
    public PageDataVO<SecurityEventVO> getSecurityEventPage(SecurityEventQueryDTO query) {
        return new PageDataVO<>(lambdaQuery().eq(query.getId() != null, SysSecurityEvent::getId, query.getId())
                .eq(StringUtils.isNotBlank(query.getIpAddress()), SysSecurityEvent::getIpAddress, StringUtils.trim(query.getIpAddress()))
                .eq(StringUtils.isNotBlank(query.getRuleCode()), SysSecurityEvent::getRuleCode, query.getRuleCode())
                .orderByDesc(SysSecurityEvent::getLastTime, SysSecurityEvent::getId).page(query.getPage())
                .convert(row -> BeanConvertUtils.convert(row, SecurityEventVO.class)));
    }

    /**
     * 独立于登录事务保存事件、自动封禁和通知。
     *
     * @param policy 命中时的策略快照
     * @param groupKey 本次聚合窗口标识
     * @param ip 首次或后续命中的来源地址
     * @param username 参与本次命中的账号名
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void addSecurityEvent(SysSecurityPolicy policy, String groupKey, String ip, String username) {
        SysSecurityEvent event = new SysSecurityEvent();
        event.setId(IdWorker.getId());
        event.setGroupKey(groupKey);
        event.setRuleCode(policy.getRuleCode());
        event.setRuleName(policy.getRuleName());
        event.setIpAddress(ip);
        event.setUsername(StringUtils.left(username, 128));
        event.setActionType(policy.getActionType());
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
            String scope = "CAPTCHA_RATE".equals(policy.getRuleCode()) ? "CAPTCHA" : "LOGIN";
            banService.addSecurityBan(ip, scope, policy.getDurationMinutes(), event.getReason(), event.getId());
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
}
