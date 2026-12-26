package com.whim.captcha;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 将乱序汉字或图标绘入背景，另绘一张不含位置的顺序提示图。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ClickRenderer {
    static final int CLICK_COUNT = 3;
    private static final int CANDIDATES = 7;
    private static final int PROMPT_CELL = 40;

    // 以 32 像素方格手绘笔画，避免无中文字体的精简运行环境出现方框字。
    private static final List<Path2D> WORDS = List.of(
            glyph(new int[]{3, 10, 3, 28, 29, 28, 29, 10}, new int[]{16, 2, 16, 28}), // 山
            glyph(new int[]{6, 3, 26, 3, 26, 29, 6, 29, 6, 3}, new int[]{6, 16, 26, 16}), // 日
            glyph(new int[]{2, 10, 30, 10}, new int[]{16, 2, 16, 30},
                    new int[]{16, 10, 10, 20, 2, 26}, new int[]{16, 10, 22, 20, 30, 26}), // 木
            glyph(new int[]{5, 4, 27, 4}, new int[]{2, 14, 30, 14},
                    new int[]{16, 4, 15, 16, 11, 24, 3, 30}, new int[]{16, 14, 21, 23, 29, 30}), // 天
            glyph(new int[]{6, 5, 26, 5}, new int[]{2, 14, 30, 14},
                    new int[]{14, 14, 5, 28, 26, 26}, new int[]{21, 20, 29, 30}), // 云
            glyph(new int[]{4, 4, 28, 4}, new int[]{6, 15, 26, 15},
                    new int[]{2, 28, 30, 28}, new int[]{16, 4, 16, 28}), // 王
            glyph(new int[]{3, 8, 29, 8, 29, 22, 3, 22, 3, 8}, new int[]{16, 2, 16, 30}), // 中
            glyph(new int[]{16, 2, 15, 18, 11, 25, 3, 30}, new int[]{16, 15, 21, 24, 29, 30},
                    new int[]{5, 9, 8, 17}, new int[]{27, 8, 22, 15}), // 火
            glyph(new int[]{16, 2, 16, 28, 12, 29}, new int[]{3, 12, 11, 12, 8, 21, 2, 26},
                    new int[]{16, 9, 22, 20, 30, 26}, new int[]{28, 7, 21, 14}), // 水
            glyph(new int[]{16, 2, 16, 28}, new int[]{16, 12, 27, 12}, new int[]{2, 28, 30, 28}), // 上
            glyph(new int[]{2, 10, 30, 10}, new int[]{2, 21, 30, 21},
                    new int[]{10, 2, 10, 21, 6, 30}, new int[]{22, 2, 22, 30}), // 井
            glyph(new int[]{16, 2, 16, 28, 11, 29}, new int[]{8, 11, 3, 22}, new int[]{24, 11, 29, 22})); // 小

    private static final List<Path2D> ICONS = List.of(
            glyph(new int[]{16, 1, 20, 11, 31, 12, 23, 19, 25, 30, 16, 24, 7, 30, 9, 19, 1, 12, 12, 11, 16, 1}),
            glyph(new int[]{16, 29, 3, 16, 2, 9, 7, 4, 12, 4, 16, 9, 20, 4, 25, 4, 30, 9, 29, 16, 16, 29}),
            glyph(new int[]{2, 15, 16, 2, 30, 15}, new int[]{6, 12, 6, 29, 26, 29, 26, 12},
                    new int[]{13, 29, 13, 20, 19, 20, 19, 29}),
            glyph(new int[]{19, 1, 5, 18, 15, 18, 12, 31, 28, 12, 17, 12, 19, 1}),
            glyph(new int[]{5, 30, 5, 3, 27, 3, 23, 10, 27, 17, 5, 17}),
            glyph(new int[]{2, 11, 8, 4, 24, 4, 30, 11, 16, 29, 2, 11, 30, 11}, new int[]{10, 11, 16, 29, 22, 11}),
            glyph(new int[]{1, 9, 30, 2, 22, 30, 14, 18, 1, 9}, new int[]{14, 18, 30, 2}),
            glyph(new int[]{2, 28, 11, 9, 16, 17, 23, 4, 31, 28, 2, 28}),
            glyph(new int[]{2, 15, 6, 7, 16, 3, 26, 7, 30, 15, 2, 15}, new int[]{16, 15, 16, 27, 12, 30, 8, 27}),
            glyph(new int[]{4, 2, 28, 2, 28, 7, 18, 16, 28, 25, 28, 30, 4, 30, 4, 25, 14, 16, 4, 7, 4, 2}));

    /**
     * 将多条独立的笔画合成可复用的矢量图案。
     *
     * @param strokes 各笔画依次排列的横纵坐标对
     * @return 只读图案
     */
    private static Path2D glyph(int[]... strokes) {
        Path2D path = new Path2D.Double();
        for (int[] stroke : strokes) {
            path.moveTo(stroke[0], stroke[1]);
            for (int index = 2; index < stroke.length; index += 2) {
                path.lineTo(stroke[index], stroke[index + 1]);
            }
        }
        return path;
    }

    /**
     * 从不重复的候选图案中选取目标并随机分配到错开的两行，确保点选范围不重叠。
     *
     * @param challenge 已设置公共字段的挑战
     * @param background 本次背景
     * @param answer 仅保存在服务端的有序坐标
     * @param random 安全随机源
     * @param type 文字或图标点选
     * @return 背景、顺序提示图和所需点击数
     */
    static CaptchaChallenge render(CaptchaChallenge.CaptchaChallengeBuilder challenge, BufferedImage background,
                                   Map<String, String> answer, SecureRandom random, CaptchaType type) throws IOException {
        List<Path2D> symbols = new ArrayList<>(type == CaptchaType.WORD_CLICK ? WORDS : ICONS);
        Collections.shuffle(symbols, random);
        List<Integer> slots = new ArrayList<>();
        for (int index = 0; index < CANDIDATES; index++) {
            slots.add(index);
        }
        Collections.shuffle(slots, random);
        BufferedImage prompt = new BufferedImage(PROMPT_CELL * CLICK_COUNT, PROMPT_CELL, BufferedImage.TYPE_INT_RGB);
        Graphics2D guide = prompt.createGraphics();
        Graphics2D scene = background.createGraphics();
        try {
            guide.setColor(new Color(242, 246, 249));
            guide.fillRect(0, 0, prompt.getWidth(), prompt.getHeight());
            boolean reverseRows = random.nextBoolean();
            for (int index = 0; index < CANDIDATES; index++) {
                int slot = slots.get(index);
                int columns = slot < 4 ? 4 : 3;
                int cell = PuzzleRenderer.WIDTH / columns;
                int x = (slot % 4) * cell + cell / 2 + random.nextInt(-12, 13);
                int y = ((slot < 4) ^ reverseRows ? 46 : 134) + random.nextInt(-13, 14);
                Path2D symbol = symbols.get(index);
                drawSymbol(scene, symbol, x, y, random.nextDouble(-0.34, 0.34), 1.1, true);
                // 只有随机选定的目标进入提示图，坐标及未选图案不写入响应字段。
                if (index < CLICK_COUNT) {
                    drawSymbol(guide, symbol, index * PROMPT_CELL + PROMPT_CELL / 2, PROMPT_CELL / 2, 0, 0.78, false);
                    answer.put("x" + index, Integer.toString(x));
                    answer.put("y" + index, Integer.toString(y));
                }
            }
        } finally {
            guide.dispose();
            scene.dispose();
        }
        return challenge.background(PuzzleRenderer.encodeImage(background)).prompt(PuzzleRenderer.encodeImage(prompt))
                .clickCount(CLICK_COUNT).build();
    }

    /**
     * 围绕图案中心绘制笔画，背景上的图案加白色描边以适配明暗区域。
     *
     * @param canvas 绘图画布
     * @param symbol 矢量图案
     * @param x 中心横坐标
     * @param y 中心纵坐标
     * @param radians 旋转弧度
     * @param scale 缩放比例
     * @param outline 是否绘制描边
     */
    private static void drawSymbol(Graphics2D canvas, Path2D symbol, int x, int y, double radians,
                                   double scale, boolean outline) {
        Graphics2D pen = (Graphics2D) canvas.create();
        try {
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            pen.translate(x, y);
            pen.rotate(radians);
            pen.scale(scale, scale);
            pen.translate(-16, -16);
            if (outline) {
                pen.setColor(Color.WHITE);
                pen.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                pen.draw(symbol);
            }
            pen.setColor(new Color(18, 47, 67));
            pen.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            pen.draw(symbol);
        } finally {
            pen.dispose();
        }
    }
}
