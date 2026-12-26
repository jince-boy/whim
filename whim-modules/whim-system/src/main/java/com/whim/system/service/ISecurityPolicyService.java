package com.whim.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.system.model.dto.security.LoginPolicyResultDTO;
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
 * @description 系统防护策略管理、登录限制与状态清理。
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
     * 统计一次登录防护尝试或检查已有处置，返回请求决定和本次命中的事件信息。
     *
     * @param policy 已启用的策略
     * @param address 来源地址
     * @param username 登录名或两步验证的账号编号，验证码入口为空
     * @param countAttempt 是否将本次尝试计入统计窗口
     * @return 本次是否拒绝以及需要记录的策略命中信息
     */
    LoginPolicyResultDTO evaluateLoginPolicy(SysSecurityPolicy policy, String address, String username, boolean countAttempt);

    /**
     * 验证码答对后清除当前来源的连续错误次数，保留已有处置和签发配额。
     *
     * @param policy 本次验证码失败策略
     * @param address 来源地址
     */
    void clearCaptchaFailures(SysSecurityPolicy policy, String address);

    /**
     * 改密或找回成功提交后，解除该登录名的失败限制和请求配额。
     *
     * @param username 已核实身份的账号名称
     */
    void clearAccountRestrictionsAfterCommit(String username);

    /**
     * 修改指定版本的防护策略。
     *
     * @param parameter 阈值、处置动作和当前版本
     */
    void updateSecurityPolicy(SecurityPolicyUpdateDTO parameter);
}
