package com.whim.plugin.database;

import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.config.PluginRuntimeProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 校验宿主独立部署的数据库授权，清单不能自行声明表归属和公开访问权限。
 */
@Component
@EnableConfigurationProperties(PluginRuntimeProperties.class)
public final class PluginDatabasePolicy {
    private static final Set<String> HOST_TABLES = Set.of("plugin_workspace", "plugin_document", "plugin_package_part");
    private final JsonNode approved;

    /**
     * 从宿主类路径加载审批结果，拒绝同一张表被不同插件认领。
     *
     * @param mapper 宿主 JSON 映射器
     * @throws IOException 审批文件缺失或不可读
     */
    public PluginDatabasePolicy(JsonMapper mapper) throws IOException {
        try (InputStream input = new ClassPathResource("whim/plugin-database-policy.json").getInputStream()) {
            approved = mapper.readTree(input);
        }
        if (approved == null || !approved.isObject()) {
            throw new IllegalStateException("宿主插件数据库审批文件格式无效");
        }
        Set<String> tables = new HashSet<>();
        for (JsonNode plugin : approved.valueStream().toList()) {
            if (!plugin.isObject() || plugin.isEmpty()) {
                throw new IllegalStateException("插件数据库审批必须指定业务表");
            }
            for (String name : plugin.propertyNames()) {
                // 即使审批文件填写错误，系统表和宿主管理插件的内部表也不能授权给插件。
                if (!name.matches("plugin_[a-z0-9_]{1,57}") || !tables.add(name) || HOST_TABLES.contains(name)) {
                    throw new IllegalStateException("插件表授权重复或包含宿主保留表");
                }
            }
        }
    }

    /**
     * 获取宿主登记的表和操作权限，执行时禁止用插件提供的清单代替授权来源。
     *
     * @param manifest 申请数据库能力的插件清单
     * @return 当前插件的宿主审批规则
     */
    JsonNode getApprovedDatabase(JsonNode manifest) {
        JsonNode database = approved.get(manifest.path("pluginId").asString(""));
        // 授权和实际调用均逐项比对。即使标识已登记，新版本也不能扩大表、字段或操作范围。
        if (database == null || !database.equals(manifest.path("database"))) {
            throw new AccessDeniedException("此版本的数据库访问范围尚未获宿主批准，请核对申请的表、字段和操作");
        }
        return database;
    }

    /**
     * 校验清单内部的能力和操作引用，保存安装包不代表批准其数据库申请。
     *
     * @param manifest 安装清单
     */
    public void validateManifest(JsonNode manifest) {
        JsonNode capabilities = manifest.path("capabilities");
        JsonNode database = manifest.path("database");
        JsonNode operations = manifest.path("operations");
        if (manifest.has("runtime") || manifest.has("migrationDirectory")
                || manifest.path("supportedApiVersions").valueStream().noneMatch(version -> version.asInt() == 3)
                || manifest.has("database") != capabilities.has("plugin.storage")) {
            throw new IllegalArgumentException("需要 API 3 清单，数据库申请与存储能力声明必须一致");
        }
        if (manifest.has("database") && database.propertyNames().stream().anyMatch(HOST_TABLES::contains)) {
            throw new IllegalArgumentException("插件不能申请访问宿主内部表");
        }
        for (JsonNode table : database.valueStream().toList()) {
            if (table.path("operations").propertyNames().stream().anyMatch(code -> !operations.has(code))) {
                throw new IllegalArgumentException("数据库申请引用了未声明的插件操作");
            }
        }
        for (Map.Entry<String, JsonNode> entry : operations.properties()) {
            JsonNode operation = entry.getValue();
            if (operation.path("acceptFile").asBoolean(false) && (!capabilities.has("plugin.files")
                    || !manifest.has("database") || operation.has("public"))) {
                throw new IllegalArgumentException("附件上传必须绑定已申请数据库和附件能力的后台操作");
            }
            if (operation.has("public") && (!capabilities.has("plugin.public") || database.valueStream()
                    .noneMatch(table -> operation.get("public").equals(table.path("operations")
                            .path(entry.getKey()).path("public"))))) {
                throw new IllegalArgumentException("公开操作必须声明公开能力和对应的数据库读取范围");
            }
        }
    }
}
