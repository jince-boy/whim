package com.whim.core.config;

import com.whim.core.auth.InitialPasswordFile;
import com.whim.core.config.properties.LoginSecurityProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 注册登录安全配置和首次登录凭据的文件存储。
 */
@AutoConfiguration
@EnableConfigurationProperties(LoginSecurityProperties.class)
public class LoginSecurityAutoConfiguration {

    /**
     * 使用部署配置的私有目录保存首次登录凭据。
     *
     * @param properties 登录安全配置
     * @return 首次登录凭据文件管理对象
     */
    @Bean
    @ConditionalOnMissingBean
    public InitialPasswordFile initialPasswordFile(LoginSecurityProperties properties) {
        return new InitialPasswordFile(properties.getInitialPasswordDirectory());
    }
}
