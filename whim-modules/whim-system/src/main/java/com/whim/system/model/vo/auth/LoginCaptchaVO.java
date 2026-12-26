package com.whim.system.model.vo.auth;

import com.whim.captcha.CaptchaChallenge;
import lombok.Getter;
import lombok.Setter;

/**
 * @author Jince
 * @date 2026/09/29
 * @description 登录验证码开关和展示数据
 */
@Getter
@Setter
public class LoginCaptchaVO {
    /** 当前是否要求登录验证码。 */
    private boolean enabled;

    /** 开启验证时签发的本次挑战，关闭时为空。 */
    private CaptchaChallenge puzzle;
}
