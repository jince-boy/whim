package com.whim.captcha.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 行为验证码的签发和校验参数，流量及失败处置由接入业务管理。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties("whim.captcha")
public class CaptchaProperties {
    @Min(30)
    @Max(600)
    private int expiresSeconds = 120;

    @Min(1)
    @Max(8)
    private int tolerancePixels = 4;

    @Min(8)
    @Max(28)
    private int clickRadiusPixels = 22;

    @Min(0)
    @Max(1000)
    private int minDragMillis = 120;

    @Min(1)
    @Max(64)
    private int renderConcurrency = 4;
}
