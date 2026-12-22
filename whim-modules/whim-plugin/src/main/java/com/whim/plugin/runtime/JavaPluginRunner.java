package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.database.PluginTableDatabase;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 宿主内置的 Java 插件运行器。按插件标识独占进程，按归档摘要区分版本。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class JavaPluginRunner implements AutoCloseable {
    private static final int MAX_ACTIVE = 4;
    private final PluginWorkerLauncher launcher;
    private final PluginRuntimeProperties properties;
    private final PluginHostServices host;
    private final Map<String, Instance> active = new ConcurrentHashMap<>();
    private boolean closed;

    /**
     * 从宿主已批准的归档启动实例。候选进程就绪前的任何失败都保留原版本。
     *
     * @param archive 经宿主选定的本地安装包
     * @param digest 可信安装记录中的归档摘要
     * @return 包内插件标识
     * @throws IOException 读取归档、准备沙箱或进程通信失败
     */
    public synchronized String startPlugin(Path archive, String digest) throws IOException {
        JavaPluginPackage plugin = JavaPluginPackage.read(archive, digest);
        Instance current = active.get(plugin.getManifest().get("pluginId").asString());
        if (current != null && !current.digest.equals(digest)) {
            throw new ServiceException("该插件已有运行版本，请指定原版本摘要后替换");
        }
        return activate(plugin, properties.getJavaGrants().get(digest));
    }

    /**
     * 仅在当前版本与宿主预期一致时替换进程，不允许候选包占用另一个插件的标识。
     *
     * @param pluginId 当前插件标识
     * @param previousDigest 原活动版本的摘要
     * @param archive 候选安装包
     * @param digest 候选包的批准摘要
     * @throws IOException 读取或启动候选实例失败
     */
    public synchronized void replacePlugin(String pluginId, String previousDigest, Path archive, String digest)
            throws IOException {
        Instance previous = active.get(pluginId);
        if (previous == null || !previous.digest.equals(previousDigest)) {
            throw new ServiceException("待替换的插件版本已变化");
        }
        JavaPluginPackage candidate = JavaPluginPackage.read(archive, digest);
        if (!pluginId.equals(candidate.getManifest().get("pluginId").asString())) {
            throw new IllegalArgumentException("候选安装包与当前插件标识不一致");
        }
        activate(candidate, properties.getJavaGrants().get(digest));
    }

    /**
     * 在同一管理锁内完成实例预检与切换，业务请求无需等待其他插件的启动。
     *
     * @param plugin 经过摘要和注册表检查的 Java 安装包
     * @param grant 当前审批生效的资源上限
     * @return 生效的插件标识
     * @throws IOException 启动或通信异常
     */
    public synchronized String activate(JavaPluginPackage plugin, JavaGrant grant) throws IOException {
        if (closed) {
            throw new ServiceException("插件运行器正在关闭");
        }
        String digest = plugin.getDigest();
        String pluginId = plugin.getManifest().get("pluginId").asString();
        Instance previous = active.get(pluginId);
        if (previous != null && previous.digest.equals(digest) && previous.grant == grant
                && previous.process.getHandle().isAlive()) {
            return pluginId;
        }
        if (previous == null && active.size() >= MAX_ACTIVE) {
            throw new ServiceException("运行中的插件已达上限，请先停用空闲插件");
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        PluginProcess candidate = launcher.start(plugin);
        boolean published = false;
        try {
            Map<String, Object> startup = new HashMap<>();
            startup.put("runtime", "java");
            startup.put("backendEntry", plugin.getManifest().get("backendEntry"));
            startup.put("operations", plugin.getOperations());
            startup.put("digest", digest);
            if (grant != null && grant.getDatabase() != null) {
                // 表级运行账号与子进程同寿命，异常退出或事务回滚也必须撤销。
                if (grant.getDatabase() instanceof PluginTableDatabase.Account account) {
                    candidate.setReleaseDatabase(account::close);
                }
                startup.put("database", grant.getDatabase());
            }
            JsonNode response;
            // 启动阶段只允许预检当前版本的业务表，不能借用管理员的业务身份。
            try (PluginInvocation resources = new PluginInvocation(grant, null, null)) {
                response = candidate.invoke(startup, deadline, resources);
            }
            if (!"ready".equals(response.path("type").asString("")) || !digest.equals(response.path("digest").asString(""))
                    || !candidate.getHandle().isAlive()) {
                String error = response.path("error").asString("");
                throw new ServiceException("插件启动失败，请检查入口、控制器和资源配置" +
                        (error.matches("[a-zA-Z0-9.$_@]{1,200}") ? "（" + error + "）" : ""));
            }
            Instance next = new Instance(candidate, digest, plugin.getOperations(), grant);
            // 切换时先等旧调用完成，已排队的旧版本请求在拿到锁后必须重新核对所属实例。
            if (previous != null) {
                previous.lock(deadline);
            }
            try {
                // 旧请求可能长时间占用管道，交接前必须再次确认候选进程可响应。
                JsonNode health = candidate.request(new HashMap<>(Map.of("health", true)), deadline);
                if (!"ready".equals(health.path("type").asString("")) || !digest.equals(health.path("digest").asString(""))
                        || !candidate.getHandle().isAlive()) {
                    throw new IOException("插件候选实例未通过就绪检查");
                }
                active.put(pluginId, next);
                published = true;
                candidate.getHandle().onExit().thenRun(() -> discard(pluginId, next));
                if (TransactionSynchronizationManager.isActualTransactionActive()) {
                    // 行锁保护切换窗口，菜单和安装事务回滚时恢复旧进程。
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        /**
                         * 按事务结果回收旧进程或撤销候选进程。
                         *
                         * @param status 事务最终状态
                         */
                        @Override
                        public void afterCompletion(int status) {
                            if (status == STATUS_COMMITTED) {
                                if (previous != null) {
                                    previous.process.stop();
                                }
                                return;
                            }
                            active.remove(pluginId, next);
                            next.process.close();
                            if (previous != null && previous.process.getHandle().isAlive()) {
                                active.putIfAbsent(pluginId, previous);
                            }
                        }
                    });
                } else if (previous != null) {
                    previous.process.stop();
                }
            } finally {
                if (previous != null) {
                    previous.lock.unlock();
                }
            }
            log.info("Java 插件已启动，插件={}，版本={}，进程号={}", pluginId,
                    plugin.getManifest().get("version").asString(), candidate.getHandle().pid());
            return pluginId;
        } finally {
            if (!published) {
                candidate.close();
            }
        }
    }

    /**
     * 调用已登记的控制器，调用方须先核验当前用户、安装授权及操作权限。
     *
     * @param pluginId 插件标识
     * @param digest 用户发起请求时绑定的版本摘要
     * @param operation 宿主准许的操作
     * @param input 单个业务请求对象
     * @return 插件返回的普通 JSON 数据
     * @throws IOException 进程退出、超时或协议异常
     */
    public JsonNode invokePlugin(String pluginId, String digest, String operation, JsonNode input) throws IOException {
        if (operation == null || input == null || !input.isObject()) {
            throw new IllegalArgumentException("插件操作及请求对象不能为空");
        }
        return exchange(pluginId, digest, operation, input, false);
    }

    /**
     * 只执行归档登记且获得管理员授权的匿名请求，不转交登录快照及系统服务。
     *
     * @param pluginId 插件标识
     * @param digest 版本摘要
     * @param operation 公开操作
     * @param input 查询参数
     * @return 公开业务结果
     * @throws IOException 进程通信失败
     */
    public JsonNode invokePublic(String pluginId, String digest, String operation, JsonNode input) throws IOException {
        return exchange(pluginId, digest, operation, input, true);
    }

    /**
     * 经实际通信管道确认指定版本仍能响应，失败时清理异常进程。
     *
     * @param pluginId 插件标识
     * @param digest 预期版本摘要
     * @return 正常响应的进程号
     * @throws IOException 插件未响应或响应不正确
     */
    public long checkPlugin(String pluginId, String digest) throws IOException {
        return exchange(pluginId, digest, null, null, false).asLong();
    }

    /**
     * 将排队与通信限制在同一截止时间内。健康检查不进入插件业务方法。
     *
     * @param pluginId 插件标识
     * @param digest 预期版本摘要
     * @param operation 操作码，空值代表检查
     * @param input 业务请求
     * @param anonymous 是否为经过公开授权的匿名操作
     * @return 业务结果或运行进程号
     * @throws IOException 连接中断或响应异常
     */
    private JsonNode exchange(String pluginId, String digest, String operation, JsonNode input, boolean anonymous) throws IOException {
        Instance instance = active.get(pluginId);
        if (instance == null || !instance.digest.equals(digest)) {
            throw new ServiceException("插件未运行或版本已变更");
        }
        boolean checking = operation == null;
        if (!checking && !instance.operations.has(operation)) {
            throw new IllegalArgumentException("插件操作未登记");
        }
        if (anonymous && (checking || instance.grant == null || !instance.grant.getServices().contains("plugin.public")
                || !instance.operations.get(operation).path("transport").asString("").startsWith("public"))) {
            throw new IllegalArgumentException("插件操作没有公开授权");
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        instance.lock(deadline);
        try {
            if (active.get(pluginId) != instance) {
                throw new ServiceException("插件已停用或已切换版本");
            }
            Map<String, Object> request = new HashMap<>();
            if (checking) {
                request.put("health", true);
            } else {
                request.put("operation", operation);
                request.put("input", input);
                if (host != null && !anonymous) {
                    // 只从当前宿主请求获取身份，命令模式没有系统用户，业务参数不能注入登录快照。
                    request.put("identity", host.getIdentity(pluginId, operation));
                }
            }
            JsonNode response;
            if (checking) {
                response = instance.process.request(request, deadline);
            } else {
                RuntimeException rejection;
                try (PluginInvocation services = new PluginInvocation(instance.grant, anonymous ? null : host, digest)) {
                    response = instance.process.invoke(request, deadline, services);
                    rejection = services.getRejection();
                } catch (RuntimeException exception) {
                    // 未读完本次请求就异常中断时，不能将管道交给下一位用户。
                    discard(pluginId, instance);
                    throw exception;
                }
                if (rejection != null) {
                    // 仅完整结束的业务请求可复用进程，插件返回的内容不能覆盖宿主的授权判断。
                    String type = response.path("type").asString("");
                    if (!"invalid".equals(type) && !"databaseError".equals(type)
                            && !("result".equals(type) && response.has("data"))) {
                        throw new IOException("宿主拒绝服务后插件未正常结束请求");
                    }
                    throw rejection;
                }
            }
            String type = response.path("type").asString("");
            if (checking && "ready".equals(type) && digest.equals(response.path("digest").asString(""))) {
                return JsonNodeFactory.instance.numberNode(instance.process.getHandle().pid());
            }
            if (!checking && "result".equals(type) && response.has("data")) {
                return response.get("data");
            }
            if (!checking && "databaseError".equals(type)) {
                throw new ServiceException("插件数据库操作失败，请核对业务状态和数据库配置");
            }
            if (!checking && "invalid".equals(type)) {
                String reason = response.path("message").asString("");
                throw new IllegalArgumentException(reason.isBlank() || reason.length() > 200 ? "插件请求无效" : reason);
            }
            throw new IOException("插件执行失败或响应格式无效");
        } catch (IOException exception) {
            // 请求可能已产生业务影响，不能在新进程自动重放。
            discard(pluginId, instance);
            throw exception;
        } finally {
            instance.lock.unlock();
        }
    }

    /**
     * 读取当前摘要关联的实际进程号，不向插件发送业务消息。
     *
     * @param pluginId 插件标识
     * @param digest 安装摘要
     * @return 存活进程号，未运行时为空
     */
    public Long getProcessId(String pluginId, String digest) {
        Instance instance = active.get(pluginId);
        return instance != null && instance.digest.equals(digest) && instance.process.getHandle().isAlive()
                ? instance.process.getHandle().pid() : null;
    }

    /**
     * 只清理仍属于此版本的故障进程，避免延迟到达的退出事件误关新版本。
     *
     * @param pluginId 插件标识
     * @param instance 异常实例
     */
    private void discard(String pluginId, Instance instance) {
        if (active.remove(pluginId, instance)) {
            instance.process.close();
            log.warn("异常退出的插件已回收，插件={}，进程号={}", pluginId, instance.process.getHandle().pid());
        }
    }

    /**
     * 撤下指定版本并限时等待正在执行的调用，已切换的版本不受旧停用事件影响。
     *
     * @param pluginId 插件标识
     * @param digest 本次停用的版本摘要
     */
    public synchronized void stopPlugin(String pluginId, String digest) {
        Instance instance = active.get(pluginId);
        if (instance == null || !instance.digest.equals(digest) || !active.remove(pluginId, instance)) {
            return;
        }
        // 先撤下入口，再限时等待当前调用。超过时限直接终止，不无限等待插件或回调。
        boolean locked = false;
        try {
            locked = instance.lock.tryLock(20, TimeUnit.SECONDS);
            if (locked) {
                instance.process.stop();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            if (locked) {
                instance.lock.unlock();
            } else {
                instance.process.close();
            }
        }
    }

    /**
     * 宿主关闭时禁止新建实例并释放所有插件的进程和工作目录。
     */
    @Override
    @PreDestroy
    public synchronized void close() {
        closed = true;
        active.forEach((pluginId, instance) -> stopPlugin(pluginId, instance.digest));
    }

    /**
     * @author Jince
     * @date 2026/12/22
     * @description 仅持有运行元数据，进程之间不共享管道、账号或类加载器。
     */
    @RequiredArgsConstructor
    private static final class Instance {
        private final PluginProcess process;
        private final String digest;
        private final JsonNode operations;
        private final JavaGrant grant;
        private final ReentrantLock lock = new ReentrantLock(true);

        /**
         * 限时取得实例的管道使用权。
         *
         * @param deadline 总截止时间
         */
        private void lock(long deadline) {
            try {
                if (!lock.tryLock(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                    throw new ServiceException("等待插件完成上一请求超时");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new ServiceException("插件操作已取消");
            }
        }
    }
}
