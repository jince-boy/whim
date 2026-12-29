package com.whim.captcha;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static com.whim.captcha.PuzzleRenderer.HEIGHT;
import static com.whim.captcha.PuzzleRenderer.WIDTH;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 将乱序汉字或图标绘入背景，另绘一张不含位置的顺序提示图。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ClickRenderer {
    static final int CLICK_COUNT = 3;
    private static final int CANDIDATES = 8;
    private static final int PROMPT_CELL = 40;
    private static final int MARGIN = 30;
    private static final int MIN_DISTANCE = 60;
    private static final List<Path2D> WORDS = loadSymbols("words.paths");
    private static final List<Path2D> ICONS = loadSymbols("icons.paths");

    /**
     * 从不重复的候选图案中选取目标，将目标与干扰项散布在画布内。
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
        boolean word = type == CaptchaType.WORD_CLICK;
        List<Path2D> symbols = new ArrayList<>(word ? WORDS : ICONS);
        List<Point> positions = getPositions(random);
        // 先排布后洗牌，避免优先放置的图案更容易成为目标。
        Collections.shuffle(positions, random);
        BufferedImage prompt = new BufferedImage(PROMPT_CELL * CLICK_COUNT, PROMPT_CELL, BufferedImage.TYPE_INT_RGB);
        Graphics2D guide = prompt.createGraphics();
        Graphics2D scene = background.createGraphics();
        try {
            guide.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            scene.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            guide.setColor(new Color(242, 246, 249));
            guide.fillRect(0, 0, prompt.getWidth(), prompt.getHeight());
            for (int index = 0; index < CANDIDATES; index++) {
                Point center = positions.get(index);
                Path2D symbol = symbols.remove(random.nextInt(symbols.size()));
                drawSymbol(scene, symbol, center.x, center.y, word, false);
                // 提示图和题图共享同一轮廓，响应中不包含素材名称和坐标。
                if (index < CLICK_COUNT) {
                    drawSymbol(guide, symbol, index * PROMPT_CELL + PROMPT_CELL / 2, PROMPT_CELL / 2, word, true);
                    answer.put("x" + index, Integer.toString(center.x));
                    answer.put("y" + index, Integer.toString(center.y));
                }
            }
            // 细线只穿过题图，保留小尺寸提示图的笔画细节。
            ThreadLocalRandom style = ThreadLocalRandom.current();
            for (int index = 0; index < 4; index++) {
                scene.setColor(index % 2 == 0 ? new Color(255, 252, 237, 105) : new Color(27, 44, 64, 79));
                scene.setStroke(new BasicStroke(style.nextFloat(0.9f, 1.8f)));
                scene.draw(new CubicCurve2D.Double(0, style.nextInt(HEIGHT),
                        style.nextInt(WIDTH / 2), style.nextInt(-60, HEIGHT + 60),
                        style.nextInt(WIDTH / 2, WIDTH), style.nextInt(-60, HEIGHT + 60),
                        WIDTH, style.nextInt(HEIGHT)));
            }
        } finally {
            guide.dispose();
            scene.dispose();
        }
        return challenge.background(PuzzleRenderer.encodeImage(background)).prompt(PuzzleRenderer.encodeImage(prompt))
                .clickCount(CLICK_COUNT).build();
    }

    /**
     * 随机分散候选中心，为旋转和最大 28 像素的点选半径预留间距。
     *
     * @param random 安全随机源
     * @return 互不遮挡的候选中心
     */
    private static List<Point> getPositions(SecureRandom random) {
        List<Point> positions = new ArrayList<>(CANDIDATES);
        for (int attempt = 0; attempt < 256 && positions.size() < CANDIDATES; attempt++) {
            Point candidate = new Point(random.nextInt(MARGIN, WIDTH - MARGIN + 1),
                    random.nextInt(MARGIN, HEIGHT - MARGIN + 1));
            if (positions.stream().noneMatch(point -> point.distanceSq(candidate) < MIN_DISTANCE * MIN_DISTANCE)) {
                positions.add(candidate);
            }
        }
        // 随机排布可能堵住剩余空间，限定尝试次数后改用带抖动的两行布局。
        if (positions.size() < CANDIDATES) {
            positions.clear();
            int columns = CANDIDATES / 2;
            int cell = WIDTH / columns;
            for (int index = 0; index < CANDIDATES; index++) {
                int x = index % columns * cell + cell / 2 + random.nextInt(-12, 13);
                int y = (index < columns ? HEIGHT / 4 : 3 * HEIGHT / 4) + random.nextInt(-15, 16);
                positions.add(new Point(x, y));
            }
        }
        return positions;
    }

    /**
     * 提示图使用正向轮廓，题图独立变化倾角、长宽、笔画和描边明暗。
     *
     * @param canvas 绘图画布
     * @param symbol 矢量图案
     * @param x 中心横坐标
     * @param y 中心纵坐标
     * @param word 是否填充汉字轮廓
     * @param prompt 是否绘制提示图
     */
    private static void drawSymbol(Graphics2D canvas, Path2D symbol, int x, int y, boolean word, boolean prompt) {
        Graphics2D pen = (Graphics2D) canvas.create();
        try {
            pen.translate(x, y);
            Color ink = new Color(18, 47, 67);
            float stroke = word ? 0 : 2.8f;
            if (prompt) {
                pen.scale(0.78, 0.78);
            } else {
                ThreadLocalRandom random = ThreadLocalRandom.current();
                pen.rotate(random.nextDouble(-0.53, 0.53));
                pen.shear(random.nextDouble(-0.18, 0.18), 0);
                pen.scale(random.nextDouble(0.9, 1.08), random.nextDouble(0.9, 1.08));
                stroke = word ? random.nextFloat(0.1f, 0.6f) : random.nextFloat(2.3f, 3.2f);
                Color dark = Color.getHSBColor(random.nextFloat(), 0.69f, 0.28f);
                Color light = Color.getHSBColor(random.nextFloat(), 0.09f, 1f);
                boolean inverse = random.nextBoolean();
                ink = inverse ? light : dark;
                pen.setColor(inverse ? dark : light);
                pen.setStroke(new BasicStroke(stroke + random.nextFloat(2.2f, 3.4f),
                        BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                pen.draw(symbol);
            }
            pen.setColor(ink);
            if (word) {
                pen.fill(symbol);
            }
            if (stroke > 0) {
                pen.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                pen.draw(symbol);
            }
        } finally {
            pen.dispose();
        }
    }

    /**
     * 一次性读取模块内的矢量轮廓，精简运行环境无须安装字体。
     *
     * @param resource 素材文件名
     * @return 按素材顺序保存的只读轮廓
     */
    private static List<Path2D> loadSymbols(String resource) {
        List<Path2D> symbols = new ArrayList<>();
        InputStream input = ClickRenderer.class.getResourceAsStream(resource);
        if (input == null) {
            throw new IllegalStateException("缺少点选验证码素材：" + resource);
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            // 首列为便于维护的素材名称，后续只使用绝对坐标路径指令。
            String line;
            while ((line = reader.readLine()) != null) {
                Iterator<String> tokens = Arrays.asList(line.split(" ")).iterator();
                String name = tokens.next();
                Path2D path = new Path2D.Float();
                while (tokens.hasNext()) {
                    switch (tokens.next()) {
                        case "M" -> path.moveTo(coordinate(tokens), coordinate(tokens));
                        case "L" -> path.lineTo(coordinate(tokens), coordinate(tokens));
                        case "Q" -> path.quadTo(coordinate(tokens), coordinate(tokens),
                                coordinate(tokens), coordinate(tokens));
                        case "C" -> path.curveTo(coordinate(tokens), coordinate(tokens),
                                coordinate(tokens), coordinate(tokens), coordinate(tokens), coordinate(tokens));
                        case "Z" -> path.closePath();
                        default -> throw new IllegalStateException("无法识别点选验证码轮廓：" + name);
                    }
                }
                symbols.add(path);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("无法读取点选验证码素材：" + resource, exception);
        }
        return List.copyOf(symbols);
    }

    /**
     * 将素材中以十分之一像素为单位的整数坐标换算成绘图坐标。
     *
     * @param tokens 当前轮廓剩余的指令和坐标
     * @return 相对于图案中心的像素偏移
     */
    private static double coordinate(Iterator<String> tokens) {
        return Integer.parseInt(tokens.next()) / 10.0;
    }
}
