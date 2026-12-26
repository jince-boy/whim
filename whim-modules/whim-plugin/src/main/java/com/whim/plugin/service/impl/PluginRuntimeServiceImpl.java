package com.whim.plugin.service.impl;

import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.file.handler.DownloadHandler;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.dto.PluginRouteDTO;
import com.whim.plugin.model.dto.PluginUninstallDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.runtime.execution.PluginExecution;
import com.whim.plugin.runtime.execution.PluginOperationDispatcher;
import com.whim.plugin.runtime.lifecycle.PluginDependencyResolver;
import com.whim.plugin.runtime.lifecycle.PluginReleaseCoordinator;
import com.whim.plugin.runtime.web.PluginSite;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.service.IPluginAttachmentService;
import com.whim.plugin.service.IPluginDeploymentService;
import com.whim.plugin.service.IPluginPackagePartService;
import com.whim.plugin.service.IPluginRiskConsentService;
import com.whim.plugin.service.IPluginRuntimeService;
import com.whim.plugin.support.PluginLifecycleLock;
import com.whim.plugin.support.PluginMenuSynchronizer;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理插件生命周期、能力授权及受限操作的执行。
 */
@Service
@RequiredArgsConstructor
public class PluginRuntimeServiceImpl implements IPluginRuntimeService {
    private final IInstalledPluginService installations;
    private final PlatformTransactionManager transactions;
    private final IPluginPackagePartService packages;
    private final PluginMenuSynchronizer menus;
    private final PluginLifecycleLock lifecycleLock;
    private final PluginExecution execution;
    private final IPluginDeploymentService deployments;
    private final PluginDependencyResolver dependencies;
    private final PluginReleaseCoordinator releases;
    private final IPluginRiskConsentService riskConsents;
    private final JsonMapper mapper;
    private final PluginOperationDispatcher dispatcher;
    private final PluginSite site;
    private final IPluginAttachmentService attachments;

