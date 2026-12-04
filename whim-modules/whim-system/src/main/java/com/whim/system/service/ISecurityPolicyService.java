package com.whim.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.system.model.dto.security.SecurityPolicyUpdateDTO;
import com.whim.system.model.entity.SysSecurityPolicy;
import com.whim.system.model.vo.security.SecurityPolicyOptionVO;
import com.whim.system.model.vo.security.SecurityPolicyVO;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/04
 * @description 系统防护策略管理及启用规则查询。
 */
public interface ISecurityPolicyService extends IService<SysSecurityPolicy> {

    /**
     * 查询全部内置策略。
     *
     * @return 策略视图列表
     */
    List<SecurityPolicyVO> getSecurityPolicies();

    /**
     * 查询安全事件筛选所用的策略编码和名称，包含已停用的策略。
     *
     * @return 按策略编号排列的选项
     */
    List<SecurityPolicyOptionVO> getSecurityPolicyOptions();

    /**
     * 查询指定规则中已经启用的防护策略。
     *
     * @param ruleCodes 本次检查涉及的规则编码
     * @return 按规则编码索引的已启用策略，迭代顺序为策略编号降序
     */
    Map<String, SysSecurityPolicy> getEnabledSecurityPoliciesByRuleCodes(Collection<String> ruleCodes);

    /**
     * 修改指定版本的防护策略。
     *
     * @param parameter 阈值、处置动作和当前版本
     */
    void updateSecurityPolicy(SecurityPolicyUpdateDTO parameter);
}
