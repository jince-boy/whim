package com.whim.plugin.sdk.config;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.utils.SpringUtils;
import com.whim.plugin.sdk.runtime.HostTransport;
import com.whim.plugin.sdk.runtime.PluginAuthentication;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 插件 Spring 上下文只加载框架主动声明的隔离配置，不扫描宿主应用配置。
 */
@AutoConfiguration
@EnableAspectJAutoProxy(proxyTargetClass = true)
@Import(SpringUtils.class)
@ImportAutoConfiguration
public class PluginAutoConfiguration {

    /**
     * 提供请求级身份信息，供插件业务和审计填充共用。
     *
     * @param transport 运行器管道
     * @return 独立插件的认证上下文
     */
    @Bean
    public AuthenticationContext pluginAuthentication(HostTransport transport) {
        return new PluginAuthentication(transport);
    }

    /**
     * 在非 Servlet 请求中执行 Whim 认证注解。
     *
     * @param authentication 当前调用身份
     * @return 插件授权切面
     */
    @Bean
    public PluginAuthorizationAspect pluginAuthorizationAspect(AuthenticationContext authentication) {
        return new PluginAuthorizationAspect(authentication);
    }

    /**
     * 在插件内部复用同一套 Jakarta 参数校验器。
     *
     * @return 当前 Spring 容器管理的校验器
     */
    @Bean
    public LocalValidatorFactoryBean pluginValidator() {
        return new LocalValidatorFactoryBean();
    }
}
