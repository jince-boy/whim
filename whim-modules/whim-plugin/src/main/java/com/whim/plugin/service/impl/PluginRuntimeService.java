package com.whim.plugin.service.impl;

import com.baomidou.lock.annotation.Lock4j;
import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.model.dto.PluginActivationDTO;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.database.PluginDatabaseGateway;
import com.whim.plugin.database.PluginDatabasePolicy;
import com.whim.plugin.runtime.PluginWorkerClient;
import com.whim.plugin.sdk.manifest.PluginRuntimeType;
import com.whim.plugin.service.IInstalledPluginService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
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
public class PluginRuntimeService {
    private final IInstalledPluginService installations;
    private final PluginPackagePartService packages;
    private final PluginMenuService menus;
    private final PluginWorkerClient worker;
    private final PluginDatabasePolicy policy;
    private final PluginDatabaseGateway gateway;
    private final PluginCatalogService catalog;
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
        // 在取得安装行写锁前读取官方清单。停用和已明确确认的第三方包无需等待外部仓库。
        String accepted = change.getAcceptedRiskSha256();
        Map<String, String> digests = change.getEnabled() && accepted == null ? catalog.getOfficialDigests() : Map.of();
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
        // 安装只能保存归档。首次加载任何可执行代码前，由有配置权限的操作者确认当前这一份归档。
        if (accepted != null && !accepted.equals(plugin.getSha256())) {
            throw new AccessDeniedException("确认的安装包与当前版本不一致，请刷新详情后重新确认");
        }
        if (accepted == null && !plugin.matchesOfficialPackage(digests)) {
            throw new AccessDeniedException("未核验为官方插件，请刷新详情并确认第三方插件运行风险");
        }
        policy.validateManifest(manifest);
        Set<String> grants = change.getGrants();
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
            throw new IllegalArgumentException("插件须提供独立 Java 入口或原生 JS 页面，且操作声明有效");
        }
        JsonNode requested = manifest.get("capabilities");
        Set<String> supported = PluginRuntimeType.getRuntimeType(backend, entry).getCapabilities();
        if (requested.properties().stream().anyMatch(item -> !supported.contains(item.getKey()))
                || grants.stream().anyMatch(code -> !requested.has(code))
                || requested.properties().stream().anyMatch(item -> item.getValue().path("required").asBoolean(false)
                    && !grants.contains(item.getKey()))) {
            throw new IllegalArgumentException("请选择插件所声明的必需能力");
        }
        String page = entry.isEmpty() ? null : packages.getRuntimeResources(plugin.getId(), plugin.getSha256(),
                Set.of(entry)).get(entry);
        if (backend) {
            if (grants.contains("plugin.storage")) {
                gateway.verifyTables(manifest);
            }
            worker.preparePlugin(plugin, manifest);
        }
        try {
            installations.lambdaUpdate().eq(InstalledPlugin::getId, plugin.getId())
                    .set(InstalledPlugin::getActivePluginId, plugin.getPluginId()).set(InstalledPlugin::getEnabled, true)
                    .set(InstalledPlugin::getRuntimeGrants, mapper.writeValueAsString(grants))
                    .set(InstalledPlugin::getGrantedCapabilityCount, grants.size())
                    .set(InstalledPlugin::getRuntimePage, page)
                    .update(new InstalledPlugin());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("请先停用该插件的其他版本", exception);
        }
        if (!entry.isEmpty()) {
            menus.updatePluginMenus(plugin.getPluginId(), manifest, true);
        }
    }

    /**
     * 卸载一个安装版本并收回其能力，保留共享的业务表和附件。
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
                .set(InstalledPlugin::getRuntimePage, null)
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
     * @return 原生 Vue 入口，以及当前账号可用的操作和插件能力
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getPluginPage(String pluginId) {
        InstalledPlugin plugin = installations.lambdaQuery().eq(InstalledPlugin::getActivePluginId, pluginId)
                .eq(InstalledPlugin::getEnabled, true).one();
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
        policy.validateManifest(manifest);
        return Map.of("nativeSource", plugin.getRuntimePage(), "pageFormat", "whim.native.v1",
                "version", plugin.getVersion(), "revision", plugin.getSha256(), "operations", allowed, "grants", grants);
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
        return execute(command, file, null);
    }

    /**
     * 根据公开接口参数执行已获授权的只读操作。
     *
     * @param query 包含插件标识、操作码和各业务字段的查询参数
     * @param kind 公开结果类型
     * @return 插件公开的数据或下载描述
     */
    @Transactional(rollbackFor = Exception.class, timeout = 30)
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
        return execute(command, null, "json".equals(kind) ? "query" : kind);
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
        // 写操作按活动版本串行，公开读取仍可并发。锁一直持有到业务库事务结束。
        InstalledPlugin plugin = installations.lambdaQuery().select(InstalledPlugin::getId, InstalledPlugin::getPluginId,
                        InstalledPlugin::getManifest, InstalledPlugin::getSha256, InstalledPlugin::getRuntimeGrants)
                .eq(InstalledPlugin::getActivePluginId, command.getPluginId()).eq(InstalledPlugin::getEnabled, true)
                .last(publicKind == null ? "FOR UPDATE" : "LOCK IN SHARE MODE").one();
        if (plugin == null) {
            throw new IllegalArgumentException("插件尚未启用");
        }
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        policy.validateManifest(manifest);
        String name = command.getOperation();
        JsonNode operation = manifest.path("operations").path(name);
        Set<String> grants = mapper.readTree(plugin.getRuntimeGrants()).valueStream()
                .map(JsonNode::asString).collect(Collectors.toUnmodifiableSet());
        if (!manifest.has("backendEntry") || !operation.isObject()) {
            throw new AccessDeniedException("插件未声明该后台操作");
        }
        if (publicKind == null) {
            if (!hasOperation(plugin.getPluginId(), name) || operation.has("public")) {
                throw new AccessDeniedException("没有该插件后台操作权限");
            }
        } else if (!grants.contains("plugin.public") || !publicKind.equals(operation.path("public").asString(""))) {
            throw new AccessDeniedException("插件未开放该操作");
        }
        if (file != null && (!operation.path("acceptFile").asBoolean(false) || !grants.contains("plugin.files"))) {
            throw new AccessDeniedException("当前操作未获上传附件权限");
        }
        JsonNode input = command.getInput();
        if (input != null && (!input.isObject() || mapper.writeValueAsBytes(input).length > 32768)) {
            throw new IllegalArgumentException("插件操作输入须为不超过 32 KiB 的 JSON 对象");
        }
        // 即使浏览器携带登录态，匿名操作也不能借用系统账号能力。
        Set<String> effective = publicKind == null ? grants : grants.stream()
                .filter(code -> code.startsWith("plugin.")).collect(Collectors.toUnmodifiableSet());
        return gateway.executeOperation(manifest, command, effective, publicKind,
                session -> worker.executePlugin(plugin, manifest, effective, command, file, session));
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
