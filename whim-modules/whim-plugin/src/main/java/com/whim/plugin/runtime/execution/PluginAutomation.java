package com.whim.plugin.runtime.execution;

import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.archive.PluginExtensions;
import com.whim.plugin.sdk.PluginEndpoint;
import com.whim.plugin.sdk.runtime.PluginAuthentication;
import com.whim.plugin.service.IInstalledPluginService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 调度已发布插件的后台任务、提交后事件和受授权的插件间服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginAutomation {
    private static final ScopedValue<Integer> EVENT_DEPTH = ScopedValue.newInstance();
    private static final ScopedValue<Boolean> EXTENSION = ScopedValue.newInstance();
    private final IInstalledPluginService installations;
    private final PluginExecution execution;
    private final PlatformTransactionManager transactions;
    private final JavaPluginRunner runner;
    private final RedissonClient redis;
    private final JsonMapper mapper;
    private final Semaphore capacity = new Semaphore(64);
    private final ExecutorService workers = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("whim-plugin-work-", 0).inheritInheritableThreadLocals(false).factory());
    private long lastSecond;

    /**
     * 读取最新提交的配置，使用当前上下文的清单校验，默认值由原包决定。
     *
     * @param digest 当前上下文绑定的归档摘要
     * @param schema 声明
     * @param key 配置名
     * @return 配置值
     */
    JsonNode getSetting(String digest, JsonNode schema, String key) {
        InstalledPlugin item = installations.lambdaQuery().select(InstalledPlugin::getId, InstalledPlugin::getSettingsJson)
                .eq(InstalledPlugin::getSha256, digest).one();
        if (item == null) {
            throw new IllegalArgumentException("配置对应的插件版本不存在");
        }
        return PluginExtensions.getSettings(schema, item.getSettingsJson() == null ? null
                : mapper.readTree(item.getSettingsJson())).get(key);
    }

    /**
     * 使用宿主时区，每秒扫描已提交的任务，停机期间不补跑。
     */
    @Scheduled(fixedDelay = 500)
    public void runJobs() {
        ZonedDateTime now = ZonedDateTime.now().withNano(0);
        long second = now.toEpochSecond();
        if (lastSecond == second) {
            return;
        }
        lastSecond = second;
        runner.getActiveBindings().forEach((id, owner) -> owner.jobs.forEach((name, cron) -> {
            if (owner.grants.contains("plugin.jobs") && now.equals(cron.next(now.minusSeconds(1)))) {
                submit(id, name, () -> runJob(id, owner, name, second));
            }
        }));
    }

    /**
     * 跨节点互斥并按计划秒去重，上一轮尚未完成时跳过重叠执行。
     *
     * @param id 插件标识
     * @param owner 已发布实例
     * @param name 任务名
     * @param second 调度秒
     */
    private void runJob(String id, PluginBindings owner, String name, long second) {
        String key = "plugin:job:" + id + ":" + name;
        RLock lock = redis.getLock(key);
        if (!lock.tryLock()) {
            return;
        }
        try {
            if (redis.getBucket(key + ":" + second, StringCodec.INSTANCE).setIfAbsent("1", Duration.ofMinutes(2))) {
                invoke(id, owner, "job/" + name, () -> {
                    owner.tasks.get(name).run();
                    return null;
                });
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 只在来源事务成功提交后异步投递给当时已声明的订阅者，单个订阅异常不回滚原事务。
     *
     * @param source 来源实例
     * @param event 事件名称
     * @param payload 事件数据
     */
    void publish(PluginBindings source, String event, JsonNode payload) {
        String id = validateCaller(source);
        if (event == null || !source.declarations.path("publishes").has(event)) {
            throw new AccessDeniedException("未声明此插件事件");
        }
        // 订阅者可能反向调用发布方的服务并再次触发原事件，限制异步链长，避免无限投递。
        int depth = EVENT_DEPTH.orElse(0) + 1;
        if (depth > 16) {
            throw new IllegalArgumentException("插件事件连续投递不能超过 16 层");
        }
        JsonNode body = copyPayload(payload);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 每个订阅者获得独立的 JSON 数据和事务。
             */
            @Override
            public void afterCommit() {
                runner.getActiveBindings().forEach((target, owner) -> owner.subscribers.forEach((name, handler) -> {
                    JsonNode spec = owner.declarations.path("subscriptions").get(name);
                    if (owner.grants.contains("plugin.events") && id.equals(spec.get("pluginId").asString())
                            && event.equals(spec.get("event").asString())) {
                        submit(target, name, () -> ScopedValue.where(EVENT_DEPTH, depth).run(() ->
                                invoke(target, owner, "event/" + name, () -> {
                                    handler.receive(id, event, body.deepCopy());
                                    return null;
                                })));
                    }
                }));
            }
        });
    }

    /**
     * 核验供需双方的明确声明，禁止通过内部调用绕开页面操作授权。
     *
     * @param source 来源实例
     * @param target 目标插件
     * @param name 服务名称
     * @param input 请求对象
     * @return 独立的 JSON 响应
     */
    JsonNode request(PluginBindings source, String target, String name, JsonNode input) {
        validateCaller(source);
        if (target == null || name == null || source.declarations.path("dependencies").path(target).path("services")
                .valueStream().noneMatch(item -> name.equals(item.asString()))) {
            throw new AccessDeniedException("插件未声明对此服务的依赖");
        }
        PluginBindings owner = runner.getActiveBindings(target);
        PluginEndpoint service = owner == null ? null : owner.endpoints.get(name);
        if (service == null || !owner.grants.contains("plugin.services")) {
            throw new AccessDeniedException("目标服务未启用或未获授权");
        }
        JsonNode request = copyPayload(input);
        return invoke(target, owner, "service/" + name, () -> copyPayload(service.invoke(request)));
    }

    /**
     * 阻止安装回调、匿名入口、已卸载实例及脱离宿主管理的线程使用内部通道。
     *
     * @param source 来源实例
     * @return 调用者标识
     */
    private String validateCaller(PluginBindings source) {
        String id = source.declarations.get("pluginId").asString();
        if (!TransactionSynchronizationManager.isActualTransactionActive() || !TransactionSynchronizationManager.isSynchronizationActive()
                || runner.getActiveBindings(id) != source || !PluginAuthentication.hasIdentity() && !EXTENSION.orElse(false)) {
            throw new AccessDeniedException("只允许已授权请求或宿主调度的任务访问插件通道");
        }
        return id;
    }

    /**
     * 通过序列化隔离类加载器和可变输入。
     *
     * @param value 业务数据
     * @return 宿主创建的独立节点
     */
    private JsonNode copyPayload(JsonNode value) {
        if (value == null || !value.isObject()) {
            throw new IllegalArgumentException("插件间数据必须是 JSON 对象");
        }
        byte[] bytes = mapper.writeValueAsBytes(value);
        if (bytes.length > 65536) {
            throw new IllegalArgumentException("插件间数据不能超过 64 KiB");
        }
        return mapper.readTree(bytes);
    }

    /**
     * 使用与页面请求一致的事务、共享锁、并发和超时保护，禁止排队工作跨版本执行。
     *
     * @param id 目标插件
     * @param owner 提交工作时的目标实例
     * @param operation 操作标识
     * @param action 所需业务动作
     * @param <T> 响应类型
     * @return 操作结果
     */
    private <T> T invoke(String id, PluginBindings owner, String operation, Supplier<T> action) {
        return execution.invoke(id, operation, transactions, () -> {
            InstalledPlugin item = installations.lambdaQuery().select(InstalledPlugin::getSha256)
                    .eq(InstalledPlugin::getActivePluginId, id).eq(InstalledPlugin::getEnabled, true)
                    .last("LOCK IN SHARE MODE").one();
            if (item == null || !owner.digest.equals(item.getSha256()) || runner.getActiveBindings(id) != owner) {
                throw new AccessDeniedException("插件版本已变更，取消本次调度");
            }
            execution.enterPlugin(id);
            PluginExecution.checkRequestDeadline();
            return ScopedValue.where(EXTENSION, true).call(() -> owner.invokeExtension(action));
        });
    }

    /**
     * 提交有界异步工作，不让慢消费者拖住宿主事务或定时器。
     *
     * @param id 插件标识
     * @param name 操作名
     * @param action 待执行工作
     */
    private void submit(String id, String name, Runnable action) {
        if (!capacity.tryAcquire()) {
            log.warn("插件后台任务已满，跳过本次调度，插件={}，操作={}", id, name);
            return;
        }
        try {
            workers.execute(() -> {
                try {
                    action.run();
                } catch (RuntimeException | LinkageError exception) {
                    log.error("插件异步操作失败，插件={}，操作={}，类型={}", id, name, exception.getClass().getSimpleName());
                } finally {
                    capacity.release();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException exception) {
            capacity.release();
            log.warn("宿主正在停止，取消插件调度，插件={}，操作={}", id, name);
        }
    }

    /**
     * 关闭宿主时停止接收新任务并中断未完成的工作。
     */
    @PreDestroy
    public void shutdown() {
        workers.shutdownNow();
    }
}
