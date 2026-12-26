package com.whim.plugin.runtime.execution;

import com.whim.core.exception.TooManyRequestsException;
import com.whim.plugin.config.PluginRuntimeProperties.RuntimeLimits;
import com.whim.plugin.model.vo.PluginMonitorVO;
import com.whim.plugin.model.vo.PluginMonitorVO.Incident;
import com.whim.plugin.model.vo.PluginMonitorVO.Minute;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 每个插件独立的滚动计数器、近期耗时样本与单请求半开探测。
 */
@Slf4j
final class PluginMetrics {
    private final Deque<Incident> incidents = new ArrayDeque<>();
    private final Minute[] minutes = new Minute[60];
    private final long[] samples = new long[2048];
    private final long[] times = new long[2048];
    private int cursor;
    private int consecutive;
    private long blockedUntil;
    private long generation;
    private boolean probing;
    private final long[] durations = new long[60];

    /**
     * 在确认已启用的插件身份后分配探测资格。
     *
     * @param operation 操作名称
     * @return 用于排除切换前迟到请求的批次
     */
    synchronized long enter(String operation) {
        if (blockedUntil != 0) {
            if (blockedUntil > System.currentTimeMillis() || probing) {
                reject(operation, "熔断拦截");
                throw new TooManyRequestsException("插件连续运行故障，正在等待恢复");
            }
            probing = true;
        }
        return generation;
    }

    /**
     * 统计限流和熔断拒绝，独立于实际执行业务的失败量。
     *
     * @param operation 操作名
     * @param reason 拒绝类型
     */
    synchronized void reject(String operation, String reason) {
        long now = System.currentTimeMillis();
        addSample(now, 0, false, false, true);
        addIncident(now, operation, 0, reason);
    }

    /**
     * 结束一次请求，仅运行故障参与熔断，参数和权限错误不影响故障计数。
     *
     * @param id 插件标识
     * @param operation 操作名
     * @param batch 进入时的批次
     * @param elapsed 执行毫秒
     * @param error 请求异常
     * @param fault 是否运行故障
     * @param limits 已生效的执行限制
     */
    synchronized void finish(String id, String operation, long batch, long elapsed, Throwable error,
                             boolean fault, RuntimeLimits limits) {
        long now = System.currentTimeMillis();
        boolean slow = elapsed >= limits.getSlowThreshold().toMillis();
        addSample(now, elapsed, error != null, slow, false);
        if (slow || error != null) {
            addIncident(now, operation, elapsed, error == null ? "慢请求"
                    : fault ? "运行故障 · " + error.getClass().getSimpleName() : "业务拒绝");
        }
        // 已解除或重新打开熔断后，旧请求不能改变新一轮探测状态。
        if (batch != generation) {
            return;
        }
        probing = false;
        if (error == null) {
            consecutive = 0;
            blockedUntil = 0;
        } else if (fault && ++consecutive >= limits.getFailureThreshold()) {
            generation++;
            blockedUntil = now + limits.getCircuitDuration().toMillis();
            addIncident(now, operation, elapsed, "连续故障，自动熔断");
            log.error("插件连续运行故障，已熔断，插件={}，次数={}，恢复等待毫秒={}", id, consecutive, blockedUntil - now);
        }
    }

    /**
     * 更新固定窗口，仅对实际执行的请求采集延迟。
     *
     * @param now 当前时间
     * @param elapsed 耗时
     * @param failure 是否失败
     * @param slow 是否慢请求
     * @param rejected 是否被拦截
     */
    private void addSample(long now, long elapsed, boolean failure, boolean slow, boolean rejected) {
        long minute = now / 60000;
        int index = (int) (minute % minutes.length);
        Minute old = minutes[index];
        if (old == null || old.getTime() != minute * 60000) {
            old = new Minute(minute * 60000, 0, 0, 0, 0);
            durations[index] = 0;
        }
        minutes[index] = new Minute(old.getTime(), old.getRequests() + (rejected ? 0 : 1),
                old.getFailures() + (failure ? 1 : 0), old.getSlow() + (slow ? 1 : 0),
                old.getRejected() + (rejected ? 1 : 0));
        if (!rejected) {
            durations[index] += elapsed;
            samples[cursor] = elapsed;
            times[cursor] = now;
            cursor = (cursor + 1) % samples.length;
        }
    }

    /**
     * 保留最近五十条诊断事件。
     *
     * @param now 时间
     * @param operation 操作标识
     * @param elapsed 耗时
     * @param reason 原因
     */
    private void addIncident(long now, String operation, long elapsed, String reason) {
        String safe = operation != null && operation.matches("[a-zA-Z0-9/]{1,128}") ? operation : "未知操作";
        incidents.addFirst(new Incident(now, safe, elapsed, reason));
        if (incidents.size() > 50) {
            incidents.removeLast();
        }
    }

    /**
     * 保留历史样本，解除当前熔断。
     */
    synchronized void reset() {
        consecutive = 0;
        blockedUntil = 0;
        probing = false;
        generation++;
        addIncident(System.currentTimeMillis(), "reset", 0, "管理员解除熔断");
    }

    /**
     * 输出完整分钟序列和最近两千零四十八次调用的精确样本分位数。
     *
     * @param view 当前插件监控结果
     */
    synchronized void snapshot(PluginMonitorVO view) {
        long first = System.currentTimeMillis() / 60000 - minutes.length + 1;
        List<Minute> trend = new ArrayList<>();
        long duration = 0;
        for (long minute = first; minute < first + minutes.length; minute++) {
            int index = (int) (minute % minutes.length);
            Minute point = minutes[index];
            if (point == null || point.getTime() != minute * 60000) {
                trend.add(new Minute(minute * 60000, 0, 0, 0, 0));
                continue;
            }
            trend.add(point);
            view.setRequests(view.getRequests() + point.getRequests());
            view.setFailures(view.getFailures() + point.getFailures());
            view.setRejected(view.getRejected() + point.getRejected());
            view.setSlow(view.getSlow() + point.getSlow());
            duration += durations[index];
        }
        long[] sorted = new long[samples.length];
        int count = 0;
        for (int index = 0; index < samples.length; index++) {
            if (times[index] >= first * 60000) {
                sorted[count++] = samples[index];
            }
        }
        if (count > 0) {
            Arrays.sort(sorted, 0, count);
            view.setP95(sorted[(count * 95 - 1) / 100]);
            view.setP99(sorted[(count * 99 - 1) / 100]);
        }
        view.setAverage(view.getRequests() == 0 ? 0 : (double) duration / view.getRequests());
        view.setTrend(trend);
        view.setConsecutiveFailures(consecutive);
        view.setBlockedUntil(blockedUntil);
        view.setProbing(probing);
        view.setIncidents(incidents.stream().filter(item -> item.getTime() >= first * 60000).toList());
    }
}
