package com.whim.plugin.runtime.execution;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.AccessDeniedException;
import com.whim.core.exception.ServiceException;
import com.whim.plugin.model.dto.PluginOperationDTO;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.model.entity.PluginAttachment;
import com.whim.plugin.runtime.JavaPluginRunner;
import com.whim.plugin.runtime.web.PluginSite;
import com.whim.plugin.service.IInstalledPluginService;
import com.whim.plugin.service.IPluginAttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 根据当前授权裁剪工作区，校验并分发登录和公开插件操作。
 */
@Service
@RequiredArgsConstructor
public class PluginOperationDispatcher {
    private final AuthenticationContext authentication;
    private final JavaPluginRunner runner;
    private final PluginSite site;
    private final IInstalledPluginService installations;
    private final IPluginAttachmentService attachments;
    private final JsonMapper mapper;

    /**
     * 根据当前用户的页面和操作权限裁剪注册信息。
     *
     * @param plugin 已启用的安装记录
     * @param pluginId 路由插件标识
     * @return 供宿主页面容器使用的登记与授权
     */
    public Map<String, Object> getWorkspace(InstalledPlugin plugin, String pluginId) {
        if (!plugin.getPluginId().equals(pluginId) || !runner.isRunning(pluginId, plugin.getSha256())) {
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
            // 纯后端只下发受保护的业务操作，匿名分发仍走专用入口。
            if (headless && !operation.getValue().path("transport").asString("").startsWith("public")
                    && (admin || permissions.contains(prefix + name))) {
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
        // 摘要标识归档内容，启用标识区分同一归档的不同授权批次。
        workspace.put("pageFormat", "whim.vue");
        workspace.put("revision", plugin.getSha256());
        workspace.put("activation", plugin.getRuntimePage());
        workspace.put("resourceBase", headless ? "" : site.getResourceBase(plugin.getSha256()));
        workspace.put("uploadLimit", attachments.getUploadLimit());
        workspace.put("registration", Map.of("pages", pages, "operations", operations));
        return workspace;
    }

    /**
     * 验证页面归属和当前授权批次，按精确操作收窄登录快照。
     *
     * @param plugin 已加锁的当前版本
     * @param manifest 当前版本的安装清单
     * @param command 用户操作与业务输入
     * @param file 经宿主接收的单个业务附件
     * @return 独立控制器的业务响应
     */
    public JsonNode invokePluginOperation(InstalledPlugin plugin, JsonNode manifest, PluginOperationDTO command,
            MultipartFile file) {
        if (!plugin.getPluginId().equals(command.getPluginId()) || !plugin.getSha256().equals(command.getRevision())
                || command.getActivation() == null || !command.getActivation().equals(plugin.getRuntimePage())) {
            throw new AccessDeniedException("插件版本或授权已变更，请重新打开页面");
        }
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
            PluginAttachment saved = attachments.addAttachment(plugin.getAttachmentOwnerId(), file);
            object.putObject("attachment").put("fileKey", saved.getFileKey())
                    .put("fileName", saved.getFileName()).put("fileSize", saved.getFileSize());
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
    public JsonNode invokePublicOperation(InstalledPlugin plugin, PluginOperationDTO command, String transport) {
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
            JsonNode result = runner.invokePlugin(plugin.getPluginId(), plugin.getSha256(), operation, input, anonymous);
            if (mapper.writeValueAsBytes(result).length > 1024 * 1024) {
                throw new IllegalArgumentException("插件响应过大");
            }
            return result;
        } catch (RuntimeException exception) {
            if (!runner.isRunning(plugin.getPluginId(), plugin.getSha256())) {
                site.revoke(plugin.getSha256());
                installations.updatePluginErrorAfterRollback(plugin, "插件上下文不可用，业务请求未自动重试");
            }
            throw exception;
        }
    }
}
