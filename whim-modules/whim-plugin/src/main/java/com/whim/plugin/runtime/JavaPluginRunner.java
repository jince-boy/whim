package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.config.PluginRuntimeProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 宿主内置的 Java 插件运行器。按插件标识维护独立上下文，按归档摘要区分版本。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class JavaPluginRunner implements AutoCloseable {
    private final PluginRuntimeProperties properties;
    private final PluginHostServices host;
    private final JdbcTemplate jdbc;
    private final Map<String, PluginContext> active = new ConcurrentHashMap<>();
    private boolean closed;

    /**
     * 从宿主已批准的归档启动实例。候选版本就绪前的任何失败都保留原版本。
     *
     * @param archive 经宿主选定的本地安装包
     * @param digest 可信安装记录中的归档摘要
     * @return 包内插件标识
     * @throws IOException 读取归档、加载业务类失败
     */
    public synchronized String startPlugin(Path archive, String digest) throws IOException {
        JavaPluginPackage plugin = JavaPluginPackage.read(archive, digest);
        PluginContext current = active.get(plugin.getManifest().get("pluginId").asString());
        if (current != null && !current.digest.equals(digest)) {
            throw new ServiceException("该插件已有运行版本，请指定原版本摘要后替换");
        }
        return activate(plugin, properties.getJavaGrants().getOrDefault(digest, new JavaGrant()), null, true);
    }

    /**
     * 仅在当前版本与宿主预期一致时替换上下文，不允许候选包占用另一个插件的标识。
     *
     * @param pluginId 当前插件标识
     * @param previousDigest 原活动版本的摘要
     * @param archive 候选安装包
     * @param digest 候选包的批准摘要
     * @throws IOException 读取或启动候选实例失败
     */
    public synchronized void replacePlugin(String pluginId, String previousDigest, Path archive, String digest)
            throws IOException {
        PluginContext previous = active.get(pluginId);
        if (previous == null || !previous.digest.equals(previousDigest)) {
            throw new ServiceException("待替换的插件版本已变化");
        }
        JavaPluginPackage candidate = JavaPluginPackage.read(archive, digest);
        if (!pluginId.equals(candidate.getManifest().get("pluginId").asString())) {
            throw new IllegalArgumentException("候选安装包与当前插件标识不一致");
        }
        activate(candidate, properties.getJavaGrants().getOrDefault(digest, new JavaGrant()), null, false);
    }

    /**
     * 先完整启动候选插件，管理事务提交后才发布。失败只关闭候选，原版本保持可用。
     *
     * @param plugin 已验证的安装包
     * @param grant 本次运行授权
     * @param previousVersion 被替换的版本号
     * @param installing 是否首次启用
     * @return 插件标识
     * @throws IOException 入口或依赖无法加载
     */
    public synchronized String activate(JavaPluginPackage plugin, JavaGrant grant, String previousVersion,
                                        boolean installing) throws IOException {
        if (closed) {
            throw new ServiceException("宿主正在关闭");
        }
        String id = plugin.getManifest().get("pluginId").asString();
        PluginContext candidate = new PluginContext(plugin.getDigest(), plugin.getOperations(), grant, host, jdbc);
        boolean prepared = false;
        try {
            candidate.start(plugin, previousVersion, installing, false);
            // 业务请求持有安装行共享锁，管理事务获得写锁后才能交接同一插件。
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    /**
                     * 仅在数据库正式提交后使新控制器可见。
                     */
                    @Override
                    public void afterCommit() {
                        publish(id, candidate);
                    }

                    /**
                     * 回滚时回收候选类加载器及其业务资源。
                     *
                     * @param status 事务完成状态
                     */
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            candidate.close();
                        }
                    }
                });
            } else {
                publish(id, candidate);
            }
            prepared = true;
            return id;
        } finally {
            if (!prepared) {
                candidate.close();
            }
        }
    }

    /**
     * 原子替换版本索引，已提交的切换不受旧版本清理异常影响。
     *
     * @param id 插件标识
     * @param candidate 已就绪的候选版本
     */
    private synchronized void publish(String id, PluginContext candidate) {
        PluginContext retired = closed ? candidate : active.put(id, candidate);
        if (retired != null) {
            try {
                retired.close();
            } catch (RuntimeException exception) {
                log.warn("旧版插件资源回收异常，插件={}", id, exception);
            }
        }
    }

    /**
     * 在宿主当前请求线程调用精确版本登记的控制器。
     *
     * @param pluginId 插件标识
     * @param digest 目标摘要
     * @param operation 操作名
     * @param input 业务参数
     * @return 控制器执行结果
     */
    public JsonNode invokePlugin(String pluginId, String digest, String operation, JsonNode input) {
        return getActive(pluginId, digest).invoke(pluginId, operation, input, false);
    }

    /**
     * 调用明确公开的查询，不绑定管理员登录身份。
     *
     * @param pluginId 插件标识
     * @param digest 目标摘要
     * @param operation 操作名
     * @param input 查询参数
     * @return 公开查询结果
     */
    public JsonNode invokePublic(String pluginId, String digest, String operation, JsonNode input) {
        return getActive(pluginId, digest).invoke(pluginId, operation, input, true);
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
     * 命令行检查当前版本，返回实际承载它的宿主进程号。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     * @return 宿主进程号
     */
    public long checkPlugin(String pluginId, String digest) {
        getActive(pluginId, digest);
        return ProcessHandle.current().pid();
    }

    /**
     * 保留原详情契约，运行中的版本统一返回宿主进程号。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     * @return 宿主进程号，未运行返回空
     */
    public Long getProcessId(String pluginId, String digest) {
        PluginContext instance = active.get(pluginId);
        return instance != null && instance.digest.equals(digest) ? ProcessHandle.current().pid() : null;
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
            instance.uninstall();
        }
    }

    /**
     * 精确移除当前安装版本。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     */
    public synchronized void stopPlugin(String pluginId, String digest) {
        PluginContext instance = active.get(pluginId);
        if (instance != null && instance.digest.equals(digest) && active.remove(pluginId, instance)) {
            instance.close();
        }
    }

    /**
     * 宿主停止时关闭全部子上下文。
     */
    @Override
    @PreDestroy
    public synchronized void close() {
        closed = true;
        active.forEach((id, instance) -> stopPlugin(id, instance.digest));
    }
}
