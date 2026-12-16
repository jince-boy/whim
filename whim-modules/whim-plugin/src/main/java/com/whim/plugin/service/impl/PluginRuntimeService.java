package com.whim.plugin.service.impl;

import com.baomidou.lock.annotation.Lock4j;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginWorkspace;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.support.PluginAttachmentStore;
import com.whim.plugin.support.NativePluginPage;
import com.whim.plugin.support.PluginSqlRuntime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 管理插件生命周期、能力授权及受限操作的执行。
 */
@Service
@RequiredArgsConstructor
public class PluginRuntimeService {
    private final IInstalledPluginService installations;
    private final PluginWorkspaceService workspaces;
    private final PluginPackagePartService packages;
    private final PluginMenuService menus;
    private final PluginSqlRuntime runtime;
    private final TrustedPluginJavaRuntime javaRuntime;
    private final PluginRuntimeProperties properties;
    private final PluginAttachmentStore attachments;
    private final AuthenticationContext authentication;
    private final JsonMapper mapper;

    /**
     * 在同一事务中启停版本、变更管理员同意的能力并登记角色操作。
     *
     * @param change 安装记录、目标状态和所选能力
     */
    @Lock4j(name = "system:organization")
    @Transactional(rollbackFor = Exception.class)
    public void configurePlugin(PluginActivationDTO change) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getId, change.getId())
                .last("FOR UPDATE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("安装记录不存在");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        if (!change.getEnabled()) {
            if (!plugin.getEnabled()) {
                return;
            }
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getEnabled, false).set(InstalledPlugin::getActivePluginId, null)
                    .set(InstalledPlugin::getRuntimeGrants, "[]").set(InstalledPlugin::getGrantedCapabilityCount, 0)
                    .update(new InstalledPlugin());
            if (manifest.has("frontendEntry")) {
                menus.updatePluginMenus(plugin.getPluginId(), manifest, false);
            }
            return;
        }
        if (isNativeCode(manifest)) {
            configureNativePlugin(plugin, manifest, change.getGrants());
            return;
        }
        if (!"sqlite-v1".equals(manifest.path("runtime").asString("")) || manifest.has("backendEntry")
                || manifest.has("migrationDirectory") || !manifest.has("frontendEntry")) {
            throw new IllegalArgumentException("此运行器需要声明式私有数据库插件及前端入口");
        }
        Set<String> grants = change.getGrants();
        JsonNode requested = manifest.get("capabilities");
        if (!grants.contains("plugin.storage") || !Set.of("plugin.storage", "plugin.files", "plugin.public").containsAll(grants)
                || grants.stream().anyMatch(code -> !requested.has(code))
                || requested.properties().stream().anyMatch(item -> item.getValue().path("required").asBoolean(false)
                        && !grants.contains(item.getKey()))) {
            throw new IllegalArgumentException("请选择全部必需能力，只能授予插件已申请且运行器支持的能力");
        }
        String entry = manifest.get("frontendEntry").asString();
        Map<String, String> resources = packages.getRuntimeResources(plugin.getId(), plugin.getSha256(),
                Set.of(entry, "runtime/program.json"));
        String programText = resources.get("runtime/program.json");
        if (entry.endsWith(".json")) {
            NativePluginPage.validatePage(resources.get(entry), manifest);
        }
        JsonNode program = mapper.readTree(programText);
        JsonNode ops = program.path("operations");
        JsonNode declared = manifest.get("operations");
        if (!ops.isObject() || ops.size() != declared.size() || ops.size() > 64
                || declared.properties().stream().anyMatch(item -> !ops.has(item.getKey())
                    || item.getValue().get("title").asString().length() > 64
                    || plugin.getPluginId().length() + item.getKey().length() > 120)
                || declared.properties().stream().filter(item -> item.getValue().path("showInMenu").asBoolean(false)).count() != 1
                || manifest.get("name").asString().length() > 64) {
            throw new IllegalArgumentException("插件操作与清单不一致，或缺少唯一的菜单入口");
        }
        // 数据库唯一键保证每个插件同时只有一个启用版本，授权绑定到具体安装记录。
        try {
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getActivePluginId, plugin.getPluginId()).set(InstalledPlugin::getEnabled, true)
                    .set(InstalledPlugin::getRuntimeGrants, mapper.writeValueAsString(grants))
                    .set(InstalledPlugin::getGrantedCapabilityCount, grants.size())
                    .set(InstalledPlugin::getRuntimeProgram, programText).set(InstalledPlugin::getRuntimePage, resources.get(entry))
                    .update(new InstalledPlugin());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("请先停用该插件的其他版本", exception);
        }
        PluginWorkspace space = workspaces.lambdaQuery().eq(PluginWorkspace::getPluginId, plugin.getPluginId()).one();
        Map<String, Object> request = new HashMap<>(Map.of("action", "enable", "program", program));
        if (space != null) {
            request.put("database", space.getDatabaseImage());
        } else {
            space = new PluginWorkspace();
            space.setPluginId(plugin.getPluginId());
        }
        space.setDatabaseImage(Base64.getDecoder().decode(runtime.executeOperation(request).get("database").asString()));
        if (!workspaces.saveOrUpdate(space)) {
            throw new ServiceException("保存插件私有数据库失败");
        }
        menus.updatePluginMenus(plugin.getPluginId(), manifest, true);
    }

    /**
     * 预检并启用摘要受信的原生插件，不更改声明式插件的数据。
     *
     * @param plugin 已加锁的安装记录
     * @param manifest 插件清单
     * @param grants 安装管理员实际批准的能力
     */
    private void configureNativePlugin(InstalledPlugin plugin, JsonNode manifest, Set<String> grants) {
        requireTrustedDigest(plugin);
        boolean backend = manifest.has("backendEntry");
        String entry = manifest.path("frontendEntry").asString("");
        JsonNode operations = manifest.get("operations");
        long pages = operations.properties().stream().filter(item -> item.getValue().path("showInMenu").asBoolean(false)).count();
        if (manifest.has("runtime") || manifest.has("migrationDirectory") || operations.size() > 64
                || manifest.get("name").asString().length() > 64
                || operations.properties().stream().anyMatch(item -> item.getValue().get("title").asString().length() > 64
                    || plugin.getPluginId().length() + item.getKey().length() > 120)
                || (!entry.isEmpty() && (!entry.endsWith(".js") || pages != 1))
                || (backend && operations.size() == 0) || (!backend && operations.size() != 1)) {
            throw new IllegalArgumentException("可信插件要求独立 Java 入口或原生 JS 页面，且操作声明有效");
        }
        JsonNode requested = manifest.get("capabilities");
        if ((!backend && !requested.properties().isEmpty())
                || requested.properties().stream().anyMatch(item -> !"organization.read".equals(item.getKey()))
                || grants.stream().anyMatch(code -> !requested.has(code))
                || requested.properties().stream().anyMatch(item -> item.getValue().path("required").asBoolean(false)
                    && !grants.contains(item.getKey()))) {
            throw new IllegalArgumentException("请选择可信插件所声明的必需能力");
        }
        String page = entry.isEmpty() ? null : packages.getRuntimeResources(plugin.getId(), plugin.getSha256(),
                Set.of(entry)).get(entry);
        if (backend) {
            javaRuntime.executePlugin(plugin.getId(), plugin.getSha256(), manifest, mapper.valueToTree(grants), null, null);
        }
        try {
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getActivePluginId, plugin.getPluginId()).set(InstalledPlugin::getEnabled, true)
                    .set(InstalledPlugin::getRuntimeGrants, mapper.writeValueAsString(grants))
                    .set(InstalledPlugin::getGrantedCapabilityCount, grants.size())
                    .set(InstalledPlugin::getRuntimeProgram, null).set(InstalledPlugin::getRuntimePage, page)
                    .update(new InstalledPlugin());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("请先停用该插件的其他版本", exception);
        }
        if (!entry.isEmpty()) {
            menus.updatePluginMenus(plugin.getPluginId(), manifest, true);
        }
    }

    /**
     * 区分会加载可信代码的插件与受限 SQLite 插件。
     *
     * @param manifest 插件清单
     * @return 声明 Java 或原生 JS 入口时为 true
     */
    private boolean isNativeCode(JsonNode manifest) {
        return manifest.has("backendEntry") || manifest.path("frontendEntry").asString("").endsWith(".js");
    }

    /**
     * 按完整 ZIP 摘要检查信任列表，已启用记录也不能绕过撤销。
     *
     * @param plugin 安装记录
     */
    private void requireTrustedDigest(InstalledPlugin plugin) {
        if (!properties.getTrustedPackageDigests().contains(plugin.getSha256())) {
            throw new AccessDeniedException("此插件包含可执行代码，其安装包摘要未获宿主信任");
        }
    }

    /**
     * 卸载一个安装版本并收回其能力，保留各版本共用的插件私有库和附件。
     *
     * @param id 安装记录主键
     */
    @Lock4j(name = "system:organization")
    @Transactional(rollbackFor = Exception.class)
    public void uninstallPlugin(Long id) {
        // 与运行调用争用同一安装行，确保已开始的操作先完成，卸载提交后不能再发起调用。
        InstalledPlugin plugin = installations.lambdaQuery().select(InstalledPlugin::getId, InstalledPlugin::getPluginId,
                        InstalledPlugin::getEnabled, InstalledPlugin::getManifest)
                .eq(InstalledPlugin::getId, id).last("FOR UPDATE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件安装记录不存在");
        }
        // 与启停及角色管理共用组织锁，防止清理最后一个版本时并发登记菜单或授予角色权限。
        boolean hasOtherVersion = installations.lambdaQuery().eq(InstalledPlugin::getPluginId, plugin.getPluginId())
                .ne(InstalledPlugin::getId, id).exists();
        if (!hasOtherVersion) {
            menus.deletePluginMenus(plugin.getPluginId());
        } else if (plugin.getEnabled() && mapper.readTree(plugin.getManifest()).has("frontendEntry")) {
            menus.updatePluginMenus(plugin.getPluginId(), mapper.readTree(plugin.getManifest()), false);
        }
        packages.deletePackageParts(id);
        // 逻辑删除保留安装审计，须显式释放活动版本唯一键并清除运行内容和授权。
        installations.lambdaUpdate().eq(InstalledPlugin::getId, id)
                .set(InstalledPlugin::getActivePluginId, null).set(InstalledPlugin::getEnabled, false)
                .set(InstalledPlugin::getRuntimePage, null).set(InstalledPlugin::getRuntimeProgram, null)
                .set(InstalledPlugin::getRuntimeGrants, null).set(InstalledPlugin::getGrantedCapabilityCount, 0)
                .update(new InstalledPlugin());
        if (!installations.removeById(id)) {
            throw new ServiceException("删除插件安装记录失败");
        }
    }

    /**
     * 返回当前用户有权打开的页面以及允许操作与授权的能力。
     *
     * @param pluginId 插件标识
     * @return 原生页面描述或历史 HTML 入口，以及当前账号可用的操作和插件能力
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getPluginPage(String pluginId) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId).one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        JsonNode ops = manifest.get("operations");
        List<String> allowed = ops.properties().stream().filter(item -> hasOperation(plugin.getPluginId(), item.getKey()))
                .map(Map.Entry::getKey).toList();
        if (allowed.stream().noneMatch(code -> ops.get(code).path("showInMenu").asBoolean(false))) {
            throw new AccessDeniedException("没有插件页面权限");
        }
        JsonNode grants = mapper.readTree(plugin.getRuntimeGrants());
        if (isNativeCode(manifest)) {
            requireTrustedDigest(plugin);
            return Map.of("nativeSource", plugin.getRuntimePage(), "pageFormat", "whim.native.v1",
                    "version", plugin.getVersion(), "revision", plugin.getSha256(), "operations", allowed, "grants", grants);
        }
        if (manifest.path("frontendEntry").asString("").endsWith(".json")) {
            return Map.of("page", mapper.readTree(plugin.getRuntimePage()), "operations", allowed, "grants", grants);
        }
        return Map.of("html", plugin.getRuntimePage(), "operations", allowed, "grants", grants);
    }

    /**
     * 在插件启用状态和角色权限约束下执行后台操作。
     *
     * @param command 插件、操作和业务参数
     * @param file 当前操作可选的上传附件
     * @return 插件操作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode invokePlugin(PluginOperationDTO command, MultipartFile file) {
        return execute(command, file, null);
    }

    /**
     * 根据公开接口参数执行已获授权的只读操作。
     *
     * @param query 包含插件标识、操作码和各业务字段的查询参数
     * @param kind 公开结果类型
     * @return 插件公开的数据或下载描述
     */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode getPublicResult(Map<String, String> query, String kind) {
        if (query.size() > 32 || !query.containsKey("pluginId") || !query.containsKey("operation")) {
            throw new IllegalArgumentException("缺少插件或操作标识");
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
        return execute(command, null, kind);
    }

    /**
     * 锁定当前版本后检查授权并执行参数化操作，写入结果随宿主事务提交。
     *
     * @param command 插件及输入
     * @param file 私有附件
     * @param publicKind 公开调用类型，后台调用时为空
     * @return 插件返回的数据
     */
    private JsonNode execute(PluginOperationDTO command, MultipartFile file, String publicKind) {
        // 共享读锁允许并发检查更新；后台写操作与停用、撤权串行。
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, command.getPluginId())
                .last(publicKind == null ? "FOR UPDATE" : "LOCK IN SHARE MODE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        JsonNode grants = mapper.readTree(plugin.getRuntimeGrants());
        String name = command.getOperation();
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        if (isNativeCode(manifest)) {
            requireTrustedDigest(plugin);
            if (!manifest.has("backendEntry") || publicKind != null || file != null
                    || !manifest.get("operations").has(name) || !hasOperation(plugin.getPluginId(), name)) {
                throw new AccessDeniedException("未授权的可信 Java 插件操作");
            }
            JsonNode input = command.getInput() == null ? mapper.createObjectNode() : command.getInput();
            if (!input.isObject() || input.toString().length() > 32768) {
                throw new IllegalArgumentException("插件操作输入须为不超过 32 KiB 的 JSON 对象");
            }
            return javaRuntime.executePlugin(plugin.getId(), plugin.getSha256(), manifest, grants, name, input);
        }
        JsonNode program = mapper.readTree(plugin.getRuntimeProgram());
        JsonNode op = program.get("operations").path(name);
        if (!op.isObject() || !hasGrant(grants, "plugin.storage")) {
            throw new AccessDeniedException("插件操作不存在或缺少存储授权");
        }
        if (publicKind == null) {
            if (!hasOperation(plugin.getPluginId(), name)) {
                throw new AccessDeniedException("没有该插件操作权限");
            }
        } else if (!hasGrant(grants, "plugin.public") || !"read".equals(op.path("mode").asString(""))
                || !publicKind.equals(op.path("public").asString(""))) {
            throw new AccessDeniedException("插件未开放该操作");
        }
        JsonNode input = command.getInput() == null ? mapper.createObjectNode() : command.getInput();
        if (!input.isObject() || input.toString().length() > 32768) {
            throw new IllegalArgumentException("插件操作输入须为不超过 32 KiB 的 JSON 对象");
        }
        if (publicKind != null) {
            for (String key : op.path("inputs").propertyNames()) {
                if (input.has(key) && "integer".equals(op.path("inputs").get(key).path("type").asString(""))) {
                    try {
                        ((ObjectNode) input).put(key, Integer.parseInt(input.get(key).asString()));
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException("整数格式错误：" + key, exception);
                    }
                }
            }
        }
        Map<String, Object> context = new HashMap<>();
        context.put("_fileKey", null);
        context.put("_fileName", null);
        if (file != null) {
            if (!op.path("acceptFile").asBoolean(false) || !hasGrant(grants, "plugin.files")) {
                throw new AccessDeniedException("当前操作未获上传附件权限");
            }
            context.putAll(attachments.addAttachment(plugin.getPluginId(), file));
        }
        context.put("_filesAllowed", hasGrant(grants, "plugin.files") ? 1 : 0);
        PluginWorkspace space = workspaces.lambdaQuery().eq(PluginWorkspace::getPluginId, plugin.getPluginId()).one();
        if (space == null) {
            throw new ServiceException("插件私有数据库不存在");
        }
        JsonNode response = runtime.executeOperation(Map.of("action", "call", "name", name, "args", input,
                "context", context, "program", program, "database", space.getDatabaseImage()));
        if (response.has("database")) {
            space.setDatabaseImage(Base64.getDecoder().decode(response.get("database").asString()));
            if (!workspaces.updateById(space)) {
                throw new ServiceException("保存插件业务数据失败");
            }
            for (JsonNode released : response.path("released")) {
                attachments.releaseAttachment(plugin.getPluginId(), released.asString());
            }
        }
        JsonNode data = response.get("data");
        if ("download".equals(publicKind) && data != null && data.path("fileKey").isString() && !hasGrant(grants, "plugin.files")) {
            throw new AccessDeniedException("插件附件分发授权已关闭");
        }
        return data;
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

    /**
     * 判断当前安装版本是否获准指定宿主能力。
     *
     * @param grants 当前版本已同意的能力
     * @param code 能力码
     * @return 是否已授权
     */
    private boolean hasGrant(JsonNode grants, String code) {
        return grants.valueStream().anyMatch(value -> code.equals(value.asString()));
    }
}
