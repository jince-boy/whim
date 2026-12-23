package com.whim.plugin.service.impl;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.core.utils.IdUtils;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.database.PluginMigrationService;
import com.whim.plugin.database.PluginTableDatabase;
import com.whim.plugin.mapper.InstalledPluginMapper;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.runtime.JavaPluginPackage;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.PluginReleasePolicy;
import com.whim.plugin.runtime.PluginSite;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginAttachmentStore;
import com.whim.sse.SseEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 按安装行交接 Java 插件上下文、独立数据、页面与授权。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginReleaseService {
    private final IInstalledPluginService installations;
    private final InstalledPluginMapper installationMapper;
    private final PluginPackagePartService packages;
    private final PluginMenuService menus;
    private final PluginAttachmentStore attachments;
    private final PluginReleasePolicy policy;
    private final PluginMigrationService migrations;
    private final PluginTableDatabase tables;
    private final JavaPluginRunner runner;
    private final PluginSite site;
    private final JsonMapper mapper;
    private final AuthenticationContext authentication;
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
            owner = installationMapper.getUninstalledDataOwner(pluginId, true);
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
        if (!Objects.equals(expectedDigest, change.getPreviousDigest())
                || switching && !"java".equals(current.getPackageKind())) {
            throw new AccessDeniedException("活动版本或数据归属已变化，请刷新详情并确认待替换的版本");
        }
        try {
            if (owner != null && !plugin.getInstallSource().equals(owner.getInstallSource())) {
                throw new AccessDeniedException("不能跨安装渠道继承插件数据");
            }
            JavaPluginPackage archive = getArchive(plugin, change.getGrants());
            // 业务请求共享读锁，升级取得写锁后才允许切换版本和变更结构。
            JavaGrant grant = startPlugin(archive, change.getGrants(), owner,
                    switching ? current : owner, plugin.getAttachmentOwnerId() == null);
            String identity = grant.getDatabase() == null ? null : migrations.getIdentity(grant.getDatabase());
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
                if (installationMapper.clearUninstalledDataState(owner.getId(), "retained") != 1) {
                    throw new ServiceException("接回插件数据失败，请重新确认");
                }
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
                    .set(InstalledPlugin::getTablePrefix, identity == null ? null : grant.getDatabase().getTablePrefix())
                    .set(InstalledPlugin::getDatabaseIdentity, identity).update(new InstalledPlugin());
            if (!updated) {
                throw new ServiceException("提交插件启用记录失败");
            }
            menus.updatePluginMenus(plugin, mapper.readTree(plugin.getManifest()), true);
            publishAfterCommit(archive, current == null ? null : current.getSha256());
        } catch (IOException exception) {
            rememberFailure(plugin, "安装包读取或运行器启动失败");
            throw new ServiceException("插件未通过运行器就绪检查，已取消切换", exception);
        } catch (RuntimeException exception) {
            String reason = exception instanceof IllegalArgumentException || exception instanceof ServiceException
                    || exception instanceof AccessDeniedException ? exception.getMessage() : "保存插件版本、权限或菜单失败";
            rememberFailure(plugin, reason);
            throw exception;
        }
    }

    /**
     * 启用和重启恢复共用同一授权边界，旧独立库显式配置继续生效。
     *
     * @param archive 已核验的安装包
     * @param selected 本次授权
     * @param owner 已有业务数据的版本
     * @param previous 交接前的版本
     * @param installing 是否首次启用
     * @return 实际运行授权
     * @throws IOException 运行器启动失败
     */
    private JavaGrant startPlugin(JavaPluginPackage archive, Set<String> selected, InstalledPlugin owner,
                                  InstalledPlugin previous, boolean installing) throws IOException {
        JavaGrant grant = policy.getGrant(archive.getDigest(), selected);
        if (selected.contains("plugin.database") && grant.getDatabase() == null) {
            grant.setDatabase(tables.prepare(archive, owner));
        } else {
            if (owner != null && owner.getTablePrefix() != null) {
                throw new ServiceException("已存在插件业务表，不能取消授权或切换到其他数据库");
            }
            migrations.prepare(archive, grant, owner);
            grant.setMigrationUsername(null);
            grant.setMigrationPassword(null);
        }
        String previousVersion = previous != null && !previous.getSha256().equals(archive.getDigest())
                ? previous.getVersion() : null;
        runner.activate(archive, grant, previousVersion, installing);
        return grant;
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
        Path path = packages.getVerifiedArchive(plugin.getId(), plugin.getSha256());
        try {
            JavaPluginPackage archive = JavaPluginPackage.read(path, plugin.getSha256());
            JsonNode manifest = policy.getManifest(archive);
            if (!manifest.equals(policy.getInstalledManifest(plugin))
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
        } finally {
            Files.deleteIfExists(path);
        }
    }

    /**
     * 将站点切换推迟到数据库成功提交，回滚时不公开任何候选资源。
     *
     * @param archive 当前版本归档
     * @param previousDigest 原版本摘要
     */
    private void publishAfterCommit(JavaPluginPackage archive, String previousDigest) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 先撤下旧资源，再开放已授权的页面。
             */
            @Override
            public void afterCommit() {
                if (previousDigest != null) {
                    site.revoke(previousDigest);
                }
                site.publish(archive);
                if (previousDigest != null) {
                    notifyChange(previousDigest);
                }
                log.info("Java 插件已发布，插件={}，摘要={}", archive.getManifest().get("pluginId"), archive.getDigest());
            }
        });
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
             * 按摘要精确撤下旧页面和上下文。
             */
            @Override
            public void afterCommit() {
                site.revoke(plugin.getSha256());
                runner.stopPlugin(plugin.getPluginId(), plugin.getSha256());
                notifyChange(plugin.getSha256());
                log.info("Java 插件已撤下，插件={}，摘要={}", plugin.getPluginId(), plugin.getSha256());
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
     * 原事务释放行锁后单独保存管理错误，禁止将归档内容和堆栈返回前端。
     *
     * @param plugin 发生故障的安装版本
     * @param reason 受控提示
     */
    private void rememberFailure(InstalledPlugin plugin, String reason) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 失败记录独立提交，避免随业务事务回滚丢失。
             *
             * @param status 原事务结果
             */
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    String message = reason == null ? "插件运行异常" : reason.substring(0, Math.min(300, reason.length()));
                    TransactionTemplate template = new TransactionTemplate(transactions);
                    template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    template.executeWithoutResult(state -> installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                            .set(InstalledPlugin::getRuntimeError, message).update(new InstalledPlugin()));
                    log.warn("Java 插件操作失败，插件={}，摘要={}，原因={}", plugin.getPluginId(), plugin.getSha256(), message);
                }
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
                InstalledPlugin owner = installationMapper.getUninstalledDataOwner(pluginId, true);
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
                    Path path = packages.getVerifiedArchive(owner.getId(), owner.getSha256());
                    try {
                        JavaPluginPackage archive = JavaPluginPackage.read(path, owner.getSha256());
                        tables.deleteBusinessTables(archive, owner);
                    } finally {
                        Files.deleteIfExists(path);
                    }
                } catch (IOException exception) {
                    throw new ServiceException("读取待清理的插件归档失败", exception);
                }
                attachments.deleteBusinessAttachments(owner.getAttachmentOwnerId());
                packages.deletePackageParts(owner.getId());
                if (installationMapper.clearUninstalledDataState(owner.getId(), "purging") != 1) {
                    throw new ServiceException("清理插件数据归属失败");
                }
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
        for (String pluginId : installationMapper.getPendingDeletionPluginIds()) {
            deleteUninstalledData(pluginId);
        }
        for (InstalledPlugin item : installations.lambdaQuery().select(InstalledPlugin::getId)
                .eq(InstalledPlugin::getPackageKind, "java").eq(InstalledPlugin::getEnabled, true).list()) {
            try {
                new TransactionTemplate(transactions).executeWithoutResult(status -> {
                    InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getId, item.getId())
                            .eq(InstalledPlugin::getEnabled, true).last("FOR UPDATE").one();
                    if (plugin == null) {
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
                        startPlugin(archive, grants, hasDatabase ? plugin : null, null, false);
                        installations.lambdaUpdate().eq(InstalledPlugin::getId, item.getId())
                                .set(InstalledPlugin::getRuntimePage, IdUtils.uuid32())
                                .set(InstalledPlugin::getRuntimeError, null).update(new InstalledPlugin());
                        publishAfterCommit(archive, null);
                    } catch (IOException | RuntimeException exception) {
                        rememberFailure(plugin, "恢复运行失败，请检查安装包、授权和运行环境后重新启用");
                        throw new ServiceException("恢复 Java 插件失败", exception);
                    }
                });
            } catch (RuntimeException exception) {
                log.warn("恢复插件失败，安装记录={}", item.getId(), exception);
            }
        }
    }

    /**
     * 根据当前用户的页面和操作权限裁剪注册信息。
     *
     * @param plugin 已启用的安装记录
     * @param pluginId 路由插件标识
     * @return 供宿主页面容器使用的登记与授权
     */
    public Map<String, Object> getWorkspace(InstalledPlugin plugin, String pluginId) {
        if (!plugin.getPluginId().equals(pluginId) || runner.getProcessId(pluginId, plugin.getSha256()) == null) {
            throw new ServiceException("插件未运行，请联系管理员重新启用");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        ObjectNode pages = mapper.createObjectNode();
        ObjectNode operations = mapper.createObjectNode();
        boolean admin = authentication.isSuperAdministrator();
        Set<String> permissions = authentication.getCurrentUserInfo().getPermissionCodeSet();
        String prefix = "plugin:" + pluginId + ":";
        Set<String> allowed = new HashSet<>();
        for (Map.Entry<String, JsonNode> entry : manifest.get("pages").properties()) {
            JsonNode page = entry.getValue();
            if (!admin && !permissions.contains(prefix + page.get("permission").asString())) {
                continue;
            }
            ObjectNode visible = pages.putObject(entry.getKey());
            visible.set("title", page.get("title"));
            visible.set("entry", page.get("entry"));
            visible.set("operations", mapper.valueToTree(page.get("operations").valueStream().map(JsonNode::asString)
                    .filter(code -> admin || permissions.contains(prefix + code)).toList()));
            visible.get("operations").valueStream().map(JsonNode::asString).forEach(allowed::add);
        }
        boolean headless = manifest.get("pages").isEmpty();
        for (Map.Entry<String, JsonNode> operation : manifest.get("operations").properties()) {
            String name = operation.getKey();
            if (headless && (admin || permissions.contains(prefix + name))) {
                allowed.add(name);
            }
            if (allowed.contains(name)) {
                operations.set(name, operation.getValue());
            }
        }
        if (allowed.isEmpty()) {
            throw new AccessDeniedException("没有插件工作区权限");
        }
        Map<String, Object> workspace = new LinkedHashMap<>();
        workspace.put("name", plugin.getName());
        workspace.put("version", plugin.getVersion());
        // 使用独立的页面格式标识，防止不兼容的旧管理端误加载。
        workspace.put("pageFormat", "whim.vue");
        workspace.put("revision", plugin.getSha256());
        workspace.put("activation", plugin.getRuntimePage());
        workspace.put("resourceBase", headless ? "" : site.getResourceBase(plugin.getSha256()));
        workspace.put("registration", Map.of("pages", pages, "operations", operations));
        return workspace;
    }

    /**
     * 验证页面归属和当前授权批次，按精确操作收窄登录快照。
     *
     * @param plugin 已加锁的当前版本
     * @param command 用户操作与业务输入
     * @param file 经宿主接收的单个业务附件
     * @return 独立控制器的业务响应
     */
    public JsonNode invoke(InstalledPlugin plugin, PluginOperationDTO command, MultipartFile file) {
        if (!plugin.getPluginId().equals(command.getPluginId()) || !plugin.getSha256().equals(command.getRevision())
                || command.getActivation() == null || !command.getActivation().equals(plugin.getRuntimePage())) {
            throw new AccessDeniedException("插件版本或授权已变更，请重新打开页面");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        JsonNode pages = manifest.get("pages");
        if (!pages.isEmpty()) {
            JsonNode page = command.getPage() == null ? null : pages.get(command.getPage());
            if (page == null || page.get("operations").valueStream().noneMatch(code -> code.asString().equals(command.getOperation()))
                    || !authentication.isSuperAdministrator() && !authentication.getCurrentUserInfo().getPermissionCodeSet()
                    .contains("plugin:" + plugin.getPluginId() + ":" + page.get("permission").asString())) {
                throw new AccessDeniedException("当前页面未授权该插件操作");
            }
        }
        JsonNode operation = manifest.path("operations").path(command.getOperation());
        String transport = operation.path("transport").asString("");
        if (!operation.isObject() || transport.startsWith("public") || !authentication.isSuperAdministrator()
                && !authentication.getCurrentUserInfo().getPermissionCodeSet()
                .contains("plugin:" + plugin.getPluginId() + ":" + command.getOperation())) {
            throw new AccessDeniedException("当前账号没有该插件操作权限");
        }
        JsonNode input = command.getInput() == null ? mapper.createObjectNode() : command.getInput();
        if (file == null && "upload".equals(transport)) {
            throw new IllegalArgumentException("该插件操作必须上传文件");
        }
        boolean uploading = "upload".equals(transport) || "optionalUpload".equals(transport);
        if (uploading && input.has("attachment")) {
            throw new IllegalArgumentException("附件信息只能由宿主填写");
        }
        if (file != null) {
            if (!uploading || !(input instanceof ObjectNode object) || plugin.getAttachmentOwnerId() == null
                    || mapper.readTree(plugin.getRuntimeGrants()).valueStream().noneMatch(code -> "files.upload".equals(code.asString()))) {
                throw new AccessDeniedException("未授权该操作上传业务附件");
            }
            // 文件留在宿主，插件只收到当前安装范围内不可指定的随机标识和真实元数据。
            Map<String, String> saved = attachments.addAttachment(plugin.getAttachmentOwnerId(), file, true);
            object.putObject("attachment").put("fileKey", saved.get("_fileKey"))
                    .put("fileName", saved.get("_fileName")).put("fileSize", file.getSize());
        }
        return execute(plugin, command.getOperation(), input, false);
    }

    /**
     * 根据当前版本的实际授权和操作用途验证匿名入口。
     *
     * @param plugin 当前安装记录
     * @param command 公开查询
     * @param transport 宿主入口允许的传输方式
     * @return 公开查询结果或下载定位信息
     */
    public JsonNode invokePublic(InstalledPlugin plugin, PluginOperationDTO command, String transport) {
        Set<String> grants = mapper.readTree(plugin.getRuntimeGrants()).valueStream()
                .map(JsonNode::asString).collect(Collectors.toSet());
        JsonNode operation = mapper.readTree(plugin.getManifest()).path("operations").path(command.getOperation());
        if (!plugin.getPluginId().equals(command.getPluginId()) || !grants.contains("plugin.public")
                || !transport.equals(operation.path("transport").asString(""))
                || "publicDownload".equals(transport) && (!grants.contains("files.download") || plugin.getAttachmentOwnerId() == null)) {
            throw new AccessDeniedException("该插件操作未开放公开访问");
        }
        return execute(plugin, command.getOperation(), command.getInput(), true);
    }

    /**
     * 对两种调用统一限制输入输出及运行故障处理。
     *
     * @param plugin 当前安装记录
     * @param operation 操作码
     * @param input 业务参数
     * @param anonymous 是否不传递登录身份
     * @return 插件业务结果
     */
    private JsonNode execute(InstalledPlugin plugin, String operation, JsonNode input, boolean anonymous) {
        if (!input.isObject() || mapper.writeValueAsBytes(input).length > 65536) {
            throw new IllegalArgumentException("插件输入必须是 64 KiB 以内的对象");
        }
        try {
            JsonNode result = anonymous ? runner.invokePublic(plugin.getPluginId(), plugin.getSha256(), operation, input)
                    : runner.invokePlugin(plugin.getPluginId(), plugin.getSha256(), operation, input);
            if (mapper.writeValueAsBytes(result).length > 1024 * 1024) {
                throw new IllegalArgumentException("插件响应过大");
            }
            return result;
        } catch (RuntimeException exception) {
            if (runner.getProcessId(plugin.getPluginId(), plugin.getSha256()) == null) {
                site.revoke(plugin.getSha256());
                rememberFailure(plugin, "插件上下文不可用，业务请求未自动重试");
            }
            throw exception;
        }
    }
}
