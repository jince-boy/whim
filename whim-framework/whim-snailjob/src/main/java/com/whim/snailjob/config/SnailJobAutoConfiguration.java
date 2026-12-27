package com.whim.snailjob.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.aizuda.snailjob.client.common.appender.SnailLogbackAppender;
import com.aizuda.snailjob.client.common.config.SnailJobProperties;
import com.aizuda.snailjob.client.starter.EnableSnailJob;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.util.Assert;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 按环境启用 SnailJob 客户端和任务执行日志上报。
 */
@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "snail-job", name = "enabled")
@EnableSnailJob
public class SnailJobAutoConfiguration {

    /**
     * 注册仅转发远程任务日志的 Logback 附加器，并在应用关闭时移除。
     *
     * @param properties SnailJob 客户端配置
     * @return 当前应用上下文的日志清理回调
     */
    @Bean
    public DisposableBean snailJobLogRegistration(SnailJobProperties properties) {
        // 避免配置遗漏导致客户端回退到上游默认命名空间或令牌。
        Assert.hasText(properties.getNamespace(), "启用 SnailJob 时必须配置命名空间");
        Assert.hasText(properties.getGroup(), "启用 SnailJob 时必须配置执行器组");
        Assert.hasText(properties.getToken(), "启用 SnailJob 时必须配置执行器组令牌 WHIM_SNAIL_TOKEN");

        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        SnailLogbackAppender<ILoggingEvent> appender = new SnailLogbackAppender<>();
        appender.setContext(root.getLoggerContext());
        appender.setName("WHIM_SNAIL_JOB");
        appender.start();
        root.addAppender(appender);
        return () -> {
            root.detachAppender(appender);
            appender.stop();
        };
    }
}
