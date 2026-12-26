package com.whim.captcha;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 验证码的展示方式和作答类型，由服务端在允许范围内签发。
 */
@Getter
@RequiredArgsConstructor
public enum CaptchaType {
    SLIDER(false),
    ROTATE(false),
    CONCAT(false),
    WORD_CLICK(true),
    ICON_CLICK(true);

    private final boolean click;
}
