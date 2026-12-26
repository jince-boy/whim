package com.whim.plugin.runtime.lifecycle;

import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.IdUtils;
import com.whim.plugin.database.PluginTableDatabase;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginDeployment;
import com.whim.plugin.model.entity.PluginDeployment.Stage;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.archive.JavaPluginPackage;
import com.whim.plugin.runtime.archive.PluginReleasePolicy;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.runtime.web.PluginSite;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.service.IPluginAttachmentService;
import com.whim.plugin.service.IPluginDeploymentService;
import com.whim.plugin.service.IPluginPackagePartService;
import com.whim.plugin.support.PluginLifecycleLock;
import com.whim.plugin.support.PluginMenuSynchronizer;
import com.whim.sse.SseEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 按安装行交接 Java 插件上下文、业务表、页面与授权。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginReleaseCoordinator {
    private final IInstalledPluginService installations;
    private final IPluginPackagePartService packages;
    private final PluginMenuSynchronizer menus;
    private final PluginLifecycleLock lifecycleLock;
    private final IPluginDeploymentService deployments;
    private final PluginDependencyResolver dependencies;
    private final IPluginAttachmentService attachments;
    private final PluginReleasePolicy policy;
    private final PluginTableDatabase tables;
    private final JavaPluginRunner runner;
    private final PluginExecution execution;
    private final PluginSite site;
    private final JsonMapper mapper;
    private final PlatformTransactionManager transactions;
    private final ObjectProvider<SseEventPublisher> events;

    /**
     * 在管理事务内锁定旧版本，验证当前归档后准备候选并交接授权。
     *
     * @param plugin 已取得写锁的安装记录
     * @param change 管理员确认的版本与授权
     */
    public void activate(InstalledPlugin plugin, PluginActivationDTO change) {
        String pluginId = plugin.getPluginId();
        InstalledPlugin current = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId)
                .last("FOR UPDATE").one();
        boolean switching = current != null && !current.getId().equals(plugin.getId());
        // 已卸载的记录受逻辑删除过滤。只有不存在现役数据归属时，才允许接回唯一保留的那一份。
        InstalledPlugin owner = installations.lambdaQuery().eq(InstalledPlugin::getDataOwner, pluginId)
                .last("FOR UPDATE").one();
        boolean restoring = false;
        String expectedDigest = switching ? current.getSha256() : null;
        if (owner == null) {
            owner = installations.lockUninstalledDataOwner(pluginId);
            if (owner != null) {
                if (!"retained".equals(owner.getDataState()) || !owner.ownsBusinessTables()) {
                    throw new ServiceException("插件数据尚未清理完成或归属不一致，已停止启用");
                }
                restoring = true;
            }
        }
        // 无活动版本时仍可能有停用或已卸载的数据归属者，不能跳过换包确认。
        if (current == null && owner != null && !owner.getSha256().equals(plugin.getSha256())) {
            expectedDigest = owner.getSha256();
        }
        if (!Objects.equals(expectedDigest, change.getPreviousDigest())) {
            throw new AccessDeniedException("活动版本或数据归属已变化，请刷新详情并确认待替换的版本");
        }
        PluginDeployment deployment = deployments.addDeployment(plugin, expectedDigest);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 回滚保留中断阶段，提交后只有运行实例和页面均已发布才能确认成功。
             *
             * @param status 版本交接事务结果
             */
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    String reason = "部署在 " + deployment.getStage() + " 阶段回滚";
                    if (deployment.getFailureReason() != null) {
                        reason += "，" + deployment.getFailureReason();
                    }
                    deployments.updateStage(deployment, Stage.FAILED, reason.substring(0, Math.min(300, reason.length())));
                } else if (status == STATUS_COMMITTED && deployment.getStage() == Stage.SUCCESS) {
                    deployments.updateStage(deployment, Stage.SUCCESS, null);
                }
            }
        });
        try {
            if (owner != null && !plugin.getInstallSource().equals(owner.getInstallSource())) {
                throw new AccessDeniedException("不能跨安装渠道继承插件数据");
            }
            JavaPluginPackage archive = getArchive(plugin, change.getGrants());
            dependencies.validateDependencies(plugin, true);
            // 业务请求共享读锁，升级取得写锁后才允许切换版本和变更结构。
            String prefix = startPlugin(archive, change.getGrants(), owner,
                    switching ? current : owner, plugin.getAttachmentOwnerId() == null, deployment);
            String identity = prefix == null ? null : tables.getDatabaseIdentity(prefix, owner);
            // 只有成功接管原数据的版本才能继续分发其中引用的附件。卸载后同名重装另开命名空间。
            Long attachmentOwner = owner == null || owner.getAttachmentOwnerId() == null
                    ? plugin.getId() : owner.getAttachmentOwnerId();
            if (switching) {
                installations.lambdaUpdate().eq(InstalledPlugin::getId, current.getId())
                        .set(InstalledPlugin::getActivePluginId, null).set(InstalledPlugin::getEnabled, false)
                        .set(InstalledPlugin::getSavedGrants, current.getRuntimeGrants())
                        .set(InstalledPlugin::getRuntimeGrants, "[]").set(InstalledPlugin::getGrantedCapabilityCount, 0)
                        .set(InstalledPlugin::getRuntimePage, null).update(new InstalledPlugin());
            }
            if (restoring) {
                // 与新归属在同一事务中交接，启动、菜单或权限保存失败时仍能重试。
                installations.releaseUninstalledDataOwner(owner);
            } else if (owner != null && !owner.getId().equals(plugin.getId())) {
                installations.lambdaUpdate().eq(InstalledPlugin::getId, owner.getId())
                        .set(InstalledPlugin::getDataOwner, null).set(InstalledPlugin::getTablePrefix, null)
                        .set(InstalledPlugin::getDatabaseIdentity, null).update(new InstalledPlugin());
            }
            // 同一摘要再次启用也轮换授权标识，旧标签页不能跨停用边界提交。
            boolean updated = installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getActivePluginId, pluginId).set(InstalledPlugin::getEnabled, true)
                    .set(InstalledPlugin::getSavedGrants, null)
                    .set(InstalledPlugin::getRuntimeGrants, mapper.writeValueAsString(change.getGrants()))
                    .set(InstalledPlugin::getGrantedCapabilityCount, change.getGrants().size())
                    .set(InstalledPlugin::getRuntimePage, IdUtils.uuid32())
                    .set(InstalledPlugin::getRuntimeError, null)
                    .set(InstalledPlugin::getDataOwner, identity == null ? null : pluginId)
                    .set(InstalledPlugin::getAttachmentOwnerId, attachmentOwner)
                    .set(InstalledPlugin::getTablePrefix, prefix)
                    .set(InstalledPlugin::getDatabaseIdentity, identity).update(new InstalledPlugin());
            if (!updated) {
                throw new ServiceException("提交插件启用记录失败");
            }
            deployments.updateDeploymentForSwitch(deployment);
            menus.updatePluginMenus(plugin, mapper.readTree(plugin.getManifest()), true);
            // 组织锁持续到提交。使用读已提交隔离级别复核其他版本在启动期间的交接。
            dependencies.validateDependencies(plugin, true);
            publishAfterCommit(archive, current == null ? null : current.getSha256(), deployment);
        } catch (IOException exception) {
            deployment.setFailureReason("安装包读取或运行器启动失败");
            installations.updatePluginErrorAfterRollback(plugin, deployment.getFailureReason());
            throw new ServiceException("插件未通过运行器就绪检查，已取消切换", exception);
        } catch (RuntimeException exception) {
            String reason = exception instanceof IllegalArgumentException || exception instanceof ServiceException
                    || exception instanceof AccessDeniedException ? exception.getMessage() : "保存插件版本、权限或菜单失败";
            deployment.setFailureReason(reason);
            installations.updatePluginErrorAfterRollback(plugin, reason);
            throw exception;
        }
    }

    /**
     * 在卸载管理事务中通知运行中的确切版本。
     *
     * @param plugin 待卸载安装记录
     */
    public void uninstallPlugin(InstalledPlugin plugin) {
        runner.uninstallPlugin(plugin.getPluginId(), plugin.getSha256());
        stopAfterCommit(plugin);
    }

    /**
     * 只在停用或卸载事务提交后撤销资源和上下文。
     *
     * @param plugin 待撤销的版本
     */
    public void stopAfterCommit(InstalledPlugin plugin) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 组织锁释放后按摘要精确撤下旧页面和上下文。
             *
             * @param status 事务完成状态
             */
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    return;
                }
                site.revoke(plugin.getSha256());
                runner.stopPlugin(plugin.getPluginId(), plugin.getSha256());
                notifyChange(plugin.getSha256());
                log.info("Java 插件已撤下，插件={}，摘要={}", plugin.getPluginId(), plugin.getSha256());
            }
        });
    }

    /**
     * 在卸载提交后按原归属清理插件数据，失败时留下可重试的登记和原始归档。
     *
     * @param pluginId 已卸载的插件标识
     * @return 是否完成本次清理
     */
    public boolean deleteUninstalledData(String pluginId) {
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                InstalledPlugin owner = installations.lockUninstalledDataOwner(pluginId);
                if (owner == null || !"purging".equals(owner.getDataState())) {
                    return;
                }
                // 不允许清理已被新版本接管的表或正在使用的业务附件。
                if (!owner.ownsBusinessTables() || installations.lambdaQuery()
                        .eq(InstalledPlugin::getTablePrefix, owner.getTablePrefix()).or()
                        .eq(InstalledPlugin::getDataOwner, pluginId).exists()) {
                    throw new ServiceException("业务数据归属已变化，已停止清理");
                }
                try {
                    JavaPluginPackage archive = packages.getVerifiedArchive(owner.getId(), owner.getSha256());
                    tables.deleteBusinessTables(archive, owner);
                } catch (IOException exception) {
                    throw new ServiceException("读取待清理的插件归档失败", exception);
                }
                attachments.deleteBusinessAttachments(owner.getAttachmentOwnerId());
                packages.deletePackageParts(owner.getId());
                installations.releaseUninstalledDataOwner(owner);
            });
            return true;
        } catch (RuntimeException exception) {
            log.error("卸载后清理业务数据失败，将在重启后重试，插件={}", pluginId, exception);
            return false;
        }
    }

    /**
     * 重启后完成已确认的清理，再逐个恢复已启用版本，不重复迁移或重放业务请求。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void restorePlugins() {
        for (String pluginId : installations.getPendingDeletionPluginIds()) {
            try {
                lifecycleLock.restore(pluginId, () -> deleteUninstalledData(pluginId));
            } catch (RuntimeException exception) {
                // 一项清理暂时不可用时，仍要恢复其他无关插件。
                log.warn("恢复插件卸载清理失败，插件={}", pluginId, exception);
            }
        }
        for (InstalledPlugin item : dependencies.getRestoreOrder()) {
            try {
                lifecycleLock.restore(item.getPluginId(), () -> restorePlugin(item));
            } catch (RuntimeException exception) {
                log.warn("恢复插件失败，安装记录={}", item.getId(), exception);
            }
        }
        // 未完成的部署仅作核实，不能重放安装回调或自动重置迁移历史。
        for (PluginDeployment pending : deployments.getPendingDeployments()) {
            try {
                lifecycleLock.restore(pending.getPluginId(), () -> {
                    PluginDeployment latest = deployments.getById(pending.getId());
                    if (latest == null || latest.getStage() == Stage.FAILED || latest.getStage() == Stage.SUCCESS) {
                        return;
                    }
                    // 同摘要可在卸载后重装，必须同时确认原安装记录仍是当前活动版本。
                    boolean restored = latest.getStage() == Stage.SWITCHING
                            && runner.isRunning(latest.getPluginId(), latest.getSha256())
                            && installations.lambdaQuery().eq(InstalledPlugin::getId, latest.getInstallationId())
                                    .eq(InstalledPlugin::getActivePluginId, latest.getPluginId())
                                    .eq(InstalledPlugin::getSha256, latest.getSha256()).exists();
                    String reason = "部署在 " + latest.getStage() + " 阶段中断，请检查活动版本及迁移历史";
                    deployments.updateStage(latest, restored ? Stage.SUCCESS : Stage.FAILED, restored ? null : reason);
                    if (!restored) {
                        installations.lambdaUpdate().eq(InstalledPlugin::getId, latest.getInstallationId())
                                .set(InstalledPlugin::getRuntimeError, reason).update(new InstalledPlugin());
                        log.warn("插件部署未完成，插件={}，原因={}", latest.getPluginId(), reason);
                    }
                });
            } catch (RuntimeException exception) {
                log.warn("核实插件部署进度失败，部署记录={}", pending.getId(), exception);
            }
        }
    }

    /**
     * 启用与重启恢复共用同一授权边界，按需核对同库业务表。
     *
     * @param archive 已核验的安装包
     * @param selected 本次授权
     * @param owner 已有业务数据的版本
     * @param previous 交接前的版本
     * @param installing 是否首次启用
     * @param deployment 本次部署记录，重启恢复不创建新部署
     * @return 宿主分配的表前缀，无业务表时为空
     * @throws IOException 运行器启动失败
     */
    private String startPlugin(JavaPluginPackage archive, Set<String> selected, InstalledPlugin owner,
                                  InstalledPlugin previous, boolean installing, PluginDeployment deployment) throws IOException {
        boolean database = selected.contains("plugin.database");
        if (owner != null && !database) {
            throw new IllegalArgumentException("当前插件已有业务表，不能取消数据库能力或遗漏历史迁移");
        }
        if (deployment != null && database
                && (owner == null || !owner.getSha256().equals(archive.getDigest()))) {
            // 只在可能执行新迁移时预装配，拒绝在 DDL 之后才发现入口或控制器不兼容。
            JavaPluginRunner.inspect(archive, execution);
            deployments.updateStage(deployment, Stage.MIGRATING, null);
        }
        String prefix = database ? tables.prepare(archive, owner) : null;
        String previousVersion = previous != null && !previous.getSha256().equals(archive.getDigest())
                ? previous.getVersion() : null;
        if (deployment != null) {
            deployments.updateStage(deployment, Stage.STARTING, null);
        }
        runner.activate(archive, selected, prefix, previousVersion, installing, archive.getDigest());
        return prefix;
    }

    /**
     * 从原始分块重新验包，数据库展示字段不能独立改变运行权限或代码。
     *
     * @param plugin 安装记录
     * @param selected 当前启用或恢复的授权
     * @return 校验后的安装包
     * @throws IOException 临时文件处理失败
     */
    private JavaPluginPackage getArchive(InstalledPlugin plugin, Set<String> selected) throws IOException {
        JavaPluginPackage archive = packages.getVerifiedArchive(plugin.getId(), plugin.getSha256());
        JsonNode manifest = policy.getManifest(archive);
        if (!manifest.equals(mapper.readTree(plugin.getManifest()))
                || !plugin.getPluginId().equals(manifest.get("pluginId").asString())
                || !plugin.getVersion().equals(manifest.get("version").asString())) {
            throw new AccessDeniedException("插件安装记录与归档不一致");
        }
        // 重启恢复也必须按归档核对授权，不能将登记值直接当作受信的服务列表。
        JsonNode declared = manifest.get("capabilities");
        if (selected.stream().anyMatch(code -> !declared.has(code)) || declared.properties().stream()
                .anyMatch(item -> item.getValue().get("required").asBoolean() && !selected.contains(item.getKey()))) {
            throw new AccessDeniedException("当前授权与插件声明不符，请重新确认");
        }
        return archive;
    }

    /**
     * 将站点切换推迟到数据库成功提交，回滚时不公开任何候选资源。
     *
     * @param archive 当前版本归档
     * @param previousDigest 原版本摘要
     * @param deployment 本次部署记录，重启恢复时为空
     */
    private void publishAfterCommit(JavaPluginPackage archive, String previousDigest, PluginDeployment deployment) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 紧随运行器完成页面发布，其他事务通知不能改变已提交的交接结果。
             *
             * @return 事务回调顺序
             */
            @Override
            public int getOrder() {
                return Ordered.HIGHEST_PRECEDENCE + 2;
            }

            /**
             * 先撤下旧资源，再开放已授权的页面。
             */
            @Override
            public void afterCommit() {
                if (previousDigest != null) {
                    site.revoke(previousDigest);
                }
                site.publish(archive);
                if (deployment != null && runner.isRunning(deployment.getPluginId(), archive.getDigest())) {
                    deployment.setStage(Stage.SUCCESS);
                }
                if (previousDigest != null) {
                    notifyChange(previousDigest);
                }
                log.info("Java 插件已发布，插件={}，摘要={}", archive.getManifest().get("pluginId"), archive.getDigest());
            }
        });
    }

    /**
     * 提醒旧页面重新核对版本，实时通知不可用时仍由网关逐次拦截过期请求。
     *
     * @param digest 发生变动的版本摘要
     */
    private void notifyChange(String digest) {
        try {
            events.ifAvailable(publisher -> publisher.broadcast("plugin.changed", Map.of("digest", digest)));
        } catch (RuntimeException exception) {
            log.warn("插件页面变动通知发送失败，摘要={}", digest, exception);
        }
    }

    /**
     * 仅恢复已提交的活动版本，锁内重新检查启用状态。
     *
     * @param item 启动扫描到的安装记录
     */
    private void restorePlugin(InstalledPlugin item) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getId, item.getId())
                    .eq(InstalledPlugin::getEnabled, true).last("FOR UPDATE").one();
            if (plugin == null || runner.isRunning(plugin.getPluginId(), plugin.getSha256())) {
                // 等待启动锁期间，管理员可能已完成启用，不能重复执行 onEnable。
                return;
            }
            try {
                Set<String> grants = mapper.readTree(plugin.getRuntimeGrants()).valueStream()
                        .map(JsonNode::asString).collect(Collectors.toSet());
                JavaPluginPackage archive = getArchive(plugin, grants);
                boolean hasDatabase = grants.contains("plugin.database");
                if (hasDatabase != (plugin.getDatabaseIdentity() != null)
                        || hasDatabase && !plugin.getPluginId().equals(plugin.getDataOwner())) {
                    throw new ServiceException("插件业务表授权或归属已变更");
                }
                dependencies.validateRunning(plugin);
                startPlugin(archive, grants, hasDatabase ? plugin : null, null, false, null);
                installations.lambdaUpdate().eq(InstalledPlugin::getId, item.getId())
                        .set(InstalledPlugin::getRuntimePage, IdUtils.uuid32())
                        .set(InstalledPlugin::getRuntimeError, null).update(new InstalledPlugin());
                publishAfterCommit(archive, null, null);
            } catch (IOException | RuntimeException exception) {
                installations.updatePluginErrorAfterRollback(plugin, "恢复运行失败，请检查安装包、授权和运行环境后重新启用");
                throw new ServiceException("恢复 Java 插件失败", exception);
            }
        });
    }
}
