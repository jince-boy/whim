package com.whim.plugin.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * @author Jince
 * @date 2026/12/27
 * @description 统一控制插件接口、生命周期、调度任务和开发联调服务的装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(prefix = "whim.plugin", name = "enabled", matchIfMissing = true)
// SDK 的自动配置只属于插件子上下文，不能在宿主重复导入 Jackson 和持久化配置。
@ComponentScan(basePackages = {"com.whim.plugin", "com.whim.controller.plugin"},
        excludeFilters = @ComponentScan.Filter(AutoConfiguration.class))
public class PluginHostConfiguration {
}
