package com.whim.plugin.service.impl;

import com.baomidou.lock.annotation.Lock4j;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.file.handler.DownloadHandler;
import com.whim.plugin.database.PluginDatabaseGateway;
import com.whim.plugin.database.PluginDatabasePolicy;
import com.whim.plugin.database.PluginStorageOperation;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.dto.PluginRouteDTO;
import com.whim.plugin.model.dto.PluginUninstallDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginAttachmentStore;
import com.whim.plugin.support.PluginFields;
import com.whim.plugin.support.PluginHttpGateway;
import com.whim.plugin.support.PluginPackageReader;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理插件生命周期、能力授权及受限操作的执行。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PluginRuntimeService {
    private final IInstalledPluginService installations;
    private final PlatformTransactionManager transactions;
    private final PluginPackagePartService packages;
    private final PluginMenuService menus;
    private final PluginReleaseService releases;
    private final PluginDatabasePolicy policy;
    private final PluginDatabaseGateway gateway;
    private final PluginRiskConsentService riskConsents;
    private final AuthenticationContext authentication;
    private final JsonMapper mapper;
    private final PluginAttachmentStore attachments;
    private final PluginHttpGateway network;
    private final PluginEmployeeService employees;
    private final PluginOrganizationService organization;

    /**
     * 在同一事务中保存权限或切换插件状态，运行授权和风险确认一同提交。
     *
     * @param change 安装记录、目标状态和所选能力
     */
    @Lock4j(name = "system:organization")
    @Transactional(rollbackFor = Exception.class)
    public void configurePlugin(PluginActivationDTO change) {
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
        boolean javaPackage = "java".equals(plugin.getPackageKind());
        if (disabling) {
            if (!plugin.getEnabled()) {
                return;
            }
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getEnabled, false).set(InstalledPlugin::getActivePluginId, null)
                    .set(InstalledPlugin::getRuntimePage, null)
                    .set(InstalledPlugin::getSavedGrants, plugin.getRuntimeGrants())
                    .set(InstalledPlugin::getRuntimeGrants, "[]").set(InstalledPlugin::getGrantedCapabilityCount, 0)
                    .update(new InstalledPlugin());
            if (javaPackage) {
                releases.stopAfterCommit(plugin);
                menus.updatePluginMenus(plugin, manifest, false);
                return;
            }
            if (manifest.has("frontendEntry") || manifest.path("manifestVersion").asInt(0) == 2) {
                menus.updatePluginMenus(plugin, manifest, false);
            }
            return;
        }
        // 已有确认仅对同一操作者、同一次安装和同一份归档有效，不替代逐项能力校验。
        if (!plugin.isOfficial()) {
            riskConsents.confirmPluginRisk(plugin, accepted);
        }
        if (!javaPackage) {
            policy.validateManifest(manifest);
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
        if (!javaPackage && grants.contains("plugin.storage")) {
            gateway.verifyTables(plugin.getSha256(), manifest);
        }
        // 停用期间只保存下次启用的选择，不启动代码、迁移业务表或注册菜单。
        if (change.isGrantsOnly() && !plugin.getEnabled()) {
            if (!installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getSavedGrants, mapper.writeValueAsString(grants))
                    .update(new InstalledPlugin())) {
                throw new ServiceException("保存插件权限设置失败");
            }
            return;
        }
        if (javaPackage) {
            releases.activate(plugin, change);
            return;
        }
        // 声明式插件不执行外部代码，启用前仍须逐字核对已保存的原始归档。
        try {
            Path archive = packages.getVerifiedArchive(plugin.getId(), plugin.getSha256());
            try {
                if (!PluginPackageReader.readLegacyPackage(archive).getManifest().equals(manifest)) {
                    throw new ServiceException("插件清单与原始归档不一致");
                }
            } finally {
                Files.deleteIfExists(archive);
            }
        } catch (IOException exception) {
            throw new ServiceException("读取插件归档失败", exception);
        }
        try {
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getActivePluginId, plugin.getPluginId()).set(InstalledPlugin::getEnabled, true)
                    .set(InstalledPlugin::getSavedGrants, null)
                    .set(InstalledPlugin::getRuntimeGrants, mapper.writeValueAsString(grants))
                    .set(InstalledPlugin::getGrantedCapabilityCount, grants.size())
                    // 保存授权时的清单快照，任何清单变更均需重新核验安装包和审批。
                    .set(InstalledPlugin::getRuntimePage, plugin.getManifest())
                    .update(new InstalledPlugin());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("请先停用该插件的其他版本", exception);
        }
        menus.updatePluginMenus(plugin, manifest, true);
    }

    /**
     * 卸载一个版本并按管理员选择保留数据或清理该版本管理的业务表和附件。
     *
     * @param parameter 卸载目标与数据保留选择
     * @return 是否已完成卸载及所选清理操作
     */
    @Lock4j(name = "system:organization")
    public boolean uninstallPlugin(PluginUninstallDTO parameter) {
        // MySQL 删表会隐式提交，必须先提交卸载并关闭插件上下文，再在同一组织锁下处理不可逆操作。
        String purgePluginId = new TransactionTemplate(transactions).execute(status -> removeInstallation(parameter));
        return purgePluginId == null || releases.deleteUninstalledData(purgePluginId);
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
        // 与启停及角色管理共用组织锁，防止清理最后一个版本时并发登记菜单或授予角色权限。
        boolean hasOtherVersion = installations.lambdaQuery().eq(InstalledPlugin::getPluginId, plugin.getPluginId())
                .ne(InstalledPlugin::getId, id).exists();
        if (!hasOtherVersion) {
            menus.deletePluginMenus(plugin.getPluginId());
        } else if (plugin.getEnabled()) {
            menus.updatePluginMenus(plugin, mapper.readTree(plugin.getManifest()), false);
        }
        if ("java".equals(plugin.getPackageKind())) {
            releases.uninstallPlugin(plugin);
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
     * 返回当前用户有权打开的页面以及允许操作与授权的能力。
     *
     * @param pluginId 插件标识
     * @return 仅当前账号可用的声明式操作及表单字段
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getPluginPage(String pluginId) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId)
                .eq(InstalledPlugin::getEnabled, true).one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        if ("java".equals(plugin.getPackageKind())) {
            return releases.getWorkspace(plugin, pluginId);
        }
        JsonNode manifest = getActiveManifest(plugin, pluginId);
        Set<String> grants = getGrants(plugin);
        Map<String, Object> actions = new LinkedHashMap<>();
        boolean pageAllowed = false;
        Map<String, Object> publicActions = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> item : manifest.get("operations").properties()) {
            JsonNode operation = item.getValue();
            if (operation.has("public")) {
                if (isGranted(operation, grants)) {
                    publicActions.put(item.getKey(), Map.of("title", operation.get("title"),
                            "kind", operation.get("public"), "fields", operation.has("fields") ? operation.get("fields") : Map.of()));
                }
                continue;
            }
            if (!hasOperation(pluginId, item.getKey())) {
                continue;
            }
            String action = operation.get("action").asString();
            if ("page".equals(action)) {
                pageAllowed = true;
            } else if (isGranted(operation, grants)) {
                // 浏览器只得到表单对应的普通数据，不下发查询模板或可执行资源。
                Map<String, Object> descriptor = new LinkedHashMap<>();
                descriptor.put("title", operation.get("title"));
                descriptor.put("action", action);
                descriptor.put("fields", operation.has("fields") ? operation.get("fields") : Map.of());
                descriptor.put("acceptFile", "files.upload".equals(action) || operation.path("acceptFile").asBoolean(false));
                descriptor.put("url", manifest.path("capabilities").path(action).path("url").asString(""));
                for (String field : new String[]{"view", "intent", "statuses", "optionalFile"}) {
                    if (operation.has(field)) {
                        descriptor.put(field, operation.get(field));
                    }
                }
                pageAllowed |= operation.path("showInMenu").asBoolean(false);
                actions.put(item.getKey(), descriptor);
            }
        }
        if (!pageAllowed) {
            throw new AccessDeniedException("没有插件页面权限");
        }
        return Map.of("name", plugin.getName(), "pageFormat", "whim.actions.v1",
                "version", plugin.getVersion(), "revision", plugin.getSha256(), "operations", actions, "publicOperations", publicActions);
    }

    /**
     * 只在已启用版本中解析方法和路径，复用工作区的授权、版本与附件限制。
     *
     * @param route 当前版本及业务路由请求
     * @return 插件业务结果
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public JsonNode invokePluginRoute(PluginRouteDTO route) {
        InstalledPlugin plugin = getActivePlugin(route.getPluginId());
        if (!"java".equals(plugin.getPackageKind())) {
            throw new IllegalArgumentException("此插件没有登记 Java 控制器");
        }
        // 安装时已拒绝重复的方法与路径。版本失效时不能自动改投新版同名接口。
        JsonNode operations = mapper.readTree(plugin.getManifest()).path("operations");
        for (Map.Entry<String, JsonNode> item : operations.properties()) {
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
                return releases.invoke(plugin, command, null);
            }
        }
        throw new IllegalArgumentException("插件接口或请求方法未登记");
    }

    /**
     * 在插件启用状态和角色权限约束下执行后台操作。
     *
     * @param command 插件、操作和业务参数
     * @param file 当前操作可选的上传附件
     * @return 插件操作结果
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public JsonNode invokePlugin(PluginOperationDTO command, MultipartFile file) {
        InstalledPlugin plugin = getActivePlugin(command.getPluginId());
        if ("java".equals(plugin.getPackageKind())) {
            return releases.invoke(plugin, command, file);
        }
        return execute(plugin, command, file, null);
    }

    /**
     * 按安装记录和上传账号校验私有下载，不接收任何存储配置。
     *
     * @param command 下载操作与文件标识
     * @return 可下载的私有附件
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public PluginAttachment getPrivateAttachment(PluginOperationDTO command) {
        InstalledPlugin plugin = getActivePlugin(command.getPluginId());
        JsonNode manifest = getActiveManifest(plugin, command.getPluginId());
        JsonNode operation = manifest.path("operations").path(command.getOperation());
        if (!"files.download".equals(operation.path("action").asString(""))
                || !isGranted(operation, getGrants(plugin)) || !hasOperation(plugin.getPluginId(), command.getOperation())) {
            throw new AccessDeniedException("没有该插件的附件下载权限");
        }
        JsonNode input = bindInput(plugin, manifest, command);
        return attachments.getAttachment(plugin.getId(), input.get("fileKey").asString(), false);
    }

    /**
     * 执行经管理员和宿主共同批准的公开查询。
     *
     * @param query 插件标识、操作码和查询条件
     * @return 本次可公开的字段
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public JsonNode getPublicResult(Map<String, String> query) {
        PluginOperationDTO command = getPublicCommand(query);
        InstalledPlugin plugin = getActivePlugin(command.getPluginId());
        return "java".equals(plugin.getPackageKind()) ? releases.invokePublic(plugin, command, "publicQuery")
                : execute(plugin, command, null, "query");
    }

    /**
     * 公开下载只能指向此次查询可见的已发布记录，禁止跳转外部链接。
     *
     * @param query 插件标识、操作码和查询条件
     * @return 可见附件，没有已发布记录时为空
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public PluginAttachment getPublicAttachment(Map<String, String> query) {
        PluginOperationDTO command = getPublicCommand(query);
        InstalledPlugin plugin = getActivePlugin(command.getPluginId());
        if ("java".equals(plugin.getPackageKind())) {
            JsonNode result = releases.invokePublic(plugin, command, "publicDownload");
            // 插件只选择己方业务附件，文件名、实际存储对象和响应头均由宿主提供。
            return result.isNull() ? null : attachments.getAttachment(plugin.getAttachmentOwnerId(),
                    result.path("fileKey").asString(""), true);
        }
        JsonNode result = execute(plugin, command, null, "download");
        return result.isNull() ? null : attachments.getAttachment(plugin.getId(), result.get("fileKey").asString(), true);
    }

    /**
     * 释放安装行锁后再传输附件，固定为下载响应，禁止浏览器按网页执行。
     *
     * @param attachment 已通过宿主校验的附件
     * @param response 响应流
     */
    public void downloadAttachment(PluginAttachment attachment, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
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
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        return plugin;
    }

    /**
     * 拒绝未经授权的清单变更和旧版本工作区内容。
     *
     * @param plugin 已启用版本
     * @param pluginId 请求指定的插件标识
     * @return 已验证的清单
     */
    private JsonNode getActiveManifest(InstalledPlugin plugin, String pluginId) {
        if (!pluginId.equals(plugin.getPluginId()) || !plugin.getManifest().equals(plugin.getRuntimePage())) {
            throw new AccessDeniedException("插件版本或授权清单不一致，请重新审批");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        policy.validateManifest(manifest);
        if (!pluginId.equals(manifest.get("pluginId").asString())) {
            throw new AccessDeniedException("插件身份不一致");
        }
        return manifest;
    }

    /**
     * 从当前安装行获取有效授权，禁止使用客户端或插件中的授权缓存。
     *
     * @param plugin 当前安装版本
     * @return 已批准能力
     */
    private Set<String> getGrants(InstalledPlugin plugin) {
        return mapper.readTree(plugin.getRuntimeGrants()).valueStream()
                .map(JsonNode::asString).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 操作本身和附加能力必须全部获批，超级管理员也不能跳过。
     *
     * @param operation 受限操作
     * @param grants 版本授权
     * @return 是否获准
     */
    private boolean isGranted(JsonNode operation, Set<String> grants) {
        return grants.contains(operation.path("action").asString(""))
                && (!operation.path("acceptFile").asBoolean(false) || grants.contains("files.upload"))
                && (!operation.path("requiresUpload").asBoolean(false) || grants.contains("files.upload"))
                && (!operation.path("requiresDownload").asBoolean(false) || grants.contains("files.download"))
                && (!operation.has("public") || grants.contains("plugin.public"))
                && (!"download".equals(operation.path("public").asString("")) || grants.contains("files.download"));
    }

    /**
     * 限制表单大小，仅绑定清单中声明的字段。
     *
     * @param plugin 活动安装版本
     * @param manifest 清单
     * @param command 业务操作
     * @return 字段绑定结果
     */
    private JsonNode bindInput(InstalledPlugin plugin, JsonNode manifest, PluginOperationDTO command) {
        // 匿名请求由宿主内部构造；后台请求必须绑定页面所见版本。
        if (!manifest.get("operations").get(command.getOperation()).has("public")
                && !plugin.getSha256().equals(command.getRevision())) {
            throw new AccessDeniedException("插件版本已变化，请重新打开工作区");
        }
        JsonNode input = command.getInput();
        if (input != null && (!input.isObject() || mapper.writeValueAsBytes(input).length > 32768)) {
            throw new IllegalArgumentException("插件操作输入须为不超过 32 KiB 的 JSON 对象");
        }
        return new PluginFields(manifest).bindInput(command.getOperation(), input == null ? mapper.createObjectNode() : input);
    }

    /**
     * 单次请求只分派一个管理员授权的动作。外部输入不能指定目标地址或切换宿主服务。
     *
     * @param plugin 已锁定版本
     * @param command 操作与输入
     * @param file 可选附件
     * @param publicKind 公开操作种类，登录调用时为空
     * @return 受控操作结果
     */
    private JsonNode execute(InstalledPlugin plugin, PluginOperationDTO command, MultipartFile file, String publicKind) {
        JsonNode manifest = getActiveManifest(plugin, command.getPluginId());
        Set<String> grants = getGrants(plugin);
        String name = command.getOperation();
        JsonNode operation = manifest.path("operations").path(name);
        if (!operation.isObject() || !isGranted(operation, grants)) {
            throw new AccessDeniedException("该操作未声明或未获管理员授权");
        }
        if (publicKind == null) {
            if (operation.has("public") || !hasOperation(plugin.getPluginId(), name)) {
                throw new AccessDeniedException("没有该插件后台操作权限");
            }
        } else if (!publicKind.equals(operation.path("public").asString(""))) {
            throw new AccessDeniedException("插件未开放该操作");
        }
        String action = operation.get("action").asString();
        boolean uploading = "files.upload".equals(action) || operation.path("acceptFile").asBoolean(false);
        if (file != null && !uploading || file == null && uploading && !operation.path("optionalFile").asBoolean(false)) {
            throw new AccessDeniedException("当前操作与附件提交方式不一致");
        }
        JsonNode input = bindInput(plugin, manifest, command);
        log.info("插件能力调用，安装记录={}，操作={}，能力={}，账号={}", plugin.getId(), name, action,
                publicKind == null ? authentication.getUserId() : null);
        if (action.startsWith("network.get.")) {
            return network.getJson(manifest.get("capabilities").get(action).get("url").asString());
        }
        return switch (action) {
            case "files.upload" -> {
                Map<String, String> saved = attachments.addAttachment(plugin.getId(), file, false);
                yield mapper.valueToTree(Map.of("fileKey", saved.get("_fileKey"), "fileName", saved.get("_fileName")));
            }
            case "employee.summary.read" -> mapper.valueToTree(employees.getEmployeeSummariesByIds(
                    input.get("ids").valueStream().map(JsonNode::asLong).toList()));
            case "organization.read" -> {
                JsonNode status = input.path("status");
                if (status.isIntegralNumber() && status.asLong() != 0 && status.asLong() != 1) {
                    throw new IllegalArgumentException("部门状态仅支持 0 或 1");
                }
                yield mapper.valueToTree(organization.getDepartments(input.path("name").asString(null),
                        status.isIntegralNumber() ? status.asInt() : null));
            }
            case "plugin.storage" -> gateway.executeOperation(plugin, manifest, command, grants, publicKind,
                    session -> new PluginStorageOperation(session, plugin.getPluginId(), operation, input).execute(file));
            default -> throw new AccessDeniedException("该能力不支持普通调用");
        };
    }

    /**
     * 按服务端登录快照核对精确的插件操作权限。
     *
     * @param pluginId 插件标识
     * @param operation 插件操作码
     * @return 当前账号是否有权执行
     */
    private boolean hasOperation(String pluginId, String operation) {
        return authentication.isSuperAdministrator()
                || authentication.getCurrentUserInfo().getPermissionCodeSet().contains("plugin:" + pluginId + ":" + operation);
    }
}
