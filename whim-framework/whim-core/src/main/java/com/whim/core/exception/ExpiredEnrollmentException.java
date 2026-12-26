package com.whim.core.exception;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 验证器绑定申请已过期或被替换，不计入凭据错误次数。
 */
public final class ExpiredEnrollmentException extends IllegalArgumentException {

    /**
     * 提示重新发起绑定，不泄露申请失效的具体原因。
     */
    public ExpiredEnrollmentException() {
        super("绑定申请已失效，请重新验证密码");
    }
}
