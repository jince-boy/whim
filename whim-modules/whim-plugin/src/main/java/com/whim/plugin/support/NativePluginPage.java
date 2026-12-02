package com.whim.plugin.support;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/02
 * @description 在启用前校验原生插件页面的组件参数和操作引用。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class NativePluginPage {
    private static final Schema SCHEMA = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7)
            .getSchema(SchemaLocation.of("classpath:META-INF/whim/plugin-page-v1.schema.json"));
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /**
     * 检查页面格式、菜单入口、表单字段和声明过的操作。
     *
     * @param source 包内 JSON 页面文本
     * @param manifest 已通过 SDK 校验的插件清单
     */
    public static void validatePage(String source, JsonNode manifest) {
        JsonNode page;
        try {
            page = JSON.readTree(source);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("原生页面 JSON 格式错误", exception);
        }
        if (page == null || !page.isObject() || !SCHEMA.validate(page,
                context -> context.executionConfig(config -> config.locale(Locale.SIMPLIFIED_CHINESE))).isEmpty()) {
            throw new IllegalArgumentException("原生页面不符合 whim.table.v1 规范");
        }
        JsonNode declared = manifest.get("operations");
        if (!declared.path(page.get("list").asString()).path("showInMenu").asBoolean(false)) {
            throw new IllegalArgumentException("原生列表必须绑定清单中的菜单操作");
        }
        Set<String> calls = new HashSet<>();
        if (page.has("create")) {
            calls.add(page.get("create").get("operation").asString());
        }
        for (JsonNode action : page.get("actions")) {
            calls.add(action.get("operation").asString());
        }
        for (JsonNode link : page.path("publicLinks")) {
            calls.add(link.get("operation").asString());
        }
        if (calls.stream().anyMatch(operation -> !declared.has(operation))) {
            throw new IllegalArgumentException("原生页面引用了清单之外的操作");
        }
        Set<String> fields = new HashSet<>();
        for (JsonNode field : page.path("fields")) {
            String key = field.get("key").asString();
            if (!fields.add(key) || ("select".equals(field.get("kind").asString()) && !field.has("options"))) {
                throw new IllegalArgumentException("表单字段重复或选择框缺少选项");
            }
        }
        if (fields.isEmpty() && (page.has("create") || page.get("actions").valueStream()
                .anyMatch(action -> "edit".equals(action.get("kind").asString())))) {
            throw new IllegalArgumentException("新增和编辑操作需要定义表单字段");
        }
    }
}
