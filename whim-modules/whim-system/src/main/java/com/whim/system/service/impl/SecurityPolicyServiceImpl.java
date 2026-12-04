package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.system.mapper.SysSecurityPolicyMapper;
import com.whim.system.model.dto.security.SecurityPolicyUpdateDTO;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.vo.security.SecurityPolicyOptionVO;
import com.whim.system.model.vo.security.SecurityPolicyVO;
import com.whim.system.service.ISecurityPolicyService;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 系统级防护策略及并发编辑控制。
 */
@Service
public class SecurityPolicyServiceImpl extends ServiceImpl<SysSecurityPolicyMapper, SysSecurityPolicy> implements ISecurityPolicyService {
    private static final Map<String, Set<String>> ACTIONS = Map.of(
            "MULTI_FAILURE", Set.of("LOG", "LIMIT", "BLOCK"),
            "ACCOUNT_FAILURE", Set.of("LOG", "LIMIT", "COOLDOWN"),
            "LOGIN_RATE", Set.of("LOG", "LIMIT", "REJECT", "BLOCK"),
            "CAPTCHA_RATE", Set.of("LOG", "LIMIT", "REJECT", "BLOCK"));

    /**
     * 查询全部内置策略。
     *
     * @return 策略视图列表
     */
    @Override
    public List<SecurityPolicyVO> getSecurityPolicies() {
        return BeanConvertUtils.convertList(lambdaQuery().orderByAsc(SysSecurityPolicy::getId).list(), SecurityPolicyVO.class);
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
     * 修改指定版本的防护策略。
     *
     * @param parameter 阈值、处置动作和当前版本
     */
    @Override
    public void updateSecurityPolicy(SecurityPolicyUpdateDTO parameter) {
        SysSecurityPolicy current = lambdaQuery().select(SysSecurityPolicy::getRuleCode)
                .eq(SysSecurityPolicy::getId, parameter.getId()).one();
        if (current == null || !ACTIONS.getOrDefault(current.getRuleCode(), Set.of()).contains(parameter.getActionType())) {
            throw new IllegalArgumentException("该策略不支持所选处置方式");
        }
        // 使用版本作为更新条件，防止覆盖其他管理员的修改；新版本独立统计命中次数。
        SysSecurityPolicy change = BeanConvertUtils.convert(parameter, SysSecurityPolicy.class);
        if (!updateById(change)) {
            throw new IllegalArgumentException("策略已被更新，请刷新后重试");
        }
    }
}
