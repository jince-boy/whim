package com.whim.plugin.worker;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusPropertiesCustomizer;
import com.whim.mybatisplus.config.MybatisPlusConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.util.Properties;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 为获准的插件配置独立 MySQL 数据源、MyBatis-Plus 和事务管理。
 */
@Configuration(proxyBeanMethods = false)
@EnableTransactionManagement
@Import({MybatisPlusConfiguration.class, MybatisPlusAutoConfiguration.class})
class PluginDataSource {

    /**
     * 插件库使用与宿主一致的逻辑删除和字段映射策略。
     *
     * @return MyBatis-Plus 属性定制器
     */
    @Bean
    MybatisPlusPropertiesCustomizer pluginPersistence() {
        return properties -> {
            properties.getGlobalConfig().setBanner(false);
            properties.getGlobalConfig().getDbConfig().setLogicDeleteValue("id").setLogicNotDeleteValue("0");
            properties.setMapperLocations(new String[]{"classpath*:mapper/**/*.xml"});
        };
    }

    /**
     * 固定 Connector/J 连接参数，禁用跨请求连接池，网络由宿主管道代理。
     *
     * @param context 本次插件应用
     * @param database 宿主提供的专用库配置
     * @param channel 运行器通信管道
     */
    static void configure(ConfigurableApplicationContext context, JsonNode database, HostChannel channel) {
        String host = database.path("host").asString("");
        int port = database.path("port").asInt();
        String schema = database.path("schema").asString("");
        if (!host.matches("[a-zA-Z0-9.-]{1,253}") || port < 1 || port > 65535
                || !schema.matches("[a-zA-Z0-9_]{1,64}") || database.path("username").asString("").isBlank()
                || database.path("password").asString("").isBlank()) {
            throw new IllegalArgumentException("插件独立库连接配置不完整");
        }
        PluginDatabaseSocketFactory.bind(channel);
        Properties options = new Properties();
        options.setProperty("socketFactory", PluginDatabaseSocketFactory.class.getName());
        options.setProperty("sslMode", "VERIFY_IDENTITY");
        options.setProperty("connectTimeout", "5000");
        options.setProperty("socketTimeout", "5000");
        options.setProperty("allowLoadLocalInfile", "false");
        options.setProperty("allowMultiQueries", "false");
        options.setProperty("allowUrlInLocalInfile", "false");
        options.setProperty("useServerPrepStmts", "true");
        DriverManagerDataSource source = new DriverManagerDataSource("jdbc:mysql://" + host + ":" + port + "/" + schema, options);
        source.setUsername(database.get("username").asString());
        source.setPassword(database.get("password").asString());
        context.getBeanFactory().registerSingleton("dataSource", source);
        context.getBeanFactory().registerSingleton("transactionManager", new JdbcTransactionManager(source));
        new AnnotatedBeanDefinitionReader((GenericApplicationContext) context).register(PluginDataSource.class);
    }

    /**
     * 在发布候选实例前通过实际事务管理器校验数据库，避免把未就绪版本切为活动版本。
     *
     * @param context 插件应用上下文
     * @param schema 应连接的独立库名称
     */
    static void verify(ConfigurableApplicationContext context, String schema) {
        JdbcTransactionManager manager = context.getBean(JdbcTransactionManager.class);
        TransactionTemplate transaction = new TransactionTemplate(manager);
        transaction.setReadOnly(true);
        transaction.setTimeout(5);
        transaction.executeWithoutResult(status -> {
            JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DriverManagerDataSource.class));
            Boolean valid = jdbc.execute((ConnectionCallback<Boolean>) connection ->
                    schema.equals(connection.getCatalog()) && connection.isValid(3));
            if (!Boolean.TRUE.equals(valid)) {
                throw new IllegalStateException("插件独立库未就绪");
            }
        });
    }
}
