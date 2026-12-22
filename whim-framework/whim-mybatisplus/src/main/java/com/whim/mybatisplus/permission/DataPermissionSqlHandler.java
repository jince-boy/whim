package com.whim.mybatisplus.permission;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.whim.core.exception.DataAccessDeniedException;
import com.whim.mybatisplus.annotation.DataPermissionTable;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author Jince
 * @date 2026/09/30
 * @description 按真实 SQL 别名追加部门或归属人条件，嵌套权限范围取交集。
 */
@NoArgsConstructor(force = true)
@RequiredArgsConstructor
public class DataPermissionSqlHandler implements MultiDataPermissionHandler {
    private final String tablePrefix;

    /**
     * 根据逻辑表匹配授权，使用物理表名或实际别名生成过滤条件。
     *
     * @param table 当前 SQL 表
     * @param where 已有查询条件
     * @param mappedStatementId 映射语句标识
     * @return 需要追加的权限条件
     */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (!DataPermissionContext.active()) {
            return null;
        }
        String alias = table.getAlias() == null ? table.getName() : table.getAlias().getName();
        String logicalName = unquote(table.getName());
        // 仅在当前插件的处理器中还原表名，防止分配前缀后跳过部门和本人权限。
        if (tablePrefix != null && logicalName.regionMatches(true, 0, tablePrefix, 0, tablePrefix.length())) {
            logicalName = logicalName.substring(tablePrefix.length());
        }
        List<String> constraints = new ArrayList<>();
        for (DataPermissionContext.Frame frame : DataPermissionContext.FRAMES.get()) {
            for (DataPermissionTable mapping : frame.getTables()) {
                if (!mapping.name().equalsIgnoreCase(logicalName)
                        || (!mapping.alias().isEmpty() && !mapping.alias().equalsIgnoreCase(unquote(alias)))) {
                    continue;
                }
                if (frame.isAll()) {
                    continue;
                }
                List<String> branches = new ArrayList<>();
                if (!mapping.departmentColumn().isEmpty() && !frame.getDepartmentIds().isEmpty()) {
                    String ids = frame.getDepartmentIds().stream().map(String::valueOf)
                            .collect(Collectors.joining(","));
                    branches.add(alias + "." + mapping.departmentColumn() + " IN (" + ids + ")");
                }
                if (frame.isSelf() && !mapping.userColumn().isEmpty()) {
                    branches.add(alias + "." + mapping.userColumn() + " = " + frame.getUserId());
                }
                constraints.add(branches.isEmpty() ? "(1 = 0)" : "(" + String.join(" OR ", branches) + ")");
            }
        }
        if (constraints.isEmpty()) {
            return null;
        }
        try {
            return CCJSqlParserUtil.parseCondExpression(String.join(" AND ", constraints));
        } catch (Exception exception) {
            throw new DataAccessDeniedException("数据权限条件解析失败，已拒绝执行");
        }
    }

    /** 兼容 SQL 使用反引号或双引号包裹的标识符。 */
    private String unquote(String identifier) {
        if (identifier.length() > 1 && ((identifier.startsWith("`") && identifier.endsWith("`"))
                || (identifier.startsWith("\"") && identifier.endsWith("\"")))) {
            return identifier.substring(1, identifier.length() - 1);
        }
        return identifier;
    }
}
