package com.whim.core.config.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 部署级登录安全配置，在线处置规则由防护策略管理。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties("whim.security")
public class LoginSecurityProperties {
    /** 首次登录凭据的私有存放目录。 */
    private Path initialPasswordDirectory = Path.of("/opt/data/keys/whim");

    /** 超级管理员是否必须绑定手机验证器。 */
    private boolean requireAdminTwoFactor;

    /** 来源封禁快照的最长复用时间，单位为秒。 */
    @Min(1)
    @Max(300)
    private int banSnapshotSeconds = 30;

    /** 首次改密和两步验证的登录凭证有效期，单位为秒。 */
    @Min(60)
    @Max(600)
    private int challengeSeconds = 180;
}
