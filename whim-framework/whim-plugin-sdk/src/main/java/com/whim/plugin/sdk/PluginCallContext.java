package com.whim.plugin.sdk;

import lombok.AccessLevel;
import lombok.Getter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 为一个操作收集固定模板和附加权限，不提供任何宿主连接或运行时凭据。
 */
public final class PluginCallContext {
    @Getter(AccessLevel.PACKAGE)
    private final Map<String, Object> permissions = new LinkedHashMap<>();
    @Getter(AccessLevel.PACKAGE)
    private final List<Map<String, Object>> statements = new ArrayList<>();
    private final Set<String> aliases = new HashSet<>();

    /**
     * 声明命名查询。
     *
     * @param alias 结果名称
     * @param sql 固定查询模板
     * @param parameters 依次对应占位符的输入或前序结果
     * @return 可被后续操作引用的查询
     */
    public PluginStatement query(String alias, String sql, Object... parameters) {
        if (!alias.matches("[a-z][A-Za-z0-9]{0,31}") || !aliases.add(alias)) {
            throw new IllegalArgumentException("查询名无效或重复：" + alias);
        }
        PluginStatement statement = new PluginStatement(alias, sql, parameters);
        statements.add(statement.getDefinition());
        return statement;
    }

    /**
     * 声明事务内的单行变更。
     *
     * @param sql 固定写入模板
     * @param parameters 依次对应占位符的输入或前序结果
     * @return 可继续限定条件的写入模板
     */
    public PluginStatement change(String sql, Object... parameters) {
        PluginStatement statement = new PluginStatement(null, sql, parameters);
        statements.add(statement.getDefinition());
        return statement;
    }

    /**
     * 要求上传授权并声明本次操作是否可保留原附件。
     *
     * @param optional 允许本次不传文件
     */
    public void acceptFile(boolean optional) {
        permissions.put("acceptFile", true);
        if (optional) {
            permissions.put("optionalFile", true);
        }
    }

    /**
     * 要求授权维护附件，即使本次不上传文件。
     */
    public void requireUpload() {
        permissions.put("requiresUpload", true);
    }

    /**
     * 要求授权分发业务附件。
     */
    public void requireDownload() {
        permissions.put("requiresDownload", true);
    }
}
