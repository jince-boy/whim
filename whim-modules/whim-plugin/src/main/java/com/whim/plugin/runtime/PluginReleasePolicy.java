package com.whim.plugin.runtime;

import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.config.PluginRuntimeProperties.JavaGrant;
import com.whim.plugin.model.entity.InstalledPlugin;
import com.whim.plugin.sdk.HostServiceCatalog;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 校验 Java 插件的能力声明，按管理员确认的权限构建运行授权。
 */
@Service
@RequiredArgsConstructor
public class PluginReleasePolicy {
    private static final String DATABASE_REASON = "启用时执行本版本的表结构迁移，运行期间可读写该插件的专属业务表";
    private static final String FRONTEND_REASON = "在隔离工作区显示插件页面，可处理输入内容、所选文件和已授权操作的结果";
    private final PluginRuntimeProperties properties;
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
        available.add("plugin.database");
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
        if (capabilities.size() > 32) {
            throw new IllegalArgumentException("插件申请的能力超过上限");
        }
        ObjectNode pages = manifest.putObject("pages");
        String entry = null;
        for (Map.Entry<String, JsonNode> item : archive.getPages().properties()) {
            JsonNode page = item.getValue();
            String permission = page.path("permission").asString(page.get("operations").get(0).asString());
            if (page.get("operations").valueStream().noneMatch(code -> code.asString().equals(permission))) {
                throw new IllegalArgumentException("页面访问权限必须引用本页操作");
            }
            if (entry == null) {
                entry = permission;
            }
            ObjectNode target = pages.putObject(item.getKey());
            target.put("entry", page.get("entry").asString());
            target.put("permission", permission);
            target.put("title", page.path("title").asString(item.getKey()));
            target.set("operations", page.get("operations"));
        }
        ObjectNode operations = manifest.putObject("operations");
        if (entry == null) {
            // 仅后端的插件也需要一个可分配的入口权限。
            entry = archive.getOperations().propertyNames().iterator().next();
        }
        Set<String> codes = new HashSet<>();
        for (Map.Entry<String, JsonNode> item : archive.getOperations().properties()) {
            String name = item.getKey();
            JsonNode value = item.getValue();
            String title = value.path("title").asString(name);
            if (title.isBlank() || title.length() > 50 || !codes.add(name.toLowerCase(java.util.Locale.ROOT))
                    || ("plugin:" + manifest.get("pluginId").asString() + ":" + name).length() > 128) {
                throw new IllegalArgumentException("插件操作标题无效或权限码存在大小写冲突");
            }
            ObjectNode operation = operations.putObject(name).put("title", title).put("showInMenu", name.equals(entry))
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
                            || pages.isEmpty() || pages.valueStream().anyMatch(page -> page.get("operations")
                            .valueStream().anyMatch(code -> name.equals(code.asString())))) {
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
        return manifest;
    }

    /**
     * 兼容旧版宿主写入的能力说明，其他清单字段仍须完整匹配原包。
     *
     * @param plugin 已安装的 Java 插件
     * @return 可用于展示和验包的安装清单
     */
    public JsonNode getInstalledManifest(InstalledPlugin plugin) {
        JsonNode manifest = mapper.readTree(plugin.getManifest());
        JsonNode frontend = manifest.path("capabilities").path("plugin.frontend");
        if (frontend instanceof ObjectNode capability
                && "页面脚本与后台共享文档和登录环境，可读取页面和浏览器存储，并以登录用户身份发起请求".equals(capability.path("reason").asString(""))) {
            capability.put("reason", FRONTEND_REASON);
        }
        JsonNode database = manifest.path("capabilities").path("plugin.database");
        if (!manifest.path("migrations").isEmpty() && database instanceof ObjectNode capability
                && "读写本插件的独立数据库并执行已审查的结构迁移".equals(capability.path("reason").asString(""))) {
            capability.put("reason", DATABASE_REASON);
        }
        return manifest;
    }

    /**
     * 只授予已确认的服务能力，按需读取已有独立库连接。同库表由启用流程分配。
     *
     * @param digest 归档摘要
     * @param selected 管理员本次批准的能力
     * @return 受限运行资源
     */
    public JavaGrant getGrant(String digest, Set<String> selected) {
        JavaGrant result = new JavaGrant();
        Set<String> services = new HashSet<>(selected);
        // 原生页面许可不属于 Java 子进程可调用的宿主服务。
        services.remove("plugin.frontend");
        boolean database = services.remove("plugin.database");
        result.setServices(Set.copyOf(services));
        if (!database) {
            return result;
        }
        JavaGrant configured = properties.getJavaGrants().get(digest);
        if (properties.getGrantDirectory() != null && !properties.getGrantDirectory().isBlank()) {
            // 目录只用于兼容已有的独立库。缺少文件时不回退到另一份连接配置。
            Path file = Path.of(properties.getGrantDirectory()).resolve(digest + ".json");
            try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = input.readNBytes(65537);
                if (bytes.length > 65536) {
                    throw new IllegalArgumentException("插件授权文件过大");
                }
                configured = mapper.readValue(bytes, JavaGrant.class);
            } catch (NoSuchFileException exception) {
                return result;
            } catch (IOException | RuntimeException exception) {
                throw new AccessDeniedException("插件独立库配置无法读取，请检查配置文件");
            }
        }
        if (configured != null && configured.getDatabase() != null) {
            if (configured.getDatabase().getTablePrefix() != null) {
                throw new AccessDeniedException("插件表前缀只允许由宿主分配");
            }
            result.setDatabase(configured.getDatabase());
            result.setMigrationUsername(configured.getMigrationUsername());
            result.setMigrationPassword(configured.getMigrationPassword());
        }
        return result;
    }
}
