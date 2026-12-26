package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.database.PluginTableDatabase;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.execution.PluginAutomation;
import com.whim.plugin.runtime.execution.PluginBindings;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.runtime.host.PluginHostServices;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 宿主内置的 Java 插件运行器。按插件标识维护独立上下文，按归档摘要区分版本。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class JavaPluginRunner implements AutoCloseable {
    private final PluginHostServices host;
    private final PluginTableDatabase tables;
    private final ObjectProvider<PluginAutomation> automation;
    private final Map<String, PluginContext> active = new ConcurrentHashMap<>();
    private final PluginExecution execution;
    private volatile boolean closed;

    /**
     * 在执行数据库变更前装配独立的离线上下文，不连接业务库，不执行生命周期回调。
     *
     * @param plugin 已核验的候选插件
     * @param execution 本次校验的执行限制
     * @throws IOException 插件依赖无法加载
     */
    public static void inspect(JavaPluginPackage plugin, PluginExecution execution) throws IOException {
        String id = plugin.getManifest().get("pluginId").asString();
        String prefix = plugin.getResources().keySet().stream().anyMatch(name -> name.startsWith("database/migration/"))
                ? "" : null;
        try (PluginExecution.Deadline deadline = execution.lifecycle(id, true);
             PluginContext context = new PluginContext(plugin.getDigest(), plugin.getOperations(), Set.of(), prefix,
                     null, null, null)) {
            context.start(plugin, null, false, true);
            deadline.finish();
        }
    }

    /**
     * 仅给本机开发监听器复用当前已启用实例的授权与安装标识。
     *
     * @param plugin 新构建的同契约插件
     * @param digest 当前安装摘要
     * @throws IOException 无法启动候选版本
     */
    public void reloadPlugin(JavaPluginPackage plugin, String digest) throws IOException {
        PluginContext previous = getActive(plugin.getManifest().get("pluginId").asString(), digest);
        activate(plugin, previous.grants, previous.tablePrefix, null, false, digest);
    }

    /**
     * 装配候选上下文，在管理事务提交后交接。
     *
     * @param plugin 已验包的代码
     * @param grants 已确认的权限集合
     * @param tablePrefix 业务表前缀，未申请数据库能力时为空
     * @param previousVersion 升级前的版本号
     * @param installing 是否首次启用
     * @param installedDigest 授权绑定的安装包摘要
     * @throws IOException 无法启动插件
     */
    public void activate(JavaPluginPackage plugin, Set<String> grants, String tablePrefix, String previousVersion,
                         boolean installing, String installedDigest) throws IOException {
        if (closed) {
            throw new ServiceException("宿主正在关闭");
        }
        String id = plugin.getManifest().get("pluginId").asString();
        // 调度器会读取活动实例，延迟到实际装配时再获取，避免启动期循环注入。
        PluginContext candidate = new PluginContext(installedDigest, plugin.getOperations(), Set.copyOf(grants),
                tablePrefix, host, tables, automation.getObject());
        boolean prepared = false;
        try {
            try (PluginExecution.Deadline deadline = execution.lifecycle(id, true)) {
                candidate.start(plugin, previousVersion, installing, false);
                deadline.finish();
            }
            // 业务请求持有安装行共享锁，管理事务获得写锁后才能交接同一插件。
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    private PluginContext retired = candidate;

                    /**
                     * 在菜单通知等外部回调之前完成版本切换，避免通知故障阻断发布。
                     *
                     * @return 事务回调顺序
                     */
                    @Override
                    public int getOrder() {
                        return Ordered.HIGHEST_PRECEDENCE + 1;
                    }

                    /**
                     * 仅在数据库正式提交后使新控制器可见。
                     */
                    @Override
                    public void afterCommit() {
                        retired = publish(id, candidate);
                    }

                    /**
                     * 回滚时回收候选类加载器及其业务资源。
                     *
                     * @param status 事务完成状态
                     */
                    @Override
                    public void afterCompletion(int status) {
                        // 组织锁的高优先级回调已经释放，耗时的停用回调只阻塞同一插件。
                        retire(id, retired);
                    }
                });
            } else {
                retire(id, publish(id, candidate));
            }
            prepared = true;
        } finally {
            if (!prepared) {
                retire(id, candidate);
            }
        }
    }

    /**
     * 原子替换版本索引，已提交的切换不受旧版本清理异常影响。
     *
     * @param id 插件标识
     * @param candidate 已就绪的候选版本
     * @return 需要回收的旧实例，宿主关闭期间返回候选实例
     */
    private synchronized PluginContext publish(String id, PluginContext candidate) {
        // 仅保护关闭标志与索引替换，装配、迁移和回收均不持有此监视器。
        return closed ? candidate : active.put(id, candidate);
    }

    /**
     * 在版本已经撤下后回收旧上下文，清理失败不可逆转已经提交的切换。
     *
     * @param id 插件标识
     * @param retired 被撤下或未提交的实例
     */
    private void retire(String id, PluginContext retired) {
        if (retired != null) {
            try (PluginExecution.Deadline deadline = execution.lifecycle(id, false)) {
                retired.close();
                deadline.finish();
            } catch (RuntimeException exception) {
                log.warn("旧版插件资源回收异常，插件={}", id, exception);
            }
        }
    }

    /**
     * 供调度器遍历已提交的实例，执行前仍需核对安装行和实例身份。
     *
     * @return 按插件标识索引的扩展绑定快照
     */
    public Map<String, PluginBindings> getActiveBindings() {
        return active.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                entry -> entry.getValue().bindings));
    }

    /**
     * 查询当前活动实例，避免单个请求复制全部插件映射。
     *
     * @param pluginId 插件标识
     * @return 当前版本的扩展绑定，未运行时为空
     */
    public PluginBindings getActiveBindings(String pluginId) {
        PluginContext instance = active.get(pluginId);
        return instance == null ? null : instance.bindings;
    }

    /**
     * 在调用线程执行当前版本的业务操作，公开入口不传递登录身份。
     *
     * @param pluginId 插件标识
     * @param digest 已授权的安装包摘要
     * @param operation 操作码
     * @param input 业务输入
     * @param anonymous 是否来自公开入口
     * @return 已序列化的业务响应
     */
    public JsonNode invokePlugin(String pluginId, String digest, String operation, JsonNode input, boolean anonymous) {
        return getActive(pluginId, digest).invoke(pluginId, operation, input, anonymous);
    }

    /**
     * 只允许使用本次请求锁定的版本。
     *
     * @param id 插件标识
     * @param digest 目标摘要
     * @return 已发布的插件上下文
     */
    private PluginContext getActive(String id, String digest) {
        PluginContext instance = active.get(id);
        if (instance == null || !instance.digest.equals(digest)) {
            throw new ServiceException("插件未运行或版本已变更");
        }
        return instance;
    }

    /**
     * 检查当前 JVM 是否正在提供指定版本的服务。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     * @return 运行实例是否与安装版本匹配
     */
    public boolean isRunning(String pluginId, String digest) {
        PluginContext instance = active.get(pluginId);
        return instance != null && instance.digest.equals(digest);
    }

    /**
     * 只通知实际运行的版本，不为卸载而启动未授权的代码。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     */
    public void uninstallPlugin(String pluginId, String digest) {
        PluginContext instance = active.get(pluginId);
        if (instance != null && instance.digest.equals(digest)) {
            try (PluginExecution.Deadline deadline = execution.lifecycle(pluginId, false)) {
                instance.uninstall();
                deadline.finish();
            }
        }
    }

    /**
     * 精确移除当前安装版本。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     */
    public void stopPlugin(String pluginId, String digest) {
        PluginContext instance = active.get(pluginId);
        if (instance != null && instance.digest.equals(digest) && active.remove(pluginId, instance)) {
            retire(pluginId, instance);
        }
    }

    /**
     * 宿主停止时关闭全部子上下文。
     */
    @Override
    @PreDestroy
    public void close() {
        synchronized (this) {
            closed = true;
        }
        active.forEach((id, instance) -> stopPlugin(id, instance.digest));
    }
}
