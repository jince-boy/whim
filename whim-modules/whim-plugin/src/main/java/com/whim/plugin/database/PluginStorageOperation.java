package com.whim.plugin.database;

import com.whim.core.exception.AccessDeniedException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 在单次宿主事务中绑定固定模板、核对业务条件并投影结果。没有脚本、反射或循环指令。
 */
@RequiredArgsConstructor
public final class PluginStorageOperation {
    // 保持数据库整数精度，数据行返回浏览器之前再将主键转换为字符串。
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final PluginDatabaseSession session;
    private final String pluginId;
    private final JsonNode operation;
    private final JsonNode input;
    private final Map<String, JsonNode> results = new HashMap<>();
    private Map<String, String> upload = Map.of();

    /**
     * 执行已获宿主摘要审批的操作，任何断言失败均回滚本次写入和附件。
     *
     * @param file 经过本次操作授权的附件
     * @return 由清单选定的输出字段或最后一步结果
     */
    public JsonNode execute(MultipartFile file) {
        if (file != null) {
            String name = file.getOriginalFilename();
            for (Map.Entry<String, JsonNode> entry : operation.path("fields").properties()) {
                JsonNode extensions = entry.getValue().path("extensions");
                if (extensions.isObject()) {
                    JsonNode allowed = extensions.path(input.path(entry.getKey()).asString(""));
                    int dot = name == null ? -1 : name.lastIndexOf('.');
                    if (dot < 1 || allowed.valueStream().noneMatch(item ->
                            item.asString().equals(name.substring(dot).toLowerCase(Locale.ROOT)))) {
                        throw new IllegalArgumentException("附件扩展名与当前选项不匹配");
                    }
                }
            }
            upload = session.addUpload(file);
        }
        JsonNode result = JSON.nullNode();
        for (JsonNode statement : operation.get("statements")) {
            if (statement.has("when") && !compare(statement.get("when"))) {
                continue;
            }
            ObjectNode query = JSON.createObjectNode();
            query.set("sql", statement.get("sql"));
            query.put("requireAttachment", statement.path("requireAttachment").asBoolean(false));
            ArrayNode values = query.putArray("values");
            for (JsonNode parameter : statement.get("parameters")) {
                values.add(resolve(parameter));
            }
            result = JSON.valueToTree(session.executeStatement(query));
            if (statement.has("as")) {
                results.put(statement.get("as").asString(), result);
            }
            if (statement.has("assert") && !compare(statement.get("assert"))) {
                throw new IllegalArgumentException(statement.path("failure").asString("操作条件不满足"));
            }
        }
        if ("download".equals(operation.path("public").asString(""))) {
            if (!result.isArray() || result.isEmpty()) {
                return JSON.nullNode();
            }
            // 返回前由会话再次核对文件键和名称都来自此次可见的发布记录。
            JsonNode row = result.get(0);
            return JSON.createObjectNode().set("fileKey", row.path("file_key")).set("fileName", row.path("file_name"));
        }
        if (!operation.has("output")) {
            return result;
        }
        ObjectNode response = JSON.createObjectNode();
        for (Map.Entry<String, JsonNode> item : operation.get("output").properties()) {
            JsonNode rule = item.getValue();
            if (rule.has("compare")) {
                response.put(item.getKey(), compare(rule.get("compare")));
            } else if (rule.has("download")) {
                // 只生成宿主相对下载地址，不接受清单或数据库中的外部 URL。
                String platform = input.path("platform").asString("");
                if (!platform.matches("[A-Za-z0-9]{1,32}")) {
                    throw new IllegalArgumentException("下载平台标识无效");
                }
                response.put(item.getKey(), compare(rule.get("when")) ? "download?pluginId=" + pluginId
                        + "&operation=" + rule.get("download").asString() + "&platform=" + platform : null);
            } else {
                JsonNode value = resolve(rule);
                if (value.isArray()) {
                    for (JsonNode row : value) {
                        if (row instanceof ObjectNode object && row.path("id").isIntegralNumber()) {
                            object.put("id", row.get("id").asString());
                        }
                    }
                }
                // 汇总结果中的记录标识也要避免浏览器按双精度数字舍入。
                if (value.isIntegralNumber() && rule.isString() && rule.asString().endsWith(".id")) {
                    response.put(item.getKey(), value.asString());
                } else {
                    response.set(item.getKey(), value);
                }
            }
        }
        return response;
    }

    /**
     * 读取输入、前序结果的首行字段或有限的宿主派生值。值永远不能更改模板文本。
     *
     * @param operand 已验证来源的标量或引用
     * @return 绑定值，空查询的字段为 JSON 空值
     */
    private JsonNode resolve(JsonNode operand) {
        if (!operand.isString()) {
            return operand;
        }
        String key = operand.asString();
        if (key.startsWith("$")) {
            String[] path = key.substring(1).split("\\.", 2);
            JsonNode result = results.get(path[0]);
            if (result == null) {
                throw new AccessDeniedException("引用的操作结果未生成");
            }
            if (path.length == 1) {
                return result;
            }
            JsonNode row = result.isArray() ? result.path(0) : result;
            return row.has(path[1]) ? row.get(path[1]) : JSON.nullNode();
        }
        if (key.startsWith("~")) {
            String text = input.path(key.substring(1)).asString("");
            return JSON.valueToTree("%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return switch (key) {
            case "_fileKey", "_fileName" -> JSON.valueToTree(upload.get(key));
            case "_now" -> JSON.valueToTree(LocalDateTime.now(ZoneOffset.UTC).format(TIME));
            case "_nextRevision" -> JSON.valueToTree(Math.incrementExact(input.get("revision").asLong()));
            case "_offset" -> {
                long page = input.path("pageNum").asLong(0);
                long size = input.path("pageSize").asLong(0);
                if (page < 1 || page > 100001 || size < 1 || size > 100 || (page - 1) * size > 100000) {
                    throw new IllegalArgumentException("插件分页范围无效");
                }
                yield JSON.valueToTree((page - 1) * size);
            }
            default -> input.has(key) ? input.get(key) : JSON.nullNode();
        };
    }

    /**
     * 精确比较标量。空值只参加相等判断，缺少记录时不触发数值条件。
     *
     * @param comparison 左值、运算符及右值
     * @return 条件是否成立
     */
    private boolean compare(JsonNode comparison) {
        JsonNode left = resolve(comparison.get(0));
        JsonNode right = resolve(comparison.get(2));
        String operator = comparison.get(1).asString();
        boolean numeric = left.isIntegralNumber() && right.isIntegralNumber();
        if ("eq".equals(operator) || "ne".equals(operator)) {
            boolean equal = numeric ? left.bigIntegerValue().equals(right.bigIntegerValue()) : Objects.equals(left, right);
            return "eq".equals(operator) == equal;
        }
        if (!numeric) {
            return false;
        }
        int order = left.bigIntegerValue().compareTo(right.bigIntegerValue());
        return switch (operator) {
            case "lt" -> order < 0;
            case "le" -> order <= 0;
            case "gt" -> order > 0;
            case "ge" -> order >= 0;
            default -> throw new IllegalArgumentException("不支持的比较条件");
        };
    }
}
