package com.whim.captcha.config;

import com.whim.captcha.CaptchaService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.util.concurrent.Semaphore;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 装配使用 Redis 保存一次性挑战的行为验证服务。
 */
@AutoConfiguration
@EnableConfigurationProperties(CaptchaProperties.class)
public class CaptchaAutoConfiguration {
    /**
     * 为接入方提供本地验证码生成和校验能力。
     *
     * @param properties 验证码参数
     * @param connectionFactory 用于跨实例统一计时的 Redis 连接工厂
     * @return 行为验证服务
     */
    @Bean
    @ConditionalOnMissingBean
    public CaptchaService captchaService(CaptchaProperties properties, RedisConnectionFactory connectionFactory) {
        return new CaptchaService(properties, connectionFactory, new Semaphore(properties.getRenderConcurrency()));
    }
}
