package com.whim.plugin.sdk;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/17
 * @description 单个固定参数模板和执行条件，构建时不连接数据库。
 */
public final class PluginStatement {
    private final Map<String, Object> definition = new LinkedHashMap<>();
    private final String alias;

    /**
     * 绑定模板并在构建期检查占位符数量。
     *
     * @param alias 结果名称，写入时可为空
     * @param sql 固定模板
     * @param parameters 绑定参数
     */
    PluginStatement(String alias, String sql, Object... parameters) {
        if (sql.chars().filter(symbol -> symbol == '?').count() != parameters.length) {
            throw new IllegalArgumentException("数据库模板占位符与参数数量不一致");
        }
        this.alias = alias;
        definition.put("sql", sql);
        definition.put("parameters", Arrays.stream(parameters).map(PluginValue::bind).toList());
        if (alias != null) {
            definition.put("as", alias);
        }
    }

    /**
     * 指定执行前提。
     *
     * @param condition 宿主执行前检查的条件
     * @return 当前模板
     */
    public PluginStatement when(PluginCondition condition) {
        definition.put("when", condition.getOperands());
        return this;
    }

    /**
     * 声明本步执行后必须成立的条件，失败时宿主回滚本次事务。
     *
     * @param condition 校验条件
     * @param message 对用户显示的失败原因
     * @return 当前模板
     */
    public PluginStatement require(PluginCondition condition, String message) {
        definition.put("assert", condition.getOperands());
        definition.put("failure", message);
        return this;
    }

    /**
     * 只允许选取关联当前安装有效业务附件的记录。
     *
     * @return 当前模板
     */
    public PluginStatement requireAttachment() {
        definition.put("requireAttachment", true);
        return this;
    }

    /**
     * 引用本次查询的首行字段。
     *
     * @param name 查询返回的列名
     * @return 可绑定的字段引用
     */
    public PluginValue column(String name) {
        if (alias == null || !name.matches("[a-z][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("缺少查询名称或返回列名无效");
        }
        return new PluginValue("$" + alias + "." + name);
    }

    /**
     * 引用本次查询的所有可见行。
     *
     * @return 完整结果引用
     */
    public PluginValue rows() {
        if (alias == null) {
            throw new IllegalArgumentException("缺少查询名称");
        }
        return new PluginValue("$" + alias);
    }

    /**
     * 获取模板的声明。
     *
     * @return 固定模板及其约束
     */
    Map<String, Object> getDefinition() {
        return definition;
    }
}
