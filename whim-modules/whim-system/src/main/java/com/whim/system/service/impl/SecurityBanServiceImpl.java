package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.system.mapper.SysSecurityBanMapper;
import com.whim.system.model.dto.security.SecurityBanCreateDTO;
import com.whim.system.model.dto.security.SecurityBanQueryDTO;
import com.whim.system.model.dto.security.SecurityBanReleaseDTO;
import com.whim.system.model.entity.SysSecurityBan;
import com.whim.system.model.vo.security.SecurityBanVO;
import com.whim.system.service.ISecurityBanService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 管理来源 IP 与网段的全站封禁。
 */
@Service
@RequiredArgsConstructor
public class SecurityBanServiceImpl extends ServiceImpl<SysSecurityBanMapper, SysSecurityBan> implements ISecurityBanService {
    private final AuthenticationContext authenticationContext;

    /**
     * 按当前时间查询封禁记录及实际状态。
     *
     * @param query 查询及分页条件
     * @return 封禁记录分页
     */
    @Override
    public PageDataVO<SecurityBanVO> getSecurityBanPage(SecurityBanQueryDTO query) {
        LocalDateTime now = LocalDateTime.now();
        LambdaQueryChainWrapper<SysSecurityBan> records = lambdaQuery()
                .isNull(SysSecurityBan::getHistoryClearedAt)
                .eq(query.getEventId() != null, SysSecurityBan::getEventId, query.getEventId());
        if (StringUtils.isNotBlank(query.getAddress())) {
            // 单个地址也能查出覆盖它的网段；输入网段则匹配与该范围重叠的封禁。
            SysSecurityBan range = getBanRange(query.getAddress());
            records.eq(SysSecurityBan::getAddressFamily, range.getAddressFamily())
                    .le(SysSecurityBan::getRangeStart, range.getRangeEnd()).ge(SysSecurityBan::getRangeEnd, range.getRangeStart());
        }
        if ("ACTIVE".equals(query.getStatus())) {
            records.isNull(SysSecurityBan::getReleasedAt)
                    .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, now));
        } else if ("EXPIRED".equals(query.getStatus())) {
            records.isNull(SysSecurityBan::getReleasedAt).le(SysSecurityBan::getExpiresAt, now);
        } else if ("RELEASED".equals(query.getStatus())) {
            records.isNotNull(SysSecurityBan::getReleasedAt);
        }
        return new PageDataVO<>(records.orderByDesc(SysSecurityBan::getCreateTime, SysSecurityBan::getId)
                .page(query.getPage()).convert(row -> {
                    SecurityBanVO result = BeanConvertUtils.convert(row, SecurityBanVO.class);
                    boolean expired = row.getExpiresAt() != null && !row.getExpiresAt().isAfter(now);
                    result.setStatus(row.getReleasedAt() != null ? "RELEASED" : expired ? "EXPIRED" : "ACTIVE");
                    return result;
                }));
    }

    /**
     * 查询各安全事件触发的封禁，用于判定事件当前的处置状态。
     *
     * @param eventIds 触发自动封禁的事件编号
     * @return 按事件编号索引的封禁期限和解封时间
     */
    @Override
    public Map<Long, SysSecurityBan> getSecurityBansByEventIds(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        // 仅匹配事件自身产生的封禁，同一 IP 的其他封禁不改变该事件的状态。
        return lambdaQuery().select(SysSecurityBan::getEventId, SysSecurityBan::getExpiresAt, SysSecurityBan::getReleasedAt)
                .in(SysSecurityBan::getEventId, eventIds).list().stream()
                .collect(Collectors.toMap(SysSecurityBan::getEventId, Function.identity()));
    }

    /**
     * 建立人工封禁。
     *
     * @param parameter 封禁地址、期限和原因
     */
    @Override
    public void addManualBan(SecurityBanCreateDTO parameter) {
        // 必须明确选择永久封禁，漏传限时时长不能意外产生永久记录。
        if (parameter.isPermanent() && parameter.getDurationMinutes() != null) {
            throw new IllegalArgumentException("永久封禁无需填写时长");
        }
        if (!parameter.isPermanent() && parameter.getDurationMinutes() == null) {
            throw new IllegalArgumentException("请填写限时封禁时长");
        }
        addSecurityBan(parameter.getAddress(), parameter.getDurationMinutes(), parameter.getReason(), null);
    }

    /**
     * 保存规范化的 IPv4 或 IPv6 网段及生效范围。
     *
     * @param address IP 字面量或 CIDR 网段
     * @param minutes 有效分钟数，永久封禁为空
     * @param reason 封禁原因
     * @param eventId 自动封禁关联的事件编号
     */
    @Override
    public void addSecurityBan(String address, Integer minutes, String reason, Long eventId) {
        SysSecurityBan ban = getBanRange(address);
        ban.setEventId(eventId);
        ban.setReason(reason.strip());
        ban.setExpiresAt(minutes == null ? null : LocalDateTime.now().plusMinutes(minutes));
        save(ban);
    }

    /**
     * 提前解除尚在生效的封禁并保留处置人。
     *
     * @param parameter 封禁编号及解封原因
     */
    @Override
    public void releaseSecurityBan(SecurityBanReleaseDTO parameter) {
        LocalDateTime now = LocalDateTime.now();
        // 并发解封只接受第一个处置，避免覆盖解封人和原因。
        if (!lambdaUpdate().eq(SysSecurityBan::getId, parameter.getId()).isNull(SysSecurityBan::getReleasedAt)
                .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, now))
                .set(SysSecurityBan::getReleasedAt, now)
                .set(SysSecurityBan::getReleasedBy, authenticationContext.getUserId())
                .set(SysSecurityBan::getReleaseReason, parameter.getReleaseReason().strip()).update()) {
            throw new IllegalArgumentException("封禁不存在、已到期或已被解除");
        }
    }

    /**
     * 清理所有已解封或已到期的封禁历史。
     *
     * @return 是否清理了历史记录
     */
    @Override
    public boolean clearSecurityBanHistory() {
        LocalDateTime now = LocalDateTime.now();
        // 在同一条更新中校验期限；关联事件仍可读取原定期限和实际解封时间。
        return lambdaUpdate().isNull(SysSecurityBan::getHistoryClearedAt)
                .and(ended -> ended.le(SysSecurityBan::getReleasedAt, now).or().le(SysSecurityBan::getExpiresAt, now))
                .set(SysSecurityBan::getHistoryClearedAt, now).update();
    }

    /**
     * 校验来源地址是否可以访问站点。
     *
     * @param address 容器确认的客户端地址
     */
    @Override
    public void checkIpAccess(String address) {
        if (address == null) {
            throw new AccessDeniedException("无法识别请求来源");
        }
        byte[] bytes = InetAddress.ofLiteral(address).getAddress();
        String key = HexFormat.of().formatHex(bytes);
        // 同一 IP 可能同时命中多条记录，任一有效封禁都阻止访问。
        if (lambdaQuery().eq(SysSecurityBan::getAddressFamily, bytes.length == 4 ? 4 : 6)
                .isNull(SysSecurityBan::getReleasedAt)
                .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, LocalDateTime.now()))
                .le(SysSecurityBan::getRangeStart, key).ge(SysSecurityBan::getRangeEnd, key).exists()) {
            throw new AccessDeniedException("当前 IP 已被封禁，无法访问本站");
        }
    }

    /**
     * 将封禁或查询的 IP 与网段统一解析为可索引的地址范围。
     *
     * @param address IP 字面量或 CIDR 网段
     * @return 仅含地址及范围字段的封禁实体
     */
    private static SysSecurityBan getBanRange(String address) {
        String[] parts = address.strip().split("/", -1);
        byte[] lower;
        int prefix;
        try {
            lower = InetAddress.ofLiteral(parts[0]).getAddress();
            prefix = parts.length == 1 ? lower.length * 8 : Integer.parseUnsignedInt(parts[1]);
            if (parts.length > 2 || prefix < 0 || prefix > lower.length * 8 || parts[0].contains("%")) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("请输入有效的 IP 地址或 CIDR 网段");
        }
        byte[] upper = lower.clone();
        // 同族地址转换为固定长度十六进制，索引比较与无符号地址顺序一致。
        for (int bit = prefix; bit < lower.length * 8; bit++) {
            int mask = 1 << (7 - bit % 8);
            lower[bit / 8] &= (byte) ~mask;
            upper[bit / 8] |= (byte) mask;
        }
        SysSecurityBan ban = new SysSecurityBan();
        ban.setAddress(address.strip());
        ban.setAddressFamily(lower.length == 4 ? 4 : 6);
        ban.setRangeStart(HexFormat.of().formatHex(lower));
        ban.setRangeEnd(HexFormat.of().formatHex(upper));
        return ban;
    }
}
