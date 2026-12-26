package com.whim.captcha;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 验证码作答，仅提交挑战编号和操作点，不能由客户端决定校验方式。
 */
@Getter
@Setter
public class CaptchaAnswer {
    @NotBlank(message = "缺少验证码编号")
    @Pattern(regexp = "[0-9a-f]{32}", message = "验证码编号格式错误")
    private String id;

    @NotNull(message = "请完成安全验证")
    @Size(min = 3, max = 96, message = "操作轨迹长度不正确")
    private List<@NotNull(message = "操作轨迹不能为空") @Valid Point> track;

    /**
     * @author Jince
     * @date 2026/12/26
     * @description 拖动时记录滑块偏移，点选时记录原图坐标，时间相对于本次操作开始。
     */
    @Getter
    @Setter
    public static class Point {
        @NotNull(message = "缺少横坐标")
        @Min(value = 0, message = "横坐标不能为负数")
        @Max(value = PuzzleRenderer.WIDTH - 1, message = "横坐标越界")
        private Integer x;

        @Min(value = 0, message = "纵坐标不能为负数")
        @Max(value = PuzzleRenderer.HEIGHT - 1, message = "纵坐标越界")
        private Integer y;

        @NotNull(message = "缺少操作时间")
        @Min(value = 0, message = "操作时间不能为负数")
        @Max(value = 600000, message = "操作时间超出有效期")
        private Integer time;
    }
}
