package com.whim.plugin.runtime.archive;

import com.whim.plugin.sdk.HostServiceCatalog;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 校验 Java 插件的能力声明，按管理员确认的权限构建运行授权。
 */
@Service
public class PluginReleasePolicy {
    private static final String DATABASE_REASON = "启用时执行本版本的表结构迁移，运行期间可读写该插件的专属业务表";
    private static final String FRONTEND_REASON = "页面脚本与后台共享文档和登录环境，可读取页面和浏览器存储，并以登录用户身份发起请求";
    private final JsonMapper mapper = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    /**
     * 从已核验的 ZIP 构建宿主展示和运行时共用的清单。
     *
     * @param archive 已验证归档
     * @return 规范化清单
     */
    public ObjectNode getManifest(JavaPluginPackage archive) {
        JsonNode source = archive.getManifest();
        PluginCompatibility.validate(source);
        ObjectNode manifest = mapper.createObjectNode();
        for (String key : Set.of("name", "version", "backendEntry", "pluginId")) {
            if (!source.path(key).isString() || source.get(key).asString().isBlank()) {
                throw new IllegalArgumentException("插件名称、标识、版本或后端入口缺失");
            }
            manifest.put(key, source.get(key).asString());
        }
        if (manifest.get("name").asString().length() > 50) {
            throw new IllegalArgumentException("插件名称不能超过 50 个字符");
        }
        manifest.put("runtime", "java");
        ObjectNode capabilities = manifest.putObject("capabilities");
        JsonNode requested = source.path("capabilities");
        if (source.has("capabilities") && (!requested.isObject() || requested.size() > 32)) {
            throw new IllegalArgumentException("请检查插件能力清单");
        }
        Set<String> available = new HashSet<>(HostServiceCatalog.getOperations().keySet());
        available.add("session.safe");
        available.addAll(Set.of("plugin.public", "files.upload", "files.download"));
        for (Map.Entry<String, JsonNode> item : requested.properties()) {
            JsonNode value = item.getValue();
            String reason = value.path("reason").asString("");
            if (!available.contains(item.getKey()) || reason.isBlank() || reason.length() > 240
                    || !value.path("required").isBoolean()) {
                throw new IllegalArgumentException("插件能力未开放或申请说明不完整");
            }
            capabilities.putObject(item.getKey()).put("reason", reason).put("required", value.get("required").asBoolean());
        }
        ObjectNode migrations = manifest.putObject("migrations");
        archive.getResources().forEach((name, bytes) -> {
            if (name.startsWith("database/")) {
                migrations.put(name.substring(name.lastIndexOf('/') + 1), DigestUtils.sha256Hex(bytes));
            }
        });
        if (!migrations.isEmpty()) {
            capabilities.putObject("plugin.database").put("required", true).put("reason", DATABASE_REASON);
        }
        // 由宿主生成必需授权，安装包不能删除或改写页面的数据使用提示。
        if (!archive.getPages().isEmpty()) {
            capabilities.putObject("plugin.frontend").put("required", true)
                    .put("reason", FRONTEND_REASON);
        }
        PluginExtensions.validate(source, manifest, capabilities);
        if (capabilities.size() > 32) {
            throw new IllegalArgumentException("插件申请的能力超过上限");
        }
        ObjectNode pages = manifest.putObject("pages");
        JsonNode navigation = archive.getNavigation();
        Set<String> entries = new HashSet<>();
        Set<String> paths = new HashSet<>();
        JsonNode directories = navigation.path("directories");
        if (navigation.has("mount") && !navigation.path("mount").asString("").matches("[A-Za-z][A-Za-z0-9]{0,127}")
                || navigation.has("directories") && (!directories.isObject() || directories.size() > 32)
                || archive.getPages().isEmpty() && !navigation.isEmpty()) {
            throw new IllegalArgumentException("插件挂载目录或菜单配置无效");
        }
        for (Map.Entry<String, JsonNode> directory : directories.properties()) {
            String key = directory.getKey();
            if (!key.matches("[a-z][A-Za-z0-9]{0,63}") || !paths.add("dir:" + key.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalArgumentException("插件目录标识无效或重复");
            }
            validateMenu(directory.getValue(), directories);
        }
        manifest.set("navigation", navigation);
        for (Map.Entry<String, JsonNode> item : archive.getPages().properties()) {
            JsonNode page = item.getValue();
            String permission = page.path("permission").asString("");
            if (page.get("operations").valueStream().noneMatch(code -> code.asString().equals(permission))) {
                throw new IllegalArgumentException("页面访问权限必须引用本页操作");
            }
            ObjectNode target = pages.putObject(item.getKey());
            target.put("entry", page.get("entry").asString());
            target.put("permission", permission);
            target.put("title", page.path("title").asString(item.getKey()));
            target.set("operations", page.get("operations"));
            validateMenu(page, navigation.path("directories"));
            if (!entries.add(permission) || !paths.add(item.getKey().toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalArgumentException("插件页面需要不同的路由和入口权限");
            }
            for (String field : Set.of("parent", "icon", "sort")) {
                if (page.has(field)) {
                    target.set(field, page.get(field));
                }
            }
        }
        Set<String> linked = new HashSet<>();
        pages.forEach(page -> page.get("operations").forEach(code -> linked.add(code.asString())));
        ObjectNode operations = manifest.putObject("operations");
        Set<String> codes = new HashSet<>();
        for (Map.Entry<String, JsonNode> item : archive.getOperations().properties()) {
            String name = item.getKey();
            JsonNode value = item.getValue();
            if (!pages.isEmpty() && !linked.contains(name)
                    && !value.path("transport").asString("").startsWith("public")) {
                throw new IllegalArgumentException("操作未关联任何页面：" + name);
            }
            String title = value.path("title").asString(name);
            if (title.isBlank() || title.length() > 50 || !codes.add(name.toLowerCase(java.util.Locale.ROOT))
                    || ("plugin:" + manifest.get("pluginId").asString() + ":" + name).length() > 128) {
                throw new IllegalArgumentException("插件操作标题无效或权限码存在大小写冲突");
            }
            ObjectNode operation = operations.putObject(name).put("title", title).put("showInMenu", entries.contains(name))
                    .put("path", value.get("path").asString()).put("method", value.get("method").asString());
            if (!value.has("transport")) {
                continue;
            }
            String transport = value.path("transport").asString("");
            String method = value.get("method").asString();
            // 匿名操作与后台权限分离，不能把已有的页面写入操作挂到公开入口。
            switch (transport) {
                case "publicQuery", "publicDownload" -> {
                    if (!"GET".equals(method) || !capabilities.has("plugin.public")
                            || "publicDownload".equals(transport) && !capabilities.has("files.download")
                            || linked.contains(name)) {
                        throw new IllegalArgumentException("公开操作必须是页面之外的独立 GET 接口并声明公开及下载能力");
                    }
                }
                case "upload", "optionalUpload" -> {
                    if (!Set.of("POST", "PUT", "PATCH").contains(method) || !capabilities.has("files.upload")) {
                        throw new IllegalArgumentException("附件操作须声明上传能力并使用写入接口");
                    }
                }
                default -> throw new IllegalArgumentException("不支持该插件操作的传输方式");
            }
            operation.put("transport", transport);
        }
        if (pages.isEmpty() && operations.valueStream().allMatch(operation ->
                operation.path("transport").asString("").startsWith("public"))) {
            throw new IllegalArgumentException("纯后端插件至少需要一项受保护的操作");
        }
        return manifest;
    }

    /**
     * 检查导航节点及祖先链，拒绝越界、孤立引用和目录循环。
     *
     * @param node 页面或目录
     * @param directories 插件内的全部目录
     */
    private void validateMenu(JsonNode node, JsonNode directories) {
        if (!node.path("title").isString() || node.get("title").asString().isBlank() || node.get("title").asString().length() > 64
                || node.has("icon") && (!node.path("icon").asString("").matches("[a-z][a-z0-9]*(?:-[a-z0-9]+)*")
                || node.get("icon").asString().length() > 64)
                || node.has("sort") && (!node.path("sort").isInt() || node.get("sort").asInt() < 0)) {
            throw new IllegalArgumentException("菜单标题、图标或排序无效");
        }
        Set<String> parents = new HashSet<>();
        JsonNode current = node;
        while (current.has("parent")) {
            String parent = current.path("parent").asString("");
            if (!directories.has(parent) || !parents.add(parent)) {
                throw new IllegalArgumentException("菜单上级目录不存在或包含循环引用");
            }
            current = directories.get(parent);
        }
    }
}
