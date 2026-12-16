package com.whim.plugin.database;

import com.whim.core.exception.AccessDeniedException;
import com.whim.plugin.config.PluginRuntimeProperties;
import com.whim.plugin.support.PluginHttpGateway;
import com.whim.plugin.support.PluginPackageReader;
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
    private static final Set<String> HOST_TABLES = Set.of("plugin_workspace", "plugin_document", "plugin_package_part", "plugin_attachment");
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
        PluginPackageReader.validatePolicy(manifest);
        JsonNode capabilities = manifest.path("capabilities");
        JsonNode database = manifest.path("database");
        JsonNode operations = manifest.get("operations");
        Set<String> used = new HashSet<>();
        int pages = 0;
        if (manifest.has("database") != capabilities.has("plugin.storage")
                || database.propertyNames().stream().anyMatch(HOST_TABLES::contains)) {
            throw new IllegalArgumentException("数据库申请与存储能力不一致或涉及宿主内部表");
        }
        for (JsonNode table : database.valueStream().toList()) {
            if (table.path("operations").propertyNames().stream()
                    .anyMatch(code -> !"plugin.storage".equals(operations.path(code).path("action").asString("")))) {
                throw new IllegalArgumentException("数据库申请引用了未声明的存储操作");
            }
        }
        for (Map.Entry<String, JsonNode> entry : operations.properties()) {
            JsonNode operation = entry.getValue();
            String action = operation.get("action").asString();
            boolean page = "page".equals(action) || operation.has("view");
            boolean storage = "plugin.storage".equals(action);
            boolean upload = operation.path("acceptFile").asBoolean(false);
            JsonNode fields = operation.path("fields");
            if (page != operation.path("showInMenu").asBoolean(false) || storage != operation.has("statements")
                    || !storage && (operation.has("public") || operation.has("acceptFile"))
                    || manifest.get("pluginId").asString().length() + entry.getKey().length() > 120
                    || fields.propertyNames().stream().anyMatch(key -> Set.of("constructor", "prototype", "then").contains(key))) {
                throw new IllegalArgumentException("页面、操作参数或数据能力声明不正确");
            }
            if (operation.has("view") && (!storage || operation.has("public") || upload
                    || !fields.path(operation.get("view").get("groupBy").asString()).path("options")
                        .has(operation.get("view").get("initialGroup").asString()))
                    || operation.has("optionalFile") && !upload
                    || !storage && (operation.has("output") || operation.has("intent") || operation.has("requiresDownload")
                        || operation.has("requiresUpload") || operation.has("statuses"))) {
                throw new IllegalArgumentException("列表或操作声明与宿主能力不匹配");
            }
            if (page) {
                pages++;
            }
            if (!"page".equals(action)) {
                used.add(action);
            }
            if (action.startsWith("network.get.")) {
                PluginHttpGateway.validateUrl(capabilities.path(action).path("url").asString(""));
            }
            if (fields.size() > 0 && !storage && !"employee.summary.read".equals(action) && !"organization.read".equals(action)
                    || "employee.summary.read".equals(action) && (fields.size() != 1
                        || !"ids".equals(fields.path("ids").path("type").asString(""))
                        || !fields.path("ids").path("required").asBoolean(false))
                    || "organization.read".equals(action) && (fields.propertyNames().stream()
                        .anyMatch(key -> !Set.of("name", "status").contains(key))
                        || fields.has("name") && !"text".equals(fields.path("name").path("type").asString(""))
                        || fields.has("status") && !"integer".equals(fields.path("status").path("type").asString("")))) {
                throw new IllegalArgumentException("宿主操作不支持所声明的字段");
            }
            if (!storage) {
                continue;
            }
            // 只能引用当前输入与本次已完成的固定查询。模板不可通过结果拼接表名、字段名或 SQL。
            Set<String> names = new HashSet<>();
            for (JsonNode statement : operation.get("statements")) {
                for (JsonNode parameter : statement.get("parameters")) {
                    validateBindings(parameter, fields, names, upload);
                }
                validateBindings(statement.path("when"), fields, names, upload);
                if (statement.has("as") && !names.add(statement.get("as").asString())) {
                    throw new IllegalArgumentException("同一操作的查询名称不能重复");
                }
                validateBindings(statement.path("assert"), fields, names, upload);
            }
            for (JsonNode output : operation.path("output").valueStream().toList()) {
                if (output.has("download")) {
                    JsonNode target = operations.path(output.get("download").asString());
                    if (!"query".equals(operation.path("public").asString(""))
                            || !"download".equals(target.path("public").asString(""))
                            || !operation.path("requiresDownload").asBoolean(false)) {
                        throw new IllegalArgumentException("下载地址只能引用已授权的公开下载操作");
                    }
                }
                validateBindings(output.has("compare") ? output.get("compare")
                        : output.has("download") ? output.get("when") : output, fields, names, upload);
            }
            if (upload || operation.path("requiresUpload").asBoolean(false)) {
                used.add("files.upload");
            }
            if (operation.path("requiresDownload").asBoolean(false)) {
                used.add("files.download");
            }
            if (operation.has("public")) {
                used.add("plugin.public");
                if ("download".equals(operation.get("public").asString())) {
                    used.add("files.download");
                }
                if (upload || database.valueStream().noneMatch(table -> operation.get("public").equals(
                        table.path("operations").path(entry.getKey()).path("public")))) {
                    throw new IllegalArgumentException("公开操作必须匹配宿主批准的只读范围");
                }
            }
        }
        if (pages != 1 || !used.equals(Set.copyOf(capabilities.propertyNames()))) {
            throw new IllegalArgumentException("须声明唯一的工作区页面，并逐项申请操作所需的能力");
        }
    }
    /**
     * 校验值引用，比较条件的中间项由清单规范限定为固定操作符。
     *
     * @param binding 单个操作数或经清单结构校验的三元比较条件
     * @param fields 当前操作的字段
     * @param names 已命名的查询结果
     * @param upload 是否允许上传
     */
    private void validateBindings(JsonNode binding, JsonNode fields, Set<String> names, boolean upload) {
        if (binding.isArray()) {
            // 比较符只允许出现在条件的第二位，不能作为未声明的参数名使用。
            validateBindings(binding.get(0), fields, names, upload);
            validateBindings(binding.get(2), fields, names, upload);
            return;
        }
        if (!binding.isString()) {
            return;
        }
        String key = binding.asString();
        if (key.startsWith("$") && names.contains(key.substring(1).split("\\.", 2)[0])
                || key.startsWith("~") && fields.has(key.substring(1))
                || fields.has(key) || upload && Set.of("_fileKey", "_fileName").contains(key)
                || "_offset".equals(key) && fields.has("pageNum") && fields.has("pageSize")
                || "_nextRevision".equals(key) && fields.has("revision")
                || "_now".equals(key)) {
            return;
        }
        throw new IllegalArgumentException("数据库模板引用了未声明的字段或结果");
    }
}
