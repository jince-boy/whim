package com.whim.plugin.runtime;

import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.whim.mybatisplus.config.MybatisPlusConfiguration;
import com.whim.mybatisplus.handler.LogicDeleteAuditInterceptor;
import com.whim.mybatisplus.permission.DataPermissionInterceptor;
import com.whim.mybatisplus.permission.DataPermissionSqlHandler;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.net.URL;

/**
 * @author Jince
 * @date 2026/12/23
 * @description 只在插件上下文注册，使用独立的 MyBatis 配置、审计与逻辑表映射。
 */
@EnableTransactionManagement
@Import(MybatisPlusConfiguration.class)
@RequiredArgsConstructor
class PluginPersistence {
    private final String prefix;
    private final URL archive;

    /**
     * 在当前业务 JAR 范围内装配映射及审计，避免自动配置覆盖宿主的静态应用上下文。
     *
     * @param transactions 当前数据库的事务管理器
     * @param interceptor 分页、数据权限和更新拦截器
     * @param audit 逻辑删除审计
     * @param handler 审计字段自动填充器
     * @return 本版本独立的会话工厂
     * @throws Exception 业务映射资源读取或解析失败
     */
    @Bean
    SqlSessionFactory sqlSessionFactory(JdbcTransactionManager transactions, MybatisPlusInterceptor interceptor,
                                        LogicDeleteAuditInterceptor audit, MetaObjectHandler handler) throws Exception {
        GlobalConfig.DbConfig database = new GlobalConfig.DbConfig().setLogicDeleteValue("id").setLogicNotDeleteValue("0");
        if (!prefix.isEmpty()) {
            // ORM 和权限处理器必须使用同一前缀，注解仍按插件原始业务表名声明。
            database.setTablePrefix(prefix);
            interceptor.getInterceptors().stream().filter(DataPermissionInterceptor.class::isInstance)
                    .map(DataPermissionInterceptor.class::cast).findFirst().orElseThrow()
                    .setDataPermissionHandler(new DataPermissionSqlHandler(prefix));
        }
        MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(transactions.getDataSource());
        factory.setGlobalConfig(new GlobalConfig().setBanner(false).setDbConfig(database).setMetaObjectHandler(handler));
        factory.setPlugins(interceptor, audit);
        Resource[] mappings = new PathMatchingResourcePatternResolver()
                .getResources("jar:" + archive.toExternalForm() + "!/mapper/**/*.xml");
        if (mappings.length > 0) {
            factory.setMapperLocations(mappings);
        }
        return factory.getObject();
    }

    /**
     * 让业务 Mapper 复用当前事务所绑定的数据库会话。
     *
     * @param factory 本插件的会话工厂
     * @return 受 Spring 事务管理的会话模板
     */
    @Bean
    SqlSessionTemplate sqlSessionTemplate(SqlSessionFactory factory) {
        return new SqlSessionTemplate(factory);
    }
}
