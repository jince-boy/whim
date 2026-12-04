package com.whim.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.system.model.dto.security.SecurityEventQueryDTO;
import com.whim.system.model.entity.SysSecurityEvent;
import com.whim.system.model.entity.SysSecurityPolicy;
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
     * @param policy 命中时的策略快照
     * @param groupKey 本次聚合窗口标识
     * @param ip 首次或后续命中的来源地址
     * @param username 参与本次命中的账号名
     * @param restrictionKey 当前窗口计数或限时处置的 Redis 键
     * @param expiresAt Redis 返回的到期毫秒时间戳，无此期限时为零
     * @param windowEndsAt 本次命中的统计窗口结束毫秒时间戳
     */
    void addSecurityEvent(SysSecurityPolicy policy, String groupKey, String ip, String username,
                          String restrictionKey, long expiresAt, long windowEndsAt);

    /**
     * 分批清理统计窗口已结束且处置已结束的事件历史。
     *
     * @return 是否清理了历史记录
     */
    boolean clearSecurityEventHistory();
}
