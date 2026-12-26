package com.whim.system.service.impl;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.config.properties.LoginSecurityProperties;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.BeanConvertUtils;
import com.whim.core.utils.DateUtils;
import com.whim.core.utils.IdUtils;
import com.whim.core.utils.SpringUtils;
import com.whim.mybatisplus.model.vo.PageDataVO;
import com.whim.redis.utils.RedisUtils;
import com.whim.system.mapper.SysSecurityBanMapper;
import com.whim.system.model.dto.security.SecurityBanCreateDTO;
import com.whim.system.model.dto.security.SecurityBanQueryDTO;
import com.whim.system.model.dto.security.SecurityBanReleaseDTO;
import com.whim.system.model.entity.SysSecurityBan;
import com.whim.system.model.vo.security.SecurityBanVO;
import com.whim.system.service.ISecurityBanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.redisson.client.RedisException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.net.InetAddress;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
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
@Slf4j
@RequiredArgsConstructor
public class SecurityBanServiceImpl extends ServiceImpl<SysSecurityBanMapper, SysSecurityBan> implements ISecurityBanService {
    private static final String BAN_VERSION = "security:ban:version";
    private final AuthenticationContext authenticationContext;
    private final LoginSecurityProperties properties;
    private volatile BanSnapshot snapshot;
    private volatile boolean pendingInvalidation;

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
                    result.setStatus(row.getStatusAt(now));
                    return result;
                }));
    }

    /**
     * 查询各安全事件触发的封禁，用于判定事件当前的处置状态。
     *
     * @param eventIds 触发自动封禁的事件编号
     * @return 按事件编号索引的封禁生效时间、原定期限和解封时间
     */
    @Override
    public Map<Long, SysSecurityBan> getSecurityBansByEventIds(List<Long> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        // 仅匹配事件自身产生的封禁，同一 IP 的其他封禁不改变该事件的状态。
        return lambdaQuery().select(SysSecurityBan::getEventId, SysSecurityBan::getCreateTime,
                        SysSecurityBan::getExpiresAt, SysSecurityBan::getReleasedAt)
                .in(SysSecurityBan::getEventId, eventIds).list().stream()
                .collect(Collectors.toMap(SysSecurityBan::getEventId, Function.identity()));
    }

    /**
     * 建立人工封禁。
     *
     * @param parameter 封禁地址、期限和原因
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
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
    @Transactional(rollbackFor = Exception.class)
    public void addSecurityBan(String address, Integer minutes, String reason, Long eventId) {
        SysSecurityBan ban = getBanRange(address);
        ban.setEventId(eventId);
        ban.setReason(reason.strip());
        ban.setExpiresAt(minutes == null ? null : LocalDateTime.now().plusMinutes(minutes));
        if (!save(ban)) {
            throw new ServiceException("保存封禁记录失败");
        }
        invalidateBansAfterCommit();
    }

    /**
     * 提前解除尚在生效的封禁并保留处置人。
     *
     * @param parameter 封禁编号及解封原因
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void releaseSecurityBan(SecurityBanReleaseDTO parameter) {
        LocalDateTime now = LocalDateTime.now();
        // 并发解封只接受第一个处置，避免覆盖解封人和原因。
        boolean released = lambdaUpdate().eq(SysSecurityBan::getId, parameter.getId())
                .isNull(SysSecurityBan::getReleasedAt)
                .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, now))
                .set(SysSecurityBan::getReleasedAt, now)
                .set(SysSecurityBan::getReleasedBy, authenticationContext.getUserId())
                .set(SysSecurityBan::getReleaseReason, parameter.getReleaseReason().strip()).update();
        if (!released) {
            throw new IllegalArgumentException("封禁不存在、已到期或已被解除");
        }
        invalidateBansAfterCommit();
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
        boolean banned;
        try {
            if (pendingInvalidation) {
                invalidateBans();
            }
            // 每次只读一个短版本号，避免依赖可能丢失的订阅消息。旧版本的并发回填不会污染新版本。
            String version = RedisUtils.getCacheObject(BAN_VERSION);
            BanSnapshot current = snapshot;
            if (version == null || current == null || !version.equals(current.version)) {
                current = getBanSnapshot();
            }
            banned = current.contains(bytes);
        } catch (RedisException exception) {
            // 缓存不可用时按来源直接核实数据库，不能将缓存异常当成未封禁。
            String key = HexFormat.of().formatHex(bytes);
            banned = lambdaQuery().eq(SysSecurityBan::getAddressFamily, bytes.length == 4 ? 4 : 6)
                    .isNull(SysSecurityBan::getReleasedAt)
                    .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, LocalDateTime.now()))
                    .le(SysSecurityBan::getRangeStart, key).ge(SysSecurityBan::getRangeEnd, key).exists();
        }
        if (banned) {
            throw new AccessDeniedException("当前 IP 已被封禁，无法访问本站");
        }
    }

    /**
     * 提交后通知所有实例丢弃旧封禁版本，回滚不改变缓存。
     */
    private void invalidateBansAfterCommit() {
        // 失效失败时保留重试标志，其他节点最迟在版本到期时重新读取。
        SpringUtils.runAfterCommit(() -> {
            try {
                invalidateBans();
            } catch (RedisException exception) {
                log.error("封禁已提交，更新缓存版本失败，将在下次访问时重试", exception);
            }
        });
    }

    /**
     * 删除跨节点共享的版本，下一次读取会产生新的随机版本。
     */
    private synchronized void invalidateBans() {
        pendingInvalidation = true;
        snapshot = null;
        RedisUtils.deleteObject(BAN_VERSION);
        pendingInvalidation = false;
    }

    /**
     * 按版本加载生效规则，每个实例只在版本变化时重建本地网段索引。
     *
     * @return 当前版本的封禁索引
     */
    private synchronized BanSnapshot getBanSnapshot() {
        Duration lifetime = Duration.ofSeconds(properties.getBanSnapshotSeconds());
        String version = RedisUtils.getCacheObject(BAN_VERSION);
        if (version == null) {
            String candidate = IdUtils.uuid32();
            version = RedisUtils.setObjectIfAbsent(BAN_VERSION, candidate, lifetime)
                    ? candidate : RedisUtils.getCacheObject(BAN_VERSION);
            if (version == null) {
                // 并发失效时直接走单地址数据库检查，避免在同步块内反复争用版本。
                throw new RedisException("封禁缓存版本已失效");
            }
        }
        if (snapshot != null && version.equals(snapshot.version)) {
            return snapshot;
        }
        String key = "security:ban:snapshot:" + version;
        Map<String, String> ranges = RedisUtils.getCacheObject(key);
        if (ranges == null) {
            ranges = new HashMap<>();
            List<SysSecurityBan> active = lambdaQuery().select(SysSecurityBan::getRangeStart, SysSecurityBan::getRangeEnd,
                            SysSecurityBan::getExpiresAt).isNull(SysSecurityBan::getReleasedAt)
                    .and(expiry -> expiry.isNull(SysSecurityBan::getExpiresAt).or().gt(SysSecurityBan::getExpiresAt, LocalDateTime.now()))
                    .list();
            for (SysSecurityBan ban : active) {
                long until = ban.getExpiresAt() == null ? Long.MAX_VALUE : DateUtils.toDate(ban.getExpiresAt()).getTime();
                // 同一网段多条封禁取最晚期限，单条提前解除会触发整个版本重建。
                ranges.merge(ban.getRangeStart() + "/" + ban.getRangeEnd(), Long.toString(until),
                        (left, right) -> Long.parseLong(left) >= Long.parseLong(right) ? left : right);
            }
            RedisUtils.setCacheObject(key, ranges, lifetime);
        }
        snapshot = new BanSnapshot(version, ranges);
        return snapshot;
    }

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 按地址族和主机位数索引，查询成本与封禁记录总数无关。
     */
    private static final class BanSnapshot {
        private final String version;
        private final Map<Integer, Map<BigInteger, Long>> ipv4 = new HashMap<>();
        private final Map<Integer, Map<BigInteger, Long>> ipv6 = new HashMap<>();

        /**
         * 将规范 CIDR 起止地址还原成网段前缀。
         *
         * @param version 共享版本
         * @param ranges 网段及过期时间
         */
        private BanSnapshot(String version, Map<String, String> ranges) {
            this.version = version;
            ranges.forEach((range, deadline) -> {
                int separator = range.indexOf('/');
                BigInteger start = new BigInteger(range.substring(0, separator), 16);
                BigInteger end = new BigInteger(range.substring(separator + 1), 16);
                int hostBits = start.xor(end).bitLength();
                (separator == 8 ? ipv4 : ipv6).computeIfAbsent(hostBits, ignored -> new HashMap<>())
                        .put(start.shiftRight(hostBits), Long.parseLong(deadline));
            });
        }

        /**
         * 任一覆盖该地址的规则尚未到期就拒绝访问。
         *
         * @param bytes 来源地址
         * @return 是否封禁
         */
        private boolean contains(byte[] bytes) {
            Map<Integer, Map<BigInteger, Long>> prefixes = bytes.length == 4 ? ipv4 : ipv6;
            if (prefixes.isEmpty()) {
                return false;
            }
            BigInteger address = new BigInteger(1, bytes);
            long now = System.currentTimeMillis();
            return prefixes.entrySet().stream().anyMatch(entry ->
                    entry.getValue().getOrDefault(address.shiftRight(entry.getKey()), 0L) > now);
        }
    }

    /**
     * 将封禁或查询的 IP 与网段统一解析为可索引的地址范围。
     *
     * @param address IP 字面量或 CIDR 网段
     * @return 仅含地址及范围字段的封禁实体
     */
    private static SysSecurityBan getBanRange(String address) {
        String trimmedAddress = address.strip();
        String[] parts = trimmedAddress.split("/", -1);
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
        ban.setAddress(trimmedAddress);
        ban.setAddressFamily(lower.length == 4 ? 4 : 6);
        ban.setRangeStart(HexFormat.of().formatHex(lower));
        ban.setRangeEnd(HexFormat.of().formatHex(upper));
        return ban;
    }
}
