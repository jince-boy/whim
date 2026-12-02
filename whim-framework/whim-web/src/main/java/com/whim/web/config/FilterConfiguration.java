package com.whim.web.config;

import com.whim.core.auth.IpAccessPolicy;
import com.whim.web.filter.IpAccessFilter;
import com.whim.web.filter.XssFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/**
 * @author Jince
 * @date 2026/04/08
 * @description Web 请求过滤器自动配置
 */
@AutoConfiguration
public class FilterConfiguration {

    /**
     * 在解密、身份校验和路由分派之前注册全站 IP 封禁检查。
     *
     * @param ipAccessPolicy 来源 IP 访问策略
     * @param jsonMapper 响应 JSON 映射器
     * @return IP 访问过滤器注册信息
     */
    @Bean
    @ConditionalOnBean(IpAccessPolicy.class)
    public FilterRegistrationBean<IpAccessFilter> ipAccessFilter(IpAccessPolicy ipAccessPolicy, JsonMapper jsonMapper) {
        FilterRegistrationBean<IpAccessFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new IpAccessFilter(ipAccessPolicy, jsonMapper));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * 注册全局 XSS 过滤器。
     *
     * @param handlerMapping 主 Web MVC 的 {@link RequestMappingHandlerMapping}（与 Actuator 控制器端点映射区分）
     * @return 过滤器注册信息
     */
    @Bean
    public FilterRegistrationBean<XssFilter> xssFilter(
            @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping) {
        FilterRegistrationBean<XssFilter> registrationBean = new FilterRegistrationBean<>();
        registrationBean.setFilter(new XssFilter(handlerMapping));
        registrationBean.setName("xssFilter");
        registrationBean.addUrlPatterns("/*");
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registrationBean;
    }
}
