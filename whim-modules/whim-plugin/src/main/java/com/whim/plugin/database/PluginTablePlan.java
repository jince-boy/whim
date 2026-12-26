package com.whim.plugin.database;

import com.whim.plugin.runtime.archive.JavaPluginPackage;
import lombok.Getter;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.alter.Alter;
import net.sf.jsqlparser.statement.alter.AlterExpression;
import net.sf.jsqlparser.statement.alter.AlterOperation;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import net.sf.jsqlparser.statement.create.table.CreateTable;
import net.sf.jsqlparser.statement.create.table.ForeignKeyIndex;
import net.sf.jsqlparser.statement.create.table.Index;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.Values;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 将插件声明的逻辑表映射到本次安装的物理表，只允许为明确建表的对象申请权限。
 */
@Getter
final class PluginTablePlan {
    private final List<CreateIndex> uniqueIndexes = new ArrayList<>();
    private final Set<String> tables = new LinkedHashSet<>();
    private final Set<String> previousTables = new LinkedHashSet<>();
    private final Map<Integer, List<String>> statements = new java.util.LinkedHashMap<>();

    /**
     * 按版本编译迁移，保留完整表归属，交由独立迁移历史决定待执行脚本。
     *
     * @param archive 已复核的插件包
     * @param scripts 按版本排序的迁移路径
     * @param previousVersion 当前数据版本
     * @param prefix 宿主生成的表前缀
     */
    PluginTablePlan(JavaPluginPackage archive, Map<Integer, String> scripts, int previousVersion, String prefix) {
        for (Map.Entry<Integer, String> script : scripts.entrySet()) {
            boolean existing = script.getKey() <= previousVersion;
            String sql = new String(archive.getResources().get(script.getValue()), StandardCharsets.UTF_8);
            try {
                for (Statement statement : CCJSqlParserUtil.parseStatements(sql)) {
                    // 只改语法树中的表标识符，避免误改字段、字符串、索引和注释中的同名文本。
                    if (statement instanceof CreateTable create && create.getSelect() == null && create.getLikeTable() == null
                            && (create.getCreateOptionsStrings() == null || create.getCreateOptionsStrings().isEmpty())
                            && (create.getTableOptionsStrings() == null || create.getTableOptionsStrings().isEmpty())) {
                        String name = bind(create.getTable(), prefix, true);
                        if (existing) {
                            previousTables.add(name);
                        }
                        if (create.getIndexes() != null) {
                            for (Index index : create.getIndexes()) {
                                if (index instanceof ForeignKeyIndex foreignKey) {
                                    bind(foreignKey.getTable(), prefix, false);
                                }
                            }
                        }
                    } else if (statement instanceof CreateIndex index) {
                        String table = bind(index.getTable(), prefix, false);
                        if (!existing && previousTables.contains(table) && "UNIQUE".equalsIgnoreCase(index.getIndex().getType())) {
                            // 只预检普通完整字段。前缀、表达式及排序扩展无法用相同的等值语义核对。
                            if (index.getIndex().getColumns() == null || index.getIndex().getColumns().isEmpty()
                                    || index.getIndex().getColumns().stream().anyMatch(column ->
                                    !column.getColumnName().matches("[a-z][a-z0-9_]{0,63}")
                                            || column.getParams() != null && !column.getParams().isEmpty())) {
                                throw new IllegalArgumentException("在线升级仅允许在普通完整字段上创建唯一索引");
                            }
                            uniqueIndexes.add(index);
                        }
                    } else if (statement instanceof Insert insert && insert.getSelect() instanceof Values) {
                        bind(insert.getTable(), prefix, false);
                    } else if (statement instanceof Alter alter && alter.getAlterExpressions().stream()
                            .allMatch(expression -> expression.getOperation() == AlterOperation.ADD)) {
                        String table = bind(alter.getTable(), prefix, false);
                        if (!existing && previousTables.contains(table)) {
                            validateAddition(alter);
                        }
                    } else {
                        throw new IllegalArgumentException("同库插件仅支持普通建表、建索引、追加字段和插入初始值");
                    }
                    statements.computeIfAbsent(script.getKey(), ignored -> new ArrayList<>()).add(statement.toString());
                }
            } catch (JSQLParserException exception) {
                throw new IllegalArgumentException("无法解析插件迁移脚本，请检查同库迁移语法和表名");
            }
        }
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("插件申请了数据库权限，请在迁移脚本中声明业务表");
        }
    }

    /**
     * 升级期间只允许旧版写入时可省略的普通新列，禁止借 ADD 引入未核对的约束。
     *
     * @param alter 已绑定原有业务表的变更
     */
    private void validateAddition(Alter alter) {
        for (AlterExpression expression : alter.getAlterExpressions()) {
            if (expression.getColDataTypeList() == null || expression.getColDataTypeList().isEmpty()
                    || expression.getIndex() != null || expression.getConstraintName() != null) {
                throw new IllegalArgumentException("在线升级只能追加普通字段，唯一约束请单独声明 CREATE UNIQUE INDEX");
            }
            for (AlterExpression.ColumnDataType column : expression.getColDataTypeList()) {
                if (column.getColumnSpecs() == null) {
                    continue;
                }
                List<String> specs = column.getColumnSpecs().stream().map(value -> value.toUpperCase(Locale.ROOT)).toList();
                int defaultIndex = specs.indexOf("DEFAULT");
                if (specs.stream().anyMatch(Set.of("PRIMARY", "UNIQUE", "CHECK", "REFERENCES", "AUTO_INCREMENT")::contains)
                        || specs.contains("NOT") && (defaultIndex < 0 || defaultIndex + 1 >= specs.size()
                        || "NULL".equals(specs.get(defaultIndex + 1)))) {
                    throw new IllegalArgumentException("升级新增字段必须允许旧版本省略写入，非空字段需提供有效默认值");
                }
            }
        }
    }

    /**
     * 校验本插件内的表引用，返回授权所需的逻辑名称。
     *
     * @param table 待绑定表
     * @param prefix 宿主生成的表前缀
     * @param creating 是否正在声明新表
     * @return 不含前缀的逻辑表名
     */
    private String bind(Table table, String prefix, boolean creating) {
        String name = table.getUnquotedName();
        if ("whim_history".equals(name) || !table.getName().equals(table.getFullyQualifiedName()) || !name.matches("[a-z][a-z0-9_]{0,40}")
                || (creating ? !tables.add(name) : !tables.contains(name)) || tables.size() > 64) {
            throw new IllegalArgumentException("同库插件最多声明 64 张表，表名应为小写字母开头的 1 至 41 位小写字母、数字或下划线，且仅能引用已声明的表");
        }
        table.setName(prefix + name);
        return name;
    }
}