    /**
     * 返回当前用户有权打开的页面以及允许操作与授权的能力。
     *
     * @param pluginId 插件标识
     * @return 页面资源及当前账号允许调用的业务接口
     */
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getPluginPage(String pluginId) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId)
                .eq(InstalledPlugin::getEnabled, true).one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        return dispatcher.getWorkspace(plugin, pluginId);
    }

    /**
     * 仅从宿主已发布的版本中读取工作区资源。
     *
     * @param digest 安装包摘要
     * @param path 以斜杠开头的资源路径
     * @return 资源内容，未发布或路径无效时为空
     */
    @Override
    public byte[] getPluginAsset(String digest, String path) {
        return site.getAsset(digest, path);
    }

    /**
     * 执行经管理员和宿主共同批准的公开查询。
     *
     * @param query 插件标识、操作码和查询条件
     * @return 本次可公开的字段
     */
    @Override
    public JsonNode getPublicResult(Map<String, String> query) {
        PluginOperationDTO command = getPublicCommand(query);
        return execution.invoke(command.getPluginId(), command.getOperation(), transactions,
                () -> dispatcher.invokePublicOperation(getActivePlugin(command.getPluginId()), command, "publicQuery"));
    }

    /**
     * 在同一事务中保存权限或切换插件状态，运行授权和风险确认一同提交。
     *
     * @param change 安装记录、目标状态和所选能力
     */
    @Override
    public void configurePlugin(PluginActivationDTO change) {
        lifecycleLock.execute(getPluginId(change.getId()), () -> {
            TransactionTemplate transaction = new TransactionTemplate(transactions);
            transaction.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
            transaction.executeWithoutResult(status -> applyConfiguration(change));
            return null;
        });
    }

    /**
     * 卸载一个版本并按管理员选择保留数据或清理该版本管理的业务表和附件。
     *
     * @param parameter 卸载目标与数据保留选择
     * @return 是否已完成卸载及所选清理操作
     */
    @Override
    public boolean uninstallPlugin(PluginUninstallDTO parameter) {
        String id = getPluginId(parameter.getId());
        return lifecycleLock.execute(id, () -> {
            // 先提交菜单与版本撤销，再在同一插件锁内清理数据，删表和附件删除不占用组织锁。
            TransactionTemplate transaction = new TransactionTemplate(transactions);
            transaction.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
            String purgePluginId = transaction.execute(status -> removeInstallation(parameter));
            if (!installations.lambdaQuery().eq(InstalledPlugin::getPluginId, id).exists()) {
                execution.deleteMetrics(id);
            }
            return purgePluginId == null || releases.deleteUninstalledData(purgePluginId);
        });
    }

    /**
     * 只在已启用版本中解析方法和路径，复用工作区的授权、版本与附件限制。
     *
     * @param route 当前版本及业务路由请求
     * @return 插件业务结果
     */
    @Override
    public JsonNode invokePluginRoute(PluginRouteDTO route) {
        return execution.invoke(route.getPluginId(), route.getPath(), transactions, () -> {
            InstalledPlugin plugin = getActivePlugin(route.getPluginId());
            // 安装时已拒绝重复的方法与路径。版本失效时不能自动改投新版同名接口。
            JsonNode manifest = mapper.readTree(plugin.getManifest());
            for (Map.Entry<String, JsonNode> item : manifest.path("operations").properties()) {
                JsonNode spec = item.getValue();
                if (spec.path("method").asString("").equals(route.getMethod())
                        && spec.path("path").asString("").equals(route.getPath())) {
                    PluginOperationDTO command = new PluginOperationDTO();
                    command.setPluginId(route.getPluginId());
                    command.setOperation(item.getKey());
                    command.setInput(route.getInput());
                    command.setRevision(route.getRevision());
                    command.setActivation(route.getActivation());
                    command.setPage(route.getPage());
                    return dispatcher.invokePluginOperation(plugin, manifest, command, null);
                }
            }
            throw new IllegalArgumentException("插件接口或请求方法未登记");
        });
    }

    /**
     * 向当前版本的授权操作提交业务附件。
     *
     * @param command 插件标识、操作码和业务参数
     * @param file 本次上传的附件
     * @return 业务处理结果
     */
    @Override
    public JsonNode uploadPluginFile(PluginOperationDTO command, MultipartFile file) {
        return execution.invoke(command.getPluginId(), command.getOperation(), transactions, () -> {
            InstalledPlugin plugin = getActivePlugin(command.getPluginId());
            return dispatcher.invokePluginOperation(plugin, mapper.readTree(plugin.getManifest()), command, file);
        });
    }

    /**
     * 验证公开下载授权和附件归属，释放安装行锁后输出文件。
     *
     * @param query 插件标识、操作码和查询条件
     * @param response 附件下载响应
     * @return 已输出附件时返回 true，无可用附件时返回 false
     */
    @Override
    public boolean downloadPublicAttachment(Map<String, String> query, HttpServletResponse response) {
        PluginOperationDTO command = getPublicCommand(query);
        PluginAttachment attachment = execution.invoke(command.getPluginId(), command.getOperation(), transactions, () -> {
            InstalledPlugin plugin = getActivePlugin(command.getPluginId());
            JsonNode result = dispatcher.invokePublicOperation(plugin, command, "publicDownload");
            // 插件只选择己方业务附件，文件名、实际存储对象和响应头均由宿主提供。
            return result.isNull() ? null : attachments.getAttachment(plugin.getAttachmentOwnerId(),
                    result.path("fileKey").asString(""));
        });
        if (attachment == null) {
            return false;
        }
        // 文件传输在插件调用事务外执行，避免慢速下载阻塞版本切换和卸载。
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(attachment.getFileName(), StandardCharsets.UTF_8).build().toString());
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setContentLengthLong(attachment.getFileSize());
        try (DownloadHandler download = attachments.openAttachment(attachment)) {
            download.writeToOutputStream(response.getOutputStream());
        } catch (IOException exception) {
            throw new ServiceException("输出插件附件失败", exception);
        }
        return true;
    }

    /**
     * 只读取不可修改的插件标识用于加锁，取得锁后必须再锁行核对实际状态。
     *
     * @param id 安装记录主键
     * @return 插件标识
     */
    private String getPluginId(Long id) {
        InstalledPlugin plugin = installations.lambdaQuery().select(InstalledPlugin::getPluginId)
                .eq(InstalledPlugin::getId, id).one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件安装记录不存在");
        }
        return plugin.getPluginId();
    }

    /**
     * 持有插件锁和安装行写锁期间执行状态、授权及版本交接。
     *
     * @param change 管理员提交的配置
     */
    private void applyConfiguration(PluginActivationDTO change) {
        if (change.isStatusOnly() && change.isGrantsOnly()) {
            throw new IllegalArgumentException("切换状态与保存权限不能同时操作");
        }
        String accepted = change.getAcceptedRiskSha256();
        boolean disabling = !change.isGrantsOnly() && !change.getEnabled();
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getId, change.getId())
                .last("FOR UPDATE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("安装记录不存在");
        }
        // 列表开关不能重启正在运行的版本，也不能把并发修改前的权限重新写回。
        if (change.isStatusOnly()) {
            if (change.getEnabled().equals(plugin.getEnabled())) {
                return;
            }
            if (change.getEnabled()) {
                Set<String> saved = plugin.getSavedGrants() == null ? Set.of()
                        : mapper.readTree(plugin.getSavedGrants()).valueStream()
                                .map(JsonNode::asString).collect(Collectors.toUnmodifiableSet());
                if (!saved.equals(change.getGrants())) {
                    throw new IllegalArgumentException("插件权限已变化，请刷新后再启用");
                }
            }
        }
        // 管理窗口不负责启停。检查时持有安装行写锁，防止过期表单恢复已停用的版本。
        if (change.isGrantsOnly() && !change.getEnabled().equals(plugin.getEnabled())) {
            throw new IllegalArgumentException("插件状态已变化，请刷新详情后重新保存权限");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        if (disabling) {
            if (!plugin.getEnabled()) {
                return;
            }
            deployments.addOperation(plugin, "停用");
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getEnabled, false).set(InstalledPlugin::getActivePluginId, null)
                    .set(InstalledPlugin::getRuntimePage, null)
                    .set(InstalledPlugin::getSavedGrants, plugin.getRuntimeGrants())
                    .set(InstalledPlugin::getRuntimeGrants, "[]").set(InstalledPlugin::getGrantedCapabilityCount, 0)
                    .update(new InstalledPlugin());
            releases.stopAfterCommit(plugin);
            menus.updatePluginMenus(plugin, manifest, false);
            dependencies.validateDependencies(plugin, false);
            return;
        }
        if (!plugin.isSupportedPackage()) {
            throw new IllegalArgumentException("请用当前工程重新构建并安装插件");
        }
        // 已有确认仅对同一操作者、同一次安装和同一份归档有效，不替代逐项能力校验。
        if (!plugin.isOfficial()) {
            riskConsents.confirmPluginRisk(plugin, accepted);
        }
        Set<String> grants = change.getGrants();
        JsonNode requested = manifest.get("capabilities");
        if (grants.stream().anyMatch(code -> !requested.has(code))
                || requested.properties().stream().anyMatch(item -> item.getValue().path("required").asBoolean(false)
                    && !grants.contains(item.getKey()))) {
            throw new IllegalArgumentException("只能批准已申请的能力，并且需要勾选所有必需能力");
        }
        if (!plugin.getPluginId().equals(manifest.get("pluginId").asString())
                || !plugin.getVersion().equals(manifest.get("version").asString())) {
            throw new AccessDeniedException("插件标识或版本与安装包不一致");
        }
        // 停用期间只保存下次启用的选择，不启动代码、迁移业务表或注册菜单。
        if (change.isGrantsOnly() && !plugin.getEnabled()) {
            if (!installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getSavedGrants, mapper.writeValueAsString(grants))
                    .update(new InstalledPlugin())) {
                throw new ServiceException("保存插件权限设置失败");
            }
            deployments.addOperation(plugin, "保存授权");
            return;
        }
        releases.activate(plugin, change);
    }

    /**
     * 锁定版本、撤销菜单和授权，并在同一事务内登记卸载后的数据归属。
     *
     * @param parameter 卸载目标与数据保留选择
     * @return 需在提交后清理的插件标识，保留数据时为空
     */
    private String removeInstallation(PluginUninstallDTO parameter) {
        Long id = parameter.getId();
        // 与运行调用争用同一安装行，确保已开始的操作先完成，卸载提交后不能再发起调用。
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getId, id).last("FOR UPDATE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件安装记录不存在");
        }
        boolean purge = Boolean.FALSE.equals(parameter.getKeepData());
        // 已切换出去的旧版本和未启用的候选版本不能删除当前版本接管的表或附件。
        if (purge && !plugin.ownsBusinessTables()) {
            throw new IllegalArgumentException("该版本不持有宿主管理的业务表，请刷新页面后重试");
        }
        deployments.addOperation(plugin, purge ? "卸载并申请清理数据" : "卸载并保留数据");
        // 卸载回调在获取组织锁之前执行，清理最后一个版本时才与角色授权互斥。
        releases.uninstallPlugin(plugin);
        boolean hasOtherVersion = installations.lambdaQuery().eq(InstalledPlugin::getPluginId, plugin.getPluginId())
                .ne(InstalledPlugin::getId, id).exists();
        if (!hasOtherVersion) {
            menus.deletePluginMenus(plugin.getPluginId());
        } else if (plugin.getEnabled()) {
            menus.updatePluginMenus(plugin, mapper.readTree(plugin.getManifest()), false);
        }
        if (plugin.getEnabled()) {
            dependencies.validateDependencies(plugin, false);
        }
        // 清理时需要从已验摘要的原包核对确切表名，完成后再清除分块，保证中断后可重试。
        if (!purge) {
            packages.deletePackageParts(id);
        }
        // 逻辑删除保留安装审计，须显式释放活动版本唯一键并清除运行内容和授权。
        installations.lambdaUpdate().eq(InstalledPlugin::getId, id)
                .set(plugin.ownsBusinessTables(), InstalledPlugin::getDataState, purge ? "purging" : "retained")
                .set(InstalledPlugin::getActivePluginId, null).set(InstalledPlugin::getEnabled, false)
                .set(InstalledPlugin::getRuntimePage, null)
                .set(InstalledPlugin::getLogoPng, null)
                .set(InstalledPlugin::getSavedGrants, null)
                .set(InstalledPlugin::getRuntimeGrants, null).set(InstalledPlugin::getGrantedCapabilityCount, 0)
                .update(new InstalledPlugin());
        if (!installations.removeById(id)) {
            throw new ServiceException("删除插件安装记录失败");
        }
        return purge ? plugin.getPluginId() : null;
    }

    /**
     * 分离路由字段和公开业务输入，身份信息只由宿主确定。
     *
     * @param query 查询参数
     * @return 公开命令
     */
    private PluginOperationDTO getPublicCommand(Map<String, String> query) {
        if (query.size() > 34 || !query.getOrDefault("pluginId", "").matches("[a-z][A-Za-z0-9]{0,63}")
                || !query.getOrDefault("operation", "").matches("[a-z][A-Za-z0-9]{0,63}")) {
            throw new IllegalArgumentException("插件或操作标识无效");
        }
        PluginOperationDTO command = new PluginOperationDTO();
        command.setPluginId(query.get("pluginId"));
        command.setOperation(query.get("operation"));
        ObjectNode input = mapper.createObjectNode();
        query.forEach((name, value) -> {
            if (!name.equals("pluginId") && !name.equals("operation")) {
                input.put(name, value);
            }
        });
        command.setInput(input);
        return command;
    }

    /**
     * 与启停、撤权和卸载共用同一行锁。授权变更提交后，新调用只能使用最新授权。
     *
     * @param pluginId 插件标识
     * @return 已锁定的运行版本
     */
    private InstalledPlugin getActivePlugin(String pluginId) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId)
                .eq(InstalledPlugin::getEnabled, true).last("LOCK IN SHARE MODE").one();
        if (plugin == null || !pluginId.equals(plugin.getPluginId())) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        // 共享锁可能等待正在交接的版本。核对标识后先计入本次调用，再拒绝耗尽期限的请求。
        execution.enterPlugin(plugin.getPluginId());
        PluginExecution.checkRequestDeadline();
        return plugin;
    }
}
