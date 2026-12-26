package com.whim.core.exception;

import lombok.Getter;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 登录动态码或恢复码校验失败，供登录事务结束后按已核实的账号统计。
 */
@Getter
public final class LoginCodeMismatchException extends IllegalArgumentException {
    private final String username;

    /**
     * 验证器只判断凭据是否匹配，不依赖具体账号体系。
     *
     * @param message 动态码或恢复码的失败提示
     */
    public LoginCodeMismatchException(String message) {
        super(message);
        this.username = null;
    }

    /**
     * 保留原校验提示，账号仅供服务端统计，不写入异常消息。
     *
     * @param username 登录凭证所属账号
     * @param cause 原始校验异常
     */
    public LoginCodeMismatchException(String username, LoginCodeMismatchException cause) {
        super(cause.getMessage(), cause);
        this.username = username;
    }
}
