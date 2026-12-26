package com.whim.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.system.model.dto.security.LoginPolicyResultDTO;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.entity.SysSecurityEvent;
import com.whim.system.model.vo.security.SecurityEventVO;

/**
 * @author Jince
 * @date 2026/12/04
 * @description 安全事件记录、查询与清理。
 */
public interface ISecurityEventService extends IService<SysSecurityEvent> {

    /**
     * 分页查询近期命中记录。
     *
     * @param query 筛选及分页条件
     * @return 安全事件分页
     */
    PageDataVO<SecurityEventVO> getSecurityEventPage(SecurityEventQueryDTO query);

    /**
     * 独立于登录事务保存事件、自动封禁和通知。
     *
     * @param hit 本次命中的策略、来源和实际处置结果
     */
    void addSecurityEvent(LoginPolicyResultDTO hit);

    /**
     * 分批清理统计窗口已结束且处置已结束的事件历史。
     *
     * @return 是否清理了历史记录
     */
    boolean clearSecurityEventHistory();
}
