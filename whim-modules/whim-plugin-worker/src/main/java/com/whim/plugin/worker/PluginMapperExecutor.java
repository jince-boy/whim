package com.whim.plugin.worker;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.cursor.Cursor;
import org.apache.ibatis.executor.BaseExecutor;
import org.apache.ibatis.executor.BatchResult;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.scripting.defaults.DefaultParameterHandler;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.apache.ibatis.session.defaults.DefaultSqlSession;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.JsonNode;

import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 在隔离进程内解析 MyBatis 映射、动态 SQL 和分页，所有实际数据库操作由宿主逐条审查。
 */
final class PluginMapperExecutor extends BaseExecutor {
    private final HostChannel channel;

    /**
     * 创建没有本地数据库连接的单次会话。
     *
     * @param configuration 插件专属配置
     * @param channel 宿主通信管道
     */
    private PluginMapperExecutor(MybatisConfiguration configuration, HostChannel channel) {
        super(configuration, null);
        this.channel = channel;
    }

    /**
     * 加载插件明确列出的 Mapper，支持同路径 XML 和 MyBatis-Plus 通用方法。
     *
     * @param context 当前插件容器
     * @param declarations 映射接口全名
     * @param channel 当前调用管道
     * @throws ClassNotFoundException 声明的类不存在
     */
    static void registerMappers(AnnotationConfigApplicationContext context, JsonNode declarations,
                                HostChannel channel) throws ClassNotFoundException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setCacheEnabled(false);
        configuration.setLocalCacheScope(LocalCacheScope.STATEMENT);
        GlobalConfig global = GlobalConfigUtils.defaults();
        global.setBanner(false);
        global.getDbConfig().setLogicDeleteValue("id").setLogicNotDeleteValue("0");
        GlobalConfigUtils.setGlobalConfig(configuration, global);
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        new MybatisSqlSessionFactoryBuilder().build(configuration);
        Executor executor = (Executor) interceptor.plugin(new PluginMapperExecutor(configuration, channel));
        DefaultSqlSession session = new DefaultSqlSession(configuration, executor, true);
        for (JsonNode declaration : declarations) {
            Class<?> type = Class.forName(declaration.asString(), false, context.getClassLoader());
            if (!type.isInterface() || type.getClassLoader() != context.getClassLoader()) {
                throw new IllegalArgumentException("插件映射必须是包内声明的接口");
            }
            configuration.addMapper(type);
            context.getBeanFactory().registerSingleton(type.getName(), configuration.getMapper(type, session));
        }
    }

    /**
     * 通过 MyBatis 类型处理器提取有序绑定值，不创建 JDBC 连接。
     *
     * @param statement 映射语句
     * @param parameter 请求参数
     * @param bound 最终展开的 SQL
     * @return 宿主审核后的执行结果
     * @throws SQLException 参数绑定失败
     */
    private JsonNode executeStatement(MappedStatement statement, Object parameter, BoundSql bound) throws SQLException {
        Object[] values = new Object[bound.getParameterMappings().size()];
        PreparedStatement bindings = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PreparedStatement.class}, (proxy, method, arguments) -> {
                    if (!method.getName().startsWith("set") || arguments == null || arguments.length < 2
                            || !(arguments[0] instanceof Integer index) || index < 1 || index > values.length) {
                        throw new SQLException("插件映射只支持标准参数绑定");
                    }
                    values[index - 1] = "setNull".equals(method.getName()) ? null : arguments[1];
                    return null;
                });
        new DefaultParameterHandler(statement, parameter, bound).setParameters(bindings);
        return channel.exchange(Map.of("type", "sql", "sql", bound.getSql(), "values", values));
    }

    /**
     * 转发单行写入并把数据库生成的主键回填到实体。
     *
     * @param statement 映射语句
     * @param parameter 实体或条件参数
     * @return 影响行数
     * @throws SQLException 参数绑定失败
     */
    @Override
    protected int doUpdate(MappedStatement statement, Object parameter) throws SQLException {
        JsonNode result = executeStatement(statement, parameter, statement.getBoundSql(parameter));
        if (result.has("id")) {
            Object entity = parameter instanceof Map<?, ?> map && map.containsKey("et") ? map.get("et") : parameter;
            MetaObject target = configuration.newMetaObject(entity);
            if (target.hasSetter("id")) {
                target.setValue("id", result.get("id").asLong());
            }
        }
        return result.get("affected").asInt();
    }

    /**
     * 按映射结果类型还原扁平实体、标量或字段映射。
     *
     * @param statement 映射语句
     * @param parameter 请求参数
     * @param bounds 行边界
     * @param handler 结果回调
     * @param bound 分页等插件处理后的语句
     * @param <E> 行类型
     * @return 查询结果
     * @throws SQLException 不支持的映射方式或参数错误
     */
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    protected <E> List<E> doQuery(MappedStatement statement, Object parameter, RowBounds bounds,
                                   ResultHandler handler, BoundSql bound) throws SQLException {
        if (handler != null || bounds != RowBounds.DEFAULT || statement.getResultMaps().size() != 1) {
            throw new SQLException("插件查询仅支持单个扁平结果集");
        }
        Class<?> type = statement.getResultMaps().getFirst().getType();
        List<E> rows = new ArrayList<>();
        for (JsonNode row : executeStatement(statement, parameter, bound)) {
            if (configuration.getTypeHandlerRegistry().hasTypeHandler(type) || type == Object.class) {
                rows.add((E) channel.getMapper().treeToValue(row.valueStream().findFirst().orElseThrow(), type));
            } else if (Map.class.isAssignableFrom(type)) {
                rows.add((E) channel.getMapper().treeToValue(row, Map.class));
            } else {
                MetaObject target = configuration.newMetaObject(configuration.getObjectFactory().create(type));
                for (Map.Entry<String, JsonNode> field : row.properties()) {
                    String name = target.findProperty(field.getKey(), true);
                    if (name == null || !target.hasSetter(name)) {
                        throw new SQLException("插件结果列缺少对应的可写属性");
                    }
                    target.setValue(name, channel.getMapper().treeToValue(field.getValue(), target.getSetterType(name)));
                }
                rows.add((E) target.getOriginalObject());
            }
        }
        return rows;
    }

    /**
     * 所有写入逐条审核并即时发送，不持有延迟批次。
     *
     * @param rollback 是否回滚
     * @return 空批次
     */
    @Override
    protected List<BatchResult> doFlushStatements(boolean rollback) {
        return List.of();
    }

    /**
     * 禁止在操作结束后通过游标继续拉取数据。
     *
     * @param statement 映射语句
     * @param parameter 请求参数
     * @param bounds 行边界
     * @param bound 最终语句
     * @param <E> 行类型
     * @return 不支持返回游标
     * @throws SQLException 游标未开放
     */
    @Override
    protected <E> Cursor<E> doQueryCursor(MappedStatement statement, Object parameter, RowBounds bounds,
                                          BoundSql bound) throws SQLException {
        throw new SQLException("插件不能打开数据库游标");
    }
}
