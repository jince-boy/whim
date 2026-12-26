package com.whim.system.model.dto.auth;

import com.whim.core.utils.BCryptUtils;
import com.whim.captcha.CaptchaAnswer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/**
 * @author Jince
 * @date 2026/07/03
 * @description 登录请求参数
 */
@Data
public class AuthLoginDTO {
    /**
     * 用户名
     */
    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 32, message = "用户名长度必须在3~32位之间")
    private String username;
    /**
     * 密码保留原输入，不允许包含空白字符。
     */
    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 72, message = "密码长度必须在8~72位之间")
    @Pattern(regexp = "(?U)\\S*", message = "密码不能包含空白字符")
    @JsonDeserialize(using = StringDeserializer.class)
    @ToString.Exclude
    private String password;

    /**
     * 启用登录验证码时必填，业务校验前由服务端一次性消费。
     */
    @Valid
    @ToString.Exclude
    private CaptchaAnswer captcha;

    /**
     * 限制原始密码长度，避免超过 BCrypt 支持的字节数。
     *
     * @return 密码是否在字节上限内
     */
    @AssertTrue(message = "密码的UTF-8编码不能超过72字节")
    public boolean isPasswordLengthValid() {
        return BCryptUtils.isPasswordLengthValid(password);
    }
}
