package com.whim.captcha;

import lombok.Builder;
import lombok.Getter;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 发给客户端的验证码。拖动题提供活动图层，点选题提供顺序提示图。
 */
@Getter
@Builder
public class CaptchaChallenge {
    private final String id;
    private final CaptchaType type;
    private final int width;
    private final int height;
    private final int expiresIn;
    private final String background;
    private final Integer pieceWidth;
    private final String piece;
    private final String prompt;
    private final Integer clickCount;
}
