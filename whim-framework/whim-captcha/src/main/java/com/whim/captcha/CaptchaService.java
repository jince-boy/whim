package com.whim.captcha;

import com.whim.captcha.config.CaptchaProperties;
import com.whim.core.exception.ServiceException;
import com.whim.core.exception.TooManyRequestsException;
import com.whim.core.utils.IdUtils;
import com.whim.redis.utils.RedisUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 按业务场景和请求来源隔离行为验证码，生成与校验可由不同实例执行。
 */
@RequiredArgsConstructor
public class CaptchaService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final CaptchaProperties properties;
    private final RedisConnectionFactory connectionFactory;
    private final Semaphore renderPermits;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 区分有效挑战的作答失败和已失效挑战，供业务侧分别统计。
     */
    public enum Verification {
        PASSED, MISMATCH, EXPIRED
    }

    /**
     * 按允许的题型随机生成一次性验证码，接入方应先执行请求频率限制。
     *
     * @param scene 服务端指定的用途
     * @param source 服务端取得的请求来源
     * @param types 业务已启用的验证码类型
     * @return 仅包含展示所需信息的挑战
     */
    public CaptchaChallenge createCaptcha(String scene, String source, List<CaptchaType> types) {
        if (types.isEmpty()) {
            throw new IllegalArgumentException("至少启用一种验证方式");
        }
        String id = IdUtils.uuid32();
        CaptchaType type = types.get(RANDOM.nextInt(types.size()));
        Map<String, String> answer = new HashMap<>();
        answer.put("type", type.name());
        // 频率策略之外限制单实例同时绘图的数量，避免突发请求排队占满工作线程。
        if (!renderPermits.tryAcquire()) {
            throw new TooManyRequestsException("验证码生成繁忙，请稍后重试");
        }
        CaptchaChallenge captcha;
        try {
            captcha = PuzzleRenderer.render(id, type, answer, properties.getExpiresSeconds(), RANDOM);
        } catch (IOException exception) {
            throw new ServiceException("验证码生成失败，请重新获取", exception);
        } finally {
            renderPermits.release();
        }
        // 不缓存图片及用户轨迹。以 Redis 时间为准，避免多实例时钟偏差影响校验。
        String key = getCaptchaKey(scene, source, id);
        answer.put("issued", Long.toString(RedisUtils.getServerTimeMillis(connectionFactory, key)));
        RedisUtils.setCacheObject(key, answer, Duration.ofSeconds(captcha.getExpiresIn()));
        return captcha;
    }

    /**
     * 原子消费挑战，核对轨迹边界、时间顺序、实际耗时和题型对应的答案。
     *
     * @param scene 服务端指定的用途
     * @param source 服务端取得的请求来源
     * @param types 提交时仍允许的题型
     * @param answer 已通过参数校验的用户作答
     * @return 本次验证结果
     */
    public Verification verifyCaptcha(String scene, String source, List<CaptchaType> types, CaptchaAnswer answer) {
        String key = getCaptchaKey(scene, source, answer.getId());
        // 正确和错误作答都只能提交一次，并发请求中只有一个能取得答案。
        Map<String, String> expected = RedisUtils.takeCacheObject(key);
        if (expected == null) {
            return Verification.EXPIRED;
        }
        // 以服务端保存的题型为准，管理员移除题型后，已发出的旧题失效且不记错。
        CaptchaType type = CaptchaType.valueOf(expected.get("type"));
        if (!types.contains(type)) {
            return Verification.EXPIRED;
        }
        long elapsed = RedisUtils.getServerTimeMillis(connectionFactory, key) - Long.parseLong(expected.get("issued"));
        List<CaptchaAnswer.Point> track = answer.getTrack();
        CaptchaAnswer.Point end = track.getLast();
        if (track.getFirst().getTime() != 0 || end.getTime() > elapsed) {
            return Verification.MISMATCH;
        }
        int previousTime = 0;
        for (CaptchaAnswer.Point point : track) {
            if (point.getTime() < previousTime) {
                return Verification.MISMATCH;
            }
            previousTime = point.getTime();
        }
        boolean passed = type.isClick() ? verifyClicks(track, expected)
                : verifyDrag(track, Integer.parseInt(expected.get("target")));
        return passed ? Verification.PASSED : Verification.MISMATCH;
    }

    /**
     * 顺序核对每个点选位置，所有位置均匹配才通过，不返回单个点的判断结果。
     *
     * @param track 用户按顺序提交的原图坐标
     * @param expected 本次签发时保存的有序目标
     * @return 所有点是否按顺序命中
     */
    private boolean verifyClicks(List<CaptchaAnswer.Point> track, Map<String, String> expected) {
        if (track.size() != ClickRenderer.CLICK_COUNT) {
            return false;
        }
        int radius = properties.getClickRadiusPixels();
        boolean correct = true;
        for (int index = 0; index < track.size(); index++) {
            CaptchaAnswer.Point point = track.get(index);
            if (point.getY() == null || (index > 0 && point.getTime() <= track.get(index - 1).getTime())) {
                return false;
            }
            int dx = point.getX() - Integer.parseInt(expected.get("x" + index));
            int dy = point.getY() - Integer.parseInt(expected.get("y" + index));
            correct &= dx * dx + dy * dy <= radius * radius;
        }
        return correct;
    }

    /**
     * 验证滑块轨迹及末端偏移。旋转和滑动还原也统一使用原图尺度下的滑轨坐标。
     *
     * @param track 拖动或键盘轨迹
     * @param target 服务端生成的目标偏移
     * @return 轨迹与位置是否匹配
     */
    private boolean verifyDrag(List<CaptchaAnswer.Point> track, int target) {
        CaptchaAnswer.Point end = track.getLast();
        if (track.getFirst().getX() != 0 || end.getTime() < properties.getMinDragMillis()) {
            return false;
        }
        boolean moved = false;
        for (CaptchaAnswer.Point point : track) {
            if (point.getY() != null || point.getX() > PuzzleRenderer.TRAVEL) {
                return false;
            }
            if (point.getX() > 0 && point.getX() < end.getX() && point.getTime() > 0) {
                moved = true;
            }
        }
        return moved && Math.abs(end.getX() - target) <= properties.getTolerancePixels();
    }

    /**
     * 将用途和来源一并绑定到挑战，其他场景或来源无法读取和消费。
     *
     * @param scene 业务用途
     * @param source 请求来源
     * @param id 随机挑战编号
     * @return Redis 挑战键
     */
    private String getCaptchaKey(String scene, String source, String id) {
        return "captcha:challenge:" + DigestUtils.sha256Hex(scene + "\n" + source) + ":" + id;
    }
}
