package com.whim.system.model.dto.auth;

import com.whim.core.utils.BCryptUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/**
 * @author Jince
 * @date 2026/11/22
 * @description 确认密码登录后的首次改密、强制绑定、两步验证或账号找回。
 */
@Getter
@Setter
public class TwoFactorLoginDTO {
    @NotBlank(message = "缺少验证凭证")
    @Pattern(regexp = "[0-9a-f]{32}", message = "验证凭证格式错误")
    private String challengeId;

    @Pattern(regexp = "(?:[0-9]{6}|[0-9a-fA-F]{32})", message = "请输入6位动态码或32位恢复码")
    private String code;

    @Size(min = 8, max = 72, message = "新密码长度必须在8~72位之间")
    @Pattern(regexp = "(?U)\\S*", message = "新密码不能包含空白字符")
    @JsonDeserialize(using = StringDeserializer.class)
    private String newPassword;

    /**
     * 每个挑战只能提交一种凭据，具体用途由服务端记录决定。
     *
     * @return 验证材料是否完整且互斥
     */
    @AssertTrue(message = "请只提交新密码或验证码中的一项")
    public boolean isCredentialValid() {
        return (code == null) != (newPassword == null);
    }

    /**
     * 校验首次设置的密码满足 BCrypt 字节上限。
     *
     * @return 密码字节数是否合法
     */
    @AssertTrue(message = "新密码的UTF-8编码不能超过72字节")
    public boolean isPasswordLengthValid() {
        return BCryptUtils.isPasswordLengthValid(newPassword);
    }
}
