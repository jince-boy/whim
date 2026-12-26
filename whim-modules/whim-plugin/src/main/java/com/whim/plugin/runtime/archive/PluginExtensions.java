package com.whim.plugin.runtime.archive;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.scheduling.support.CronExpression;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 在安装、启用和联调检查时统一校验插件扩展契约。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginExtensions {
    private static final String NAME = "[a-z][a-zA-Z0-9]{0,63}";

    /**
     * 校验扩展声明并派生管理员必须明确批准的能力。
     *
     * @param source 原始归档清单
     * @param manifest 规范化清单
     * @param capabilities 展示给管理员的能力
     */
    static void validate(JsonNode source, ObjectNode manifest, ObjectNode capabilities) {
        for (String section : Set.of("settings", "dependencies", "jobs", "subscriptions", "publishes", "services")) {
            if (!source.has(section)) {
                continue;
            }
            JsonNode items = source.get(section);
            if (!items.isObject() || items.size() > 32) {
                throw new IllegalArgumentException("扩展声明必须是最多包含 32 项的对象：" + section);
            }
            for (Map.Entry<String, JsonNode> item : items.properties()) {
                String name = item.getKey();
                JsonNode spec = item.getValue();
                if (!name.matches(NAME) || !spec.isObject()) {
                    throw new IllegalArgumentException("请检查插件扩展名称和声明：" + name);
                }
                if ("dependencies".equals(section)) {
                    if (name.equals(source.get("pluginId").asString())
                            || spec.has("minVersion") && spec.has("maxVersion")
                            && Arrays.compare(PluginCompatibility.getVersion(spec, "minVersion"),
                            PluginCompatibility.getVersion(spec, "maxVersion")) > 0) {
                        throw new IllegalArgumentException("插件不能依赖自身或使用无效版本范围");
                    }
                    for (String key : Set.of("minVersion", "maxVersion")) {
                        if (spec.has(key)) {
                            PluginCompatibility.getVersion(spec, key);
                        }
                    }
                    JsonNode services = spec.path("services");
                    if (spec.has("services") && (!services.isArray() || services.size() > 32
                            || services.valueStream().anyMatch(value -> !value.asString("").matches(NAME)))) {
                        throw new IllegalArgumentException("请检查依赖服务声明");
                    }
                    continue;
                }
                if (!spec.path("title").isString() || spec.get("title").asString().isBlank()
                        || spec.get("title").asString().length() > 100) {
                    throw new IllegalArgumentException("请为扩展提供用途说明：" + name);
                }
                switch (section) {
                    case "settings" -> validateValue(spec, spec.path("default"));
                    case "jobs" -> {
                        if (!CronExpression.isValidExpression(spec.path("cron").asString(""))) {
                            throw new IllegalArgumentException("定时任务需要六段 Spring Cron 表达式：" + name);
                        }
                    }
                    case "subscriptions" -> {
                        String publisher = spec.path("pluginId").asString("");
                        if (!source.path("dependencies").has(publisher) || !spec.path("event").asString("").matches(NAME)) {
                            throw new IllegalArgumentException("订阅的发布方必须是已声明的依赖，且事件名称有效");
                        }
                    }
                    default -> {
                        // 服务和事件只需声明标识与用途。
                    }
                }
            }
            if ("settings".equals(section)) {
                getSettings(items, null);
            }
            manifest.set(section, items);
            if (!items.isEmpty()) {
                switch (section) {
                    case "jobs" -> capabilities.putObject("plugin.jobs").put("required", true)
                            .put("reason", "在无登录用户的后台按声明的时间执行任务");
                    case "subscriptions", "publishes" -> capabilities.putObject("plugin.events").put("required", true)
                            .put("reason", "与声明的插件交换业务事件，事件在事务提交后分发");
                    case "services", "dependencies" -> capabilities.putObject("plugin.services").put("required", true)
                            .put("reason", "允许按声明的版本和服务名称调用或提供插件间服务");
                    default -> {
                        // 读取本插件独有的非敏感配置不授予额外服务。
                    }
                }
            }
        }
    }

    /**
     * 对完整配置执行键、类型和大小校验，默认值也通过同一校验。
     *
     * @param schema 配置声明
     * @param values 已保存或提交的值，空时读取默认值
     * @return 经校验的配置
     */
    public static ObjectNode getSettings(JsonNode schema, JsonNode values) {
        if (!schema.isObject() || values != null && (!values.isObject()
                || !new HashSet<>(schema.propertyNames()).equals(new HashSet<>(values.propertyNames())))) {
            throw new IllegalArgumentException("配置项与该插件版本声明不一致");
        }
        ObjectNode result = ((ObjectNode) schema).deepCopy();
        for (Map.Entry<String, JsonNode> item : schema.properties()) {
            JsonNode value = values == null ? item.getValue().path("default") : values.get(item.getKey());
            validateValue(item.getValue(), value);
            result.set(item.getKey(), value);
        }
        if (result.toString().getBytes(StandardCharsets.UTF_8).length > 32768) {
            throw new IllegalArgumentException("插件配置不能超过 32 KiB");
        }
        return result;
    }

    /**
     * 仅开放可在后台表单中完整编辑和校验的基础值。
     *
     * @param spec 单项声明
     * @param value 配置值
     */
    private static void validateValue(JsonNode spec, JsonNode value) {
        boolean valid = switch (spec.path("type").asString("")) {
            case "boolean" -> value.isBoolean();
            case "integer" -> value.isInt();
            case "string" -> value.isString() && value.asString().length() <= 1024;
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("插件配置类型或默认值不符合声明：" + spec.path("title").asString(""));
        }
    }
}
