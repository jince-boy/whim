package com.whim.plugin.runtime;

import com.whim.core.exception.ServiceException;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.service.impl.PluginPackagePartService;
import com.whim.plugin.support.PluginPackageReader;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 按安装版本管理有界的进程池。宿主始终持有事务和调用身份，管道只接受有界的 JSON 消息。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginWorkerClient {
    private static final int MAX_PROCESSES = 4;
    private final PluginWorkerLauncher launcher;
    private final PluginPackagePartService packages;
    private final LinkedHashMap<Long, WorkerSlot> workers = new LinkedHashMap<>(8, 0.75F, true);
    private boolean closing;

    /**
     * 启用前在无账号、无数据库、无宿主能力的进程中校验已安装归档和清单。
     *
     * @param plugin 已核验官方来源或已确认风险的安装记录
     * @param manifest 安装清单
     */
    public void preparePlugin(InstalledPlugin plugin, JsonNode manifest) {
        runWorker(plugin, manifest, null);
    }

    /**
     * 独立进程只解析业务字段，不能访问账号、文件流、网络、数据库连接和授权列表。
     *
     * @param plugin 已锁定的安装记录
     * @param manifest 宿主已校验的清单
     * @param command 已鉴权的调用
     * @return 经过字段校验的业务输入
     */
    public JsonNode bindInput(InstalledPlugin plugin, JsonNode manifest, PluginOperationDTO command) {
        Map<String, Object> request = new HashMap<>();
        request.put("operation", command.getOperation());
        request.put("input", command.getInput() == null ? Map.of() : command.getInput());
        return runWorker(plugin, manifest, request);
    }

    /**
     * 每个安装版本独占一个解释进程，异常退出时不重放请求。
     *
     * @param plugin 安装版本
     * @param manifest 已验证清单
     * @param request 本次请求，启用预检时为空
     * @return 绑定结果，预检成功时为空
     */
    private JsonNode runWorker(InstalledPlugin plugin, JsonNode manifest, Map<String, Object> request) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        Long id = plugin.getId();
        WorkerSlot slot = acquire(id, deadline, request == null);
        boolean reusable = false;
        try {
            // 重配时重新初始化，避免上一份授权或旧代码遗留的状态沿用到新授权。
            if (slot.process == null || !slot.process.getHandle().isAlive()
                    || !plugin.getSha256().equals(slot.digest)) {
                if (slot.process != null) {
                    slot.process.stop();
                }
                Path archive = packages.getVerifiedArchive(id, plugin.getSha256());
                try {
                    // 不向进程提供归档路径，核对数据库快照与管理员实际批准的原始 ZIP。
                    if (!PluginPackageReader.readLegacyPackage(archive).getManifest().equals(manifest)) {
                        throw new ServiceException("插件清单与原始归档不一致");
                    }
                    slot.process = launcher.start();
                    slot.digest = plugin.getSha256();
                } finally {
                    Files.deleteIfExists(archive);
                }
                JsonNode startup = slot.process.request(new HashMap<>(Map.of("manifest", manifest)), deadline);
                if (!"ready".equals(startup.path("type").asString("")) || !slot.process.getHandle().isAlive()) {
                    throw new ServiceException("插件清单加载失败");
                }
                log.info("已启动插件子进程，安装记录={}，进程号={}", id, slot.process.getHandle().pid());
            }
            if (request == null) {
                // 预检已完成，启用事务若回滚，必须关闭刚创建的进程。
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    /**
                     * 仅在启用成功时保留本次预检创建的进程。
                     *
                     * @param status 事务最终状态
                     */
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            retire(id, slot);
                        }
                    }
                });
                reusable = true;
                return null;
            }
            JsonNode message = slot.process.request(request, deadline);
            // 协议没有任何回调指令。返回数据不能改变本次绑定的宿主动作。
            String type = message.path("type").asString("");
            if ("result".equals(type) && message.path("data").isObject()) {
                reusable = true;
                return message.get("data");
            }
            if ("invalid".equals(type)) {
                String reason = message.path("message").asString("");
                throw new IllegalArgumentException(reason.isBlank() || reason.length() > 200 ? "插件请求无效" : reason);
            }
            throw new ServiceException("受限插件的字段解析失败");
        } catch (IOException exception) {
            log.warn("插件隔离进程异常，安装记录={}", id, exception);
            throw new ServiceException("插件隔离进程不可用、通信失败或执行超时");
        } finally {
            synchronized (workers) {
                if (!reusable || slot.retired || closing) {
                    workers.remove(id, slot);
                    reusable = false;
                }
                slot.busy = false;
                slot.lastUse = System.nanoTime();
                workers.notifyAll();
            }
            if (!reusable && slot.process != null) {
                slot.process.close();
            }
        }
    }

    /**
     * 为同一安装版本顺序分配管道。达到上限时仅回收最久未使用的空闲进程。
     *
     * @param id 安装记录主键
     * @param deadline 包含排队时间的截止时间
     * @param preparing 是否需要替换上次启用的进程
     * @return 当前请求独占的进程位置
     */
    private WorkerSlot acquire(Long id, long deadline, boolean preparing) {
        WorkerSlot evicted = null;
        WorkerSlot slot;
        synchronized (workers) {
            while (true) {
                if (closing || System.nanoTime() >= deadline) {
                    throw new ServiceException("插件执行资源繁忙，请稍后重试");
                }
                slot = workers.get(id);
                // 启用操作独占新的位置。延迟到达的旧事务回调只能回收自己持有的那一代。
                if (slot != null && !slot.busy && preparing) {
                    evicted = workers.remove(id);
                    slot = null;
                }
                if (slot == null) {
                    if (workers.size() >= MAX_PROCESSES) {
                        evicted = workers.values().stream().filter(worker -> !worker.busy).findFirst()
                                .orElseThrow(() -> new ServiceException("插件执行资源繁忙，请稍后重试"));
                        workers.values().remove(evicted);
                    }
                    slot = new WorkerSlot();
                    workers.put(id, slot);
                }
                if (!slot.busy) {
                    slot.busy = true;
                    break;
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(workers, deadline - System.nanoTime());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new ServiceException("插件执行已取消");
                }
            }
        }
        if (evicted != null) {
            evicted.process.stop();
        }
        return slot;
    }

    /**
     * 事务提交后再回收停用或卸载的版本，回滚时仍可继续使用现有进程。
     *
     * @param id 安装记录主键
     */
    public void stopAfterCommit(Long id) {
        WorkerSlot current;
        synchronized (workers) {
            current = workers.get(id);
        }
        if (current != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /**
                 * 只停止本次停用对应的进程，避免误关重新启用的版本。
                 */
                @Override
                public void afterCommit() {
                    retire(id, current);
                }
            });
        }
    }

    /**
     * 从进程池撤下指定版本，忙碌时由持有管道的请求在退出时完成回收。
     *
     * @param id 安装记录主键
     * @param slot 要回收的进程位置
     */
    private void retire(Long id, WorkerSlot slot) {
        synchronized (workers) {
            if (workers.get(id) != slot) {
                return;
            }
            slot.retired = true;
            if (slot.busy) {
                return;
            }
            workers.remove(id);
        }
        slot.process.stop();
    }

    /**
     * 定时回收已退出或空闲五分钟的插件，下次已授权调用自动恢复。
     */
    @Scheduled(fixedDelay = 30, timeUnit = TimeUnit.SECONDS)
    public void releaseIdleWorkers() {
        List<WorkerSlot> idle = new ArrayList<>();
        synchronized (workers) {
            workers.values().removeIf(slot -> {
                if (!slot.busy && (!slot.process.getHandle().isAlive()
                        || System.nanoTime() - slot.lastUse >= TimeUnit.MINUTES.toNanos(5))) {
                    idle.add(slot);
                    return true;
                }
                return false;
            });
        }
        idle.forEach(slot -> slot.process.stop());
    }

    /**
     * 宿主退出时停止接收新调用，释放所有子进程。
     */
    @PreDestroy
    public void close() {
        Map<Long, WorkerSlot> current;
        synchronized (workers) {
            closing = true;
            current = Map.copyOf(workers);
            workers.notifyAll();
        }
        current.forEach(this::retire);
    }

    /**
     * @author Jince
     * @date 2026/12/16
     * @description 通过进程池监视器管理占用和回收状态，不保存用户身份或事务。
     */
    private static final class WorkerSlot {
        private PluginProcess process;
        private String digest;
        private boolean busy;
        private boolean retired;
        private long lastUse;
    }
}
