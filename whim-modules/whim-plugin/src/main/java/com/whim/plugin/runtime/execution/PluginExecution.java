package com.whim.plugin.runtime.execution;

import com.whim.core.exception.ServiceException;
import com.whim.core.exception.TooManyRequestsException;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.config.PluginRuntimeProperties.RuntimeLimits;
import com.whim.plugin.model.vo.PluginMonitorVO;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 在原请求线程执行插件，限制并发并为可中断操作提供截止时间。
 */
@Slf4j
@Service
@EnableConfigurationProperties(PluginRuntimeProperties.class)
public class PluginExecution implements AutoCloseable {
    private static final ScopedValue<Deadline> REQUEST = ScopedValue.newInstance();
    private final Map<String, PluginMetrics> metrics = new ConcurrentHashMap<>();
    private final Map<String, Integer> requests = new ConcurrentHashMap<>();
    private final Map<String, RuntimeLimits> overrides = new ConcurrentHashMap<>();
    private final RuntimeLimits defaults;
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("whim-plugin-deadline").inheritInheritableThreadLocals(false).factory());

    /**
     * 启动时校验全局和单插件限制，避免在切换版本时才发现错误。
     *
     * @param properties 宿主运行配置
     */
    public PluginExecution(PluginRuntimeProperties properties) {
        timer.setRemoveOnCancelPolicy(true);
        RuntimeLimits baseline = new RuntimeLimits();
        baseline.setMaxConcurrentRequests(32);
        baseline.setFailureThreshold(5);
        baseline.setCircuitDuration(Duration.ofSeconds(30));
        baseline.setSlowThreshold(Duration.ofSeconds(1));
        baseline.setRequestTimeout(Duration.ofSeconds(30));
        baseline.setStartupTimeout(Duration.ofSeconds(60));
        baseline.setShutdownTimeout(Duration.ofSeconds(15));
        defaults = resolveLimits(properties.getRuntime(), baseline);
        properties.getLimits().forEach((id, limits) -> overrides.put(id, resolveLimits(limits, defaults)));
    }

    /**
     * 单独配置一个限制时仍继承其他全局设置。
     *
     * @param limits 当前配置
     * @param fallback 未声明的默认值
     * @return 生效配置
     */
    private RuntimeLimits resolveLimits(RuntimeLimits limits, RuntimeLimits fallback) {
        RuntimeLimits result = new RuntimeLimits();
        result.setFailureThreshold(Objects.requireNonNullElse(limits.getFailureThreshold(), fallback.getFailureThreshold()));
        result.setCircuitDuration(Objects.requireNonNullElse(limits.getCircuitDuration(), fallback.getCircuitDuration()));
        result.setSlowThreshold(Objects.requireNonNullElse(limits.getSlowThreshold(), fallback.getSlowThreshold()));
        result.setMaxConcurrentRequests(Objects.requireNonNullElse(limits.getMaxConcurrentRequests(), fallback.getMaxConcurrentRequests()));
        result.setRequestTimeout(Objects.requireNonNullElse(limits.getRequestTimeout(), fallback.getRequestTimeout()));
        result.setStartupTimeout(Objects.requireNonNullElse(limits.getStartupTimeout(), fallback.getStartupTimeout()));
        result.setShutdownTimeout(Objects.requireNonNullElse(limits.getShutdownTimeout(), fallback.getShutdownTimeout()));
        if (result.getMaxConcurrentRequests() <= 0 || result.getFailureThreshold() <= 0
                || java.util.stream.Stream.of(result.getRequestTimeout(), result.getCircuitDuration(), result.getSlowThreshold(),
                result.getStartupTimeout(), result.getShutdownTimeout()).anyMatch(value ->
                value.compareTo(Duration.ofMillis(1)) < 0 || value.compareTo(Duration.ofDays(1)) > 0)) {
            throw new IllegalArgumentException("插件并发数与熔断阈值必须为正数，超时时间须在一毫秒到一天之间");
        }
        return result;
    }

    /**
     * 先获取当前插件的名额再借用连接，事务结束前保留名额和安装行共享锁。
     *
     * @param pluginId 请求插件标识
     * @param operation 操作或请求路径
     * @param transactions 宿主事务管理器
     * @param action 业务调用
     * @param <T> 返回类型
     * @return 业务响应
     */
    public <T> T invoke(String pluginId, String operation, PlatformTransactionManager transactions, Supplier<T> action) {
        RuntimeLimits limits = overrides.getOrDefault(pluginId, defaults);
        requests.compute(pluginId, (id, count) -> {
            if (count != null && count >= limits.getMaxConcurrentRequests()) {
                PluginMetrics monitor = metrics.get(id);
                if (monitor != null) {
                    monitor.reject(operation, "并发限流");
                }
                throw new TooManyRequestsException("当前插件请求过多，请稍后重试");
            }
            return count == null ? 1 : count + 1;
        });
        long started = System.nanoTime();
        Invocation invocation = new Invocation();
        Throwable failure = null;
        try {
            Duration timeout = limits.getRequestTimeout();
            TransactionTemplate transaction = new TransactionTemplate(transactions);
            transaction.setTimeout(Math.toIntExact((timeout.toMillis() + 999) / 1000));
            return transaction.execute(status -> {
                // 虚拟线程在 JDBC 读写期间被中断会关闭套接字，导致回滚失败。由事务限制 SQL，
                // 宿主在控制器执行前及提交前核对期限，插件可在耗时步骤之间主动检查。
                try (Deadline deadline = new Deadline(pluginId, operation, timeout, false)) {
                    T result = ScopedValue.where(REQUEST, deadline).where(INVOCATION, invocation).call(action::get);
                    deadline.finish();
                    return result;
                }
            });
        } catch (RuntimeException | Error exception) {
            failure = exception;
            throw exception;
        } finally {
            requests.computeIfPresent(pluginId, (id, count) -> count == 1 ? null : count - 1);
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            if (invocation.metrics != null) {
                // 截止时间由 Deadline 转换成运行异常，不能按总耗时把鉴权拒绝或参数错误算成运行故障。
                boolean fault = failure instanceof ServiceException || failure instanceof Error
                        || failure instanceof org.springframework.dao.DataAccessException
                        || failure instanceof org.springframework.transaction.TransactionException;
                invocation.metrics.finish(pluginId, operation, invocation.batch, elapsed, failure, fault, limits);
            }
            if (elapsed >= limits.getSlowThreshold().toMillis()) {
                log.warn("插件慢请求，插件={}，操作={}，耗时毫秒={}", pluginId, operation, elapsed);
            }
        }
    }

    private static final ScopedValue<Invocation> INVOCATION = ScopedValue.newInstance();

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 在事务完成后记录最终结果，避免把回滚的请求记为成功。
     */
    private static final class Invocation {
        private PluginMetrics metrics;
        private long batch;
    }

    /**
     * 安装行加锁后才登记指标，拒绝由未知标识创建监控对象。
     *
     * @param id 已启用的插件标识
     */
    public void enterPlugin(String id) {
        if (INVOCATION.isBound()) {
            PluginMetrics monitor = metrics.computeIfAbsent(id, ignored -> new PluginMetrics());
            Invocation invocation = INVOCATION.get();
            invocation.batch = monitor.enter(REQUEST.get().operation);
            invocation.metrics = monitor;
        }
    }

    /**
     * 汇总当前节点的插件运行状态。
     *
     * @param view 待填充的插件概况
     */
    public void getMetrics(PluginMonitorVO view) {
        String id = view.getPluginId();
        view.setConcurrent(requests.getOrDefault(id, 0));
        view.setLimit(overrides.getOrDefault(id, defaults).getMaxConcurrentRequests());
        PluginMetrics monitor = metrics.get(id);
        (monitor == null ? new PluginMetrics() : monitor).snapshot(view);
    }

    /**
     * 手动解除熔断，保留历史告警。
     *
     * @param id 插件标识
     */
    public void resetCircuit(String id) {
        PluginMetrics monitor = metrics.get(id);
        if (monitor != null) {
            monitor.reset();
        }
    }

    /**
     * 最后一个版本卸载后释放本机指标。
     *
     * @param id 插件标识
     */
    public void deleteMetrics(String id) {
        metrics.remove(id);
    }

    /**
     * 仅检查当前业务调用，不把请求的期限带入命令行或没有请求身份的生命周期回调。
     */
    public static void checkRequestDeadline() {
        if (REQUEST.isBound() && System.nanoTime() - REQUEST.get().expires >= 0) {
            throw new ServiceException("插件执行超时，请核对业务状态");
        }
    }

    /**
     * 为装配、启动或回收创建独立截止时间。
     *
     * @param pluginId 插件标识
     * @param starting 是否在启动阶段
     * @return 当前线程的超时保护
     */
    public Deadline lifecycle(String pluginId, boolean starting) {
        RuntimeLimits limits = overrides.getOrDefault(pluginId, defaults);
        return new Deadline(pluginId, starting ? "启动" : "关闭",
                starting ? limits.getStartupTimeout() : limits.getShutdownTimeout(), true);
    }

    /**
     * 宿主退出时释放超时调度器。
     */
    @Override
    @PreDestroy
    public void close() {
        timer.shutdownNow();
    }

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 只中断仍在本次调用中的线程，拒绝在超时后提交迟到的结果。
     */
    public final class Deadline implements AutoCloseable {
        private final Thread owner = Thread.currentThread();
        private final ScheduledFuture<?> alarm;
        private final long expires;
        private final String operation;
        private boolean finished;
        private boolean interrupted;

        /**
         * 将中断与取消互斥，定时任务不持有插件类加载器。
         *
         * @param pluginId 插件标识
         * @param operation 操作说明
         * @param timeout 时间上限
         * @param interruptible 是否允许向生命周期回调发送中断
         */
        private Deadline(String pluginId, String operation, Duration timeout, boolean interruptible) {
            this.operation = operation;
            expires = System.nanoTime() + timeout.toNanos();
            alarm = timer.schedule(() -> {
                synchronized (this) {
                    if (finished) {
                        return;
                    }
                    if (interruptible) {
                        interrupted = true;
                        owner.interrupt();
                    }
                }
                log.warn("插件执行超时，插件={}，操作={}，限制毫秒={}，请求中断={}",
                        pluginId, operation, timeout.toMillis(), interruptible);
            }, timeout.toNanos(), TimeUnit.NANOSECONDS);
        }

        /**
         * 即使插件自行吞掉中断，超时后的正常返回也必须回滚。
         */
        public synchronized void finish() {
            close();
            if (interrupted || System.nanoTime() - expires >= 0) {
                throw new ServiceException("插件执行超时，请核对业务状态");
            }
        }

        /**
         * 离开作用域后取消调度，只清除本次保护发出的中断。
         */
        @Override
        public synchronized void close() {
            if (!finished) {
                finished = true;
                alarm.cancel(false);
                if (interrupted) {
                    Thread.interrupted();
                }
            }
        }
    }
}
