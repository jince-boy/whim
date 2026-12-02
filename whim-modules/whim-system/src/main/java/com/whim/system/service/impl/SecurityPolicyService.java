package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.system.mapper.SysSecurityPolicyMapper;
import com.whim.system.model.dto.security.SecurityPolicyUpdateDTO;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.vo.security.SecurityPolicyVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 系统级防护策略及并发编辑控制。
 */
@Service
public class SecurityPolicyService extends ServiceImpl<SysSecurityPolicyMapper, SysSecurityPolicy> {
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
    public List<SecurityPolicyVO> getSecurityPolicies() {
        return BeanConvertUtils.convertList(lambdaQuery().orderByAsc(SysSecurityPolicy::getId).list(), SecurityPolicyVO.class);
    }

    /**
     * 修改指定版本的防护策略。
     *
     * @param parameter 阈值、处置动作和当前版本
     */
    public void updateSecurityPolicy(SecurityPolicyUpdateDTO parameter) {
        SysSecurityPolicy current = getById(parameter.getId());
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
