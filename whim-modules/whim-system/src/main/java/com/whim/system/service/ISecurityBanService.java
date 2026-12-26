package com.whim.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.whim.core.auth.IpAccessPolicy;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.system.model.dto.security.SecurityBanCreateDTO;
import com.whim.system.model.dto.security.SecurityBanQueryDTO;
import com.whim.system.model.dto.security.SecurityBanReleaseDTO;
import com.whim.system.model.entity.SysSecurityBan;
import com.whim.system.model.vo.security.SecurityBanVO;

import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/04
 * @description 系统 IP 封禁管理和全站访问检查。
 */
public interface ISecurityBanService extends IService<SysSecurityBan>, IpAccessPolicy {

    /**
     * 按当前时间查询封禁记录及实际状态。
     *
     * @param query 查询及分页条件
     * @return 封禁记录分页
     */
    PageDataVO<SecurityBanVO> getSecurityBanPage(SecurityBanQueryDTO query);

    /**
     * 查询各安全事件触发的封禁，用于判定事件当前的处置状态。
     *
     * @param eventIds 触发自动封禁的事件编号
     * @return 按事件编号索引的封禁生效时间、原定期限和解封时间
     */
    Map<Long, SysSecurityBan> getSecurityBansByEventIds(List<Long> eventIds);

    /**
     * 建立人工封禁。
     *
     * @param parameter 封禁地址、期限和原因
     */
    void addManualBan(SecurityBanCreateDTO parameter);

    /**
     * 保存规范化的 IPv4 或 IPv6 网段及生效范围。
     *
     * @param address IP 字面量或 CIDR 网段
     * @param minutes 有效分钟数，永久封禁为空
     * @param reason 封禁原因
     * @param eventId 自动封禁关联的事件编号
     */
    void addSecurityBan(String address, Integer minutes, String reason, Long eventId);

    /**
     * 提前解除尚在生效的封禁并保留处置人。
     *
     * @param parameter 封禁编号及解封原因
     */
    void releaseSecurityBan(SecurityBanReleaseDTO parameter);

    /**
     * 清理所有已解封或已到期的封禁历史。
     *
     * @return 是否清理了历史记录
     */
    boolean clearSecurityBanHistory();
}
