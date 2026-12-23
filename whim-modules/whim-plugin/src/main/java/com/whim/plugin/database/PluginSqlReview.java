package com.whim.plugin.database;

import com.whim.core.auth.model.UserInfo;
import com.whim.core.exception.AccessDeniedException;
import com.whim.mybatisplus.permission.OperationScope;
import lombok.Getter;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 插件数据库白名单语法。拒绝连接、子查询、任意表达式和未能完整解析的语句。
 */
@Getter
final class PluginSqlReview {
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z_][a-zA-Z_0-9]*|0|1|<>|!=|>=|<=|[?=><,()*]");
    private static final Set<String> RESERVED = Set.of("id", "deleted", "create_by", "create_time", "dept_id",
            "update_by", "update_time", "delete_by", "delete_time");
    private final List<String> tokens = new ArrayList<>();
    private final List<Object> parameters = new ArrayList<>();
    private final JsonNode values;
    private final JsonNode database;
    private final String operation;
    private final UserInfo user;
    private final OperationScope scope;
    private final String publicKind;
    private final boolean files;
    private final Long attachmentInstallation;
    private final JsonNode input;
    private final Map<String, Object> changes = new LinkedHashMap<>();
    private int position;
    private int valueIndex;
    private String table;
    private String action;
    private String sql;
    private JsonNode rule;
    private Long targetId;
    private int limit = 100;
    private Long expectedVersion;

    /**
     * 将最终 SQL 解析为受支持的单表语法，再使用受信标识符和绑定值重新生成语句。
     *
     * @param request 声明式操作提交的单条映射
     * @param database 宿主已核准的表策略
     * @param operation 当前已授权操作
     * @param user 当前登录账号，公开请求为空
     * @param scope 精确操作对应的角色范围
     * @param publicKind 公开请求种类，后台调用为空
     * @param files 是否获准分发附件
     * @param input 宿主绑定的原始业务参数
     * @param attachmentInstallation 限定业务附件归属的安装版本，普通查询时为空
     */
    PluginSqlReview(JsonNode request, JsonNode database, String operation, UserInfo user,
                    OperationScope scope, String publicKind, boolean files, JsonNode input, Long attachmentInstallation) {
        this.database = database;
        this.operation = operation;
        this.user = user;
        this.scope = scope;
        this.publicKind = publicKind;
        this.files = files;
        this.attachmentInstallation = attachmentInstallation;
        this.input = input;
        values = request.path("values");
        String source = request.path("sql").asString("");
        require(values.isArray() && values.size() <= 100 && source.length() <= 8192);
        // 逐字符消费，不跳过注释、引号、限定名、变量、分号或方言扩展。
        Matcher matcher = TOKEN.matcher(source);
        for (int offset = 0; offset < source.length();) {
            if (" \t\r\n".indexOf(source.charAt(offset)) >= 0) {
                offset++;
                continue;
            }
            require(tokens.size() < 512 && matcher.region(offset, source.length()).lookingAt());
            String token = matcher.group().toLowerCase(Locale.ROOT);
            // 在读取表名或分号前给出明确的拦截原因。其余语句仍须完整通过下方白名单解析。
            if (tokens.isEmpty()) {
                switch (token) {
                    case "drop", "truncate", "alter", "create", "rename" ->
                            throw new AccessDeniedException("宿主已拦截危险操作，插件禁止建表、删表、清空表或修改表结构");
                    case "delete", "replace" ->
                            throw new AccessDeniedException("宿主已拦截物理删除或替换，插件只能按授权逻辑删除单条记录");
                }
            }
            tokens.add(token);
            offset = matcher.end();
        }
        action = next();
        sql = switch (action) {
            case "select" -> reviewSelect();
            case "insert" -> reviewInsert();
            case "update" -> reviewUpdate();
            default -> throw new AccessDeniedException("宿主已拦截未授权的数据库操作");
        };
        require(position == tokens.size() && valueIndex == values.size());
    }

    /**
     * 从操作审批中解析表，禁止切换插件或在公开请求中访问其他表。
     */
    private void bindTable() {
        table = next();
        // 当前插件的审批表集合由宿主提供，禁止借用宿主连接访问系统表和其他插件的表。
        if (!database.has(table)) {
            throw new AccessDeniedException("宿主已拦截越权访问，插件不能操作系统表或未获授权的业务表");
        }
        rule = database.path(table).path("operations").path(operation);
        if (!rule.isObject()) {
            throw new AccessDeniedException("宿主已拦截越权访问，当前操作无权使用该表");
        }
        if (publicKind != null && (!"select".equals(action) || !publicKind.equals(rule.path("public").asString("")))) {
            throw new AccessDeniedException("宿主已拦截越权访问，公开接口只能读取获准公开的数据");
        }
    }

    /**
     * 审查显式投影、计数、过滤、排序及分页，并强制添加宿主行范围。
     *
     * @return 参数化查询
     */
    private String reviewSelect() {
        boolean count = take("count");
        Set<String> columns = new LinkedHashSet<>();
        if (count) {
            expect("(");
            expect("*");
            expect(")");
            if (take("as")) {
                expect("total");
            }
        } else {
            do {
                require(columns.add(next()));
            } while (take(","));
        }
        expect("from");
        bindTable();
        require(rule.has("select"));
        columns.forEach(column -> require(allowed("select", column)));
        String projection = count ? "COUNT(*) AS total" : String.join(",", columns);
        StringBuilder result = new StringBuilder("SELECT ").append(projection).append(" FROM ").append(table);
        result.append(reviewConditions());
        if (!count && take("order")) {
            expect("by");
            StringJoiner ordering = new StringJoiner(",");
            do {
                String column = next();
                require(allowed("select", column));
                String direction = take("desc") ? " DESC" : take("asc") ? " ASC" : "";
                ordering.add(column + direction);
            } while (take(","));
            result.append(" ORDER BY ").append(ordering);
        }
        if (!count && take("limit")) {
            int first = pageNumber();
            int offset = 0;
            if (take(",")) {
                offset = first;
                limit = pageNumber();
            } else {
                limit = first;
            }
            require(limit >= 1 && limit <= 100 && offset <= 100_000);
            result.append(" LIMIT ?,?");
            parameters.add(offset);
            parameters.add(limit);
        } else if (!count) {
            // 不允许意外截断结果，额外读取一行用于识别漏传分页的查询。
            result.append(" LIMIT 101");
        }
        return result.toString();
    }

    /**
     * 只允许单行参数化新增，身份、部门和审计时间均来自宿主。
     *
     * @return 参数化新增语句
     */
    private String reviewInsert() {
        expect("into");
        bindTable();
        require(user != null && rule.has("insert") && !"sequence".equals(database.get(table).get("scope").asString()));
        expect("(");
        Set<String> columns = new LinkedHashSet<>();
        do {
            String column = next();
            require(!RESERVED.contains(column) && allowed("insert", column) && columns.add(column));
        } while (take(","));
        expect(")");
        expect("values");
        expect("(");
        for (String column : columns) {
            if (!changes.isEmpty()) {
                expect(",");
            }
            changes.put(column, parameter());
        }
        expect(")");
        String placeholders = String.join(",", Collections.nCopies(columns.size(), "?"));
        require(scope.isAll() || scope.isSelf() || user.getDeptId() != null
                && scope.getDepartmentIds().contains(user.getDeptId()));
        parameters.add(user.getUserId());
        parameters.add(user.getDeptId());
        return "INSERT INTO " + table + " (" + String.join(",", columns)
                + ",create_by,dept_id,create_time) VALUES (" + placeholders + ",?,?,CURRENT_TIMESTAMP)";
    }

    /**
     * 限制可变字段且强制按主键写入，逻辑删除仅接受框架生成的标记。
     *
     * @return 参数化单行更新语句
     */
    private String reviewUpdate() {
        bindTable();
        require(user != null);
        expect("set");
        StringJoiner assignments = new StringJoiner(",");
        if (take("deleted")) {
            require(rule.path("delete").asBoolean(false));
            expect("=");
            expect("id");
            action = "delete";
            assignments.add("deleted=id").add("delete_by=?").add("delete_time=CURRENT_TIMESTAMP");
        } else {
            do {
                String column = next();
                require(!RESERVED.contains(column) && allowed("update", column) && !changes.containsKey(column));
                expect("=");
                changes.put(column, parameter());
                assignments.add(column + "=?");
            } while (take(","));
            assignments.add("update_by=?").add("update_time=CURRENT_TIMESTAMP");
        }
        parameters.add(user.getUserId());
        String where = reviewConditions();
        if (targetId == null) {
            throw new AccessDeniedException("宿主已拦截批量写入，插件修改或逻辑删除时必须指定单条记录的主键");
        }
        return "UPDATE " + table + " SET " + assignments + where;
    }

    /**
     * 将业务条件整体括起后叠加逻辑删除和行级过滤，业务参数不能覆盖这些限制。
     *
     * @return 带绑定值的条件子句
     */
    private String reviewConditions() {
        StringBuilder where = new StringBuilder(" WHERE deleted=0");
        if (take("where")) {
            where.append(" AND (").append(predicates(0)).append(")");
        }
        // 必须先排除旧安装的附件，再排序与分页，避免最高版本不可下载时遮住有效版本。
        if (attachmentInstallation != null) {
            require("select".equals(action));
            if (files) {
                where.append(" AND EXISTS (SELECT 1 FROM plugin_attachment pa WHERE pa.installation_id=?")
                        .append(" AND pa.business_file=1 AND pa.deleted=0 AND pa.file_key=")
                        .append(table).append(".file_key)");
                parameters.add(attachmentInstallation);
            } else {
                where.append(" AND 1=0");
            }
        }
        if (publicKind != null) {
            require("role".equals(database.get(table).get("scope").asString()) && allowed("select", "status"));
            where.append(" AND status=1");
            if (allowed("select", "platform")) {
                require(input != null && input.path("platform").isString());
                where.append(" AND platform=?");
                parameters.add(input.get("platform").asString());
            }
            if (!files && database.get(table).get("operations").valueStream()
                    .anyMatch(entry -> entry.path("select").valueStream().anyMatch(field -> "file_key".equals(field.asString())))) {
                where.append(" AND file_key IS NULL");
            }
            return where.toString();
        }
        String visibility = database.get(table).get("scope").asString();
        if ("owner".equals(visibility)) {
            where.append(" AND create_by=?");
            parameters.add(user.getUserId());
        } else if ("sequence".equals(visibility)) {
            // 平台版本号是跨部门共享的单调计数，不得退回历史版本。
            if (!"select".equals(action)) {
                require("update".equals(action) && changes.size() == 1 && changes.get("last_code") instanceof Long);
                where.append(" AND last_code<?");
                parameters.add(changes.get("last_code"));
            }
        } else {
            require("role".equals(visibility));
        }
        if (!"sequence".equals(visibility) && !scope.isAll()) {
            StringJoiner range = new StringJoiner(" OR ");
            if (scope.isSelf()) {
                range.add("create_by=?");
                parameters.add(user.getUserId());
            }
            if (!scope.getDepartmentIds().isEmpty()) {
                require(scope.getDepartmentIds().size() <= 2000);
                range.add("dept_id IN (" + String.join(",", Collections.nCopies(scope.getDepartmentIds().size(), "?")) + ")");
                parameters.addAll(scope.getDepartmentIds());
            }
            require(range.length() > 0);
            where.append(" AND (").append(range).append(")");
        }
        return where.toString();
    }

    /**
     * 递归解析有限深度的括号条件，写入只允许合取且必须有主键等值约束。
     *
     * @param depth 当前括号深度
     * @return 规范化条件
     */
    private String predicates(int depth) {
        require(depth <= 8);
        StringBuilder conditions = new StringBuilder();
        do {
            if (take("(")) {
                conditions.append("(").append(predicates(depth + 1)).append(")");
                expect(")");
            } else {
                String column = next();
                require(allowed("select", column));
                String operator = next();
                conditions.append(column).append(" ").append(operator).append(" ");
                if ("deleted".equals(column)) {
                    require("=".equals(operator));
                    expect("0");
                    conditions.append("0");
                } else if ("is".equals(operator)) {
                    if (take("not")) {
                        conditions.append("NOT ");
                    }
                    expect("null");
                    conditions.append("NULL");
                } else {
                    require(Set.of("=", "<>", "!=", ">", "<", ">=", "<=", "like").contains(operator));
                    Object value = parameter();
                    require(value != null);
                    if (!"select".equals(action) && "id".equals(column)) {
                        require(targetId == null && "=".equals(operator) && value instanceof Long);
                        targetId = (Long) value;
                    }
                    if (!"select".equals(action) && ("revision".equals(column) || "version".equals(column))) {
                        require(expectedVersion == null && "=".equals(operator) && value instanceof Long);
                        expectedVersion = (Long) value;
                    }
                    conditions.append("?");
                }
            }
            if (take("and")) {
                conditions.append(" AND ");
            } else if ("select".equals(action) && take("or")) {
                conditions.append(" OR ");
            } else {
                return conditions.toString();
            }
        } while (true);
    }

    /**
     * 校验分页值，防止截断或负偏移。
     *
     * @return 当前非负分页参数
     */
    private int pageNumber() {
        expect("?");
        JsonNode number = values.path(valueIndex++);
        require(number.isIntegralNumber() && number.canConvertToInt() && number.asInt() >= 0);
        return number.asInt();
    }

    /**
     * 绑定受限标量，禁止把任意对象、数组或 SQL 片段当作表达式执行。
     *
     * @return 当前标量参数
     */
    private Object parameter() {
        expect("?");
        JsonNode value = values.path(valueIndex++);
        require(value.isNull() || value.isString() && value.asString().length() <= 8192
                || value.isIntegralNumber() && value.canConvertToLong());
        Object scalar = value.isNull() ? null : value.isString() ? value.asString() : Long.valueOf(value.asLong());
        parameters.add(scalar);
        return scalar;
    }

    /**
     * 按用途检查字段授权，包括投影、筛选及排序。
     *
     * @param usage 授权类型
     * @param column 字段名
     * @return 是否被显式授权
     */
    private boolean allowed(String usage, String column) {
        return rule.path(usage).valueStream().anyMatch(name -> column.equals(name.asString()));
    }

    /**
     * 获取下一枚语法单元。
     *
     * @return 当前语法单元
     */
    private String next() {
        require(position < tokens.size());
        return tokens.get(position++);
    }

    /**
     * 按需消费可选语法单元。
     *
     * @param token 预期内容
     * @return 是否匹配
     */
    private boolean take(String token) {
        if (position < tokens.size() && token.equals(tokens.get(position))) {
            position++;
            return true;
        }
        return false;
    }

    /**
     * 检查必需语法单元。
     *
     * @param token 预期内容
     */
    private void expect(String token) {
        require(take(token));
    }

    /**
     * 统一拒绝超出白名单的请求，避免暴露表结构或原始 SQL。
     *
     * @param valid 是否符合审批条件
     */
    private void require(boolean valid) {
        if (!valid) {
            throw new AccessDeniedException("宿主已拦截数据库请求，语句超出审批范围或包含不允许的语法");
        }
    }
}
