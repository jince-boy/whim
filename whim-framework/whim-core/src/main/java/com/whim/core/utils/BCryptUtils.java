package com.whim.core.utils;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;

/**
 * @author Jince
 * @date 2024/10/04
 * @description BCrypt 密码工具类，提供密码加密与校验能力。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BCryptUtils {

    /**
     * BCrypt strength，值越大计算成本越高。
     */
    private static final int STRENGTH = 10;

    /**
     * 共享的密码编码器实例。
     */
    private static final PasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder(STRENGTH);

    /**
     * 按 UTF-8 字节数检查 BCrypt 输入上限，是否必填由请求字段单独约束。
     *
     * @param rawPassword 待校验的密码
     * @return 未提交密码或密码不超过 72 字节时返回 true
     */
    public static boolean isPasswordLengthValid(String rawPassword) {
        return rawPassword == null
                || (rawPassword.length() <= 72 && rawPassword.getBytes(StandardCharsets.UTF_8).length <= 72);
    }

    /**
     * 对明文密码进行 BCrypt 哈希编码。
     *
     * @param rawPassword 明文密码
     * @return 编码后的密码字符串
     */
    public static String encode(String rawPassword) {
        return PASSWORD_ENCODER.encode(rawPassword);
    }

    /**
     * 校验明文密码是否与已编码密码匹配。
     *
     * @param rawPassword 明文密码
     * @param encodedPassword 已编码密码
     * @return 匹配返回 {@code true}，否则返回 {@code false}
     */
    public static boolean matches(String rawPassword, String encodedPassword) {
        return rawPassword != null
                && encodedPassword != null
                && isPasswordLengthValid(rawPassword)
                && PASSWORD_ENCODER.matches(rawPassword, encodedPassword);
    }
}
