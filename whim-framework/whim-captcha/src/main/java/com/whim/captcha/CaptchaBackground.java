package com.whim.captcha;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import static com.whim.captcha.PuzzleRenderer.HEIGHT;
import static com.whim.captcha.PuzzleRenderer.WIDTH;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 为所有题型绘制本地背景，在画面中部保留可跨切口辨认的轮廓。
 */
enum CaptchaBackground {
    FOREST, SAILBOATS, BALLOONS, CITY, PLANETS, JELLYFISH, LEAVES, MOSAIC;

    private static final CaptchaBackground[] THEMES = values();
    private static final AtomicInteger LAST_THEME = new AtomicInteger(ThreadLocalRandom.current().nextInt(THEMES.length));

    /**
     * 从当前实例上一次使用的主题之外等概率选择背景。
     *
     * @return 本次绘制的主题
     */
    static CaptchaBackground random() {
        // 只记录主题序号，不保存图片、请求来源或挑战答案。
        int offset = ThreadLocalRandom.current().nextInt(1, THEMES.length);
        return THEMES[LAST_THEME.updateAndGet(previous -> (previous + offset) % THEMES.length)];
    }

    /**
     * 为单次挑战绘制独立的完整底图。
     *
     * @return 尚未裁切或绘制候选项的底图
     */
    BufferedImage render() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            switch (this) {
                case FOREST -> drawForest(graphics, random);
                case SAILBOATS -> drawSailboats(graphics, random);
                case BALLOONS -> drawBalloons(graphics, random);
                case CITY -> drawCity(graphics, random);
                case PLANETS -> drawPlanets(graphics, random);
                case JELLYFISH -> drawJellyfish(graphics, random);
                case LEAVES -> drawLeaves(graphics, random);
                case MOSAIC -> drawMosaic(graphics, random);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    /**
     * 绘制日间场景的天空、日晕和薄云。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     * @param hue 天空主色调
     */
    private static void drawSky(Graphics2D graphics, ThreadLocalRandom random, float hue) {
        Color sky = Color.getHSBColor(hue, 0.54f, 0.82f);
        Color horizon = Color.getHSBColor(random.nextFloat(0.035f, 0.15f), 0.42f, 1f);
        graphics.setPaint(new GradientPaint(0, 0, sky, 0, 110, horizon));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        int sunX = random.nextInt(30, WIDTH - 30);
        int sunY = random.nextInt(27, 76);
        for (int radius = 45; radius > 15; radius -= 6) {
            graphics.setColor(new Color(255, 244, 205, 25));
            graphics.fillOval(sunX - radius, sunY - radius, radius * 2, radius * 2);
        }
        graphics.setColor(new Color(255, 248, 215));
        graphics.fillOval(sunX - 16, sunY - 16, 32, 32);
        for (int i = 0; i < 24; i++) {
            graphics.setColor(new Color(255, 252, 240, random.nextInt(22, 80)));
            graphics.fillOval(random.nextInt(-55, WIDTH), random.nextInt(10, 90),
                    random.nextInt(25, 95), random.nextInt(1, 5));
        }
    }

    /**
     * 绘制沿山脊分布的远山和松林。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawForest(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat(0.45f, 0.72f);
        drawSky(graphics, random, hue);
        // 远近山脊使用不同起伏和饱和度，让拼图块跨越多层可对齐的轮廓。
        for (int layer = 0; layer < 5; layer++) {
            int baseline = 73 + layer * 21;
            double phase = random.nextDouble(2 * Math.PI);
            double frequency = random.nextDouble(0.019, 0.043);
            Color ridge = Color.getHSBColor(hue - layer * 0.011f, 0.28f + layer * 0.11f, 0.81f - layer * 0.12f);
            graphics.setPaint(new GradientPaint(0, baseline - 16, ridge, 0, baseline + 36, ridge.brighter()));
            Path2D.Double hills = new Path2D.Double();
            hills.moveTo(0, HEIGHT);
            for (int x = 0; x <= WIDTH; x += 2) {
                double y = baseline + Math.sin(x * frequency + phase) * (20 - layer * 2)
                        + Math.sin(x * 0.075 + phase) * 5 + random.nextDouble(-2, 2);
                hills.lineTo(x, y);
                if (layer >= 2 && random.nextInt(4) == 0) {
                    int size = random.nextInt(4, layer * 5);
                    for (int tier = 0; tier < 3; tier++) {
                        double top = y - size + tier * size * 0.26;
                        double halfWidth = size * (0.12 + tier * 0.045);
                        Path2D.Double crown = new Path2D.Double();
                        crown.moveTo(x, top);
                        crown.lineTo(x - halfWidth, top + size * 0.59);
                        crown.lineTo(x + halfWidth, top + size * 0.59);
                        crown.closePath();
                        graphics.fill(crown);
                    }
                }
            }
            hills.lineTo(WIDTH, HEIGHT);
            hills.closePath();
            graphics.fill(hills);
        }
    }


    /**
     * 将不同大小的帆船分布在水面上，船帆跨越上下拼接线。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawSailboats(Graphics2D graphics, ThreadLocalRandom random) {
        drawSky(graphics, random, random.nextFloat(0.49f, 0.63f));
        int horizon = random.nextInt(76, 89);
        float hue = random.nextFloat(0.46f, 0.61f);
        graphics.setPaint(new GradientPaint(0, horizon, Color.getHSBColor(hue, 0.5f, 0.9f),
                0, HEIGHT, Color.getHSBColor(hue + 0.04f, 0.94f, 0.4f)));
        graphics.fillRect(0, horizon, WIDTH, HEIGHT - horizon);
        for (int i = 0; i < 220; i++) {
            graphics.setColor(new Color(255, 250, 213, random.nextInt(35, 142)));
            graphics.fillOval(random.nextInt(-30, WIDTH), random.nextInt(horizon, HEIGHT),
                    random.nextInt(4, 38), random.nextInt(1, 4));
        }
        int count = random.nextInt(3, 6);
        int nearest = random.nextInt(count);
        int cell = WIDTH / count;
        // 近处的大船最后绘制，避免被远帆遮住。
        for (int i = 1; i <= count; i++) {
            int x = (i + nearest) % count * cell + random.nextInt(cell / 4, 3 * cell / 4);
            int y = i == count ? random.nextInt(135, 157) : random.nextInt(98, 120);
            int size = y - (i == count ? random.nextInt(12, 43) : random.nextInt(36, 74));
            int half = size * 2 / 5;
            graphics.setColor(new Color(0, 50, 73, 96));
            graphics.fillOval(x - half, y + 6, half * 2, 6);
            graphics.setColor(new Color(36, 58, 81));
            graphics.fillRect(x - 1, y - size, 2, size);
            graphics.fillPolygon(new int[]{x - half, x + half, x + half - 9, x - half + 8},
                    new int[]{y, y, y + 7, y + 7}, 4);
            graphics.setColor(new Color(255, 251, 226));
            graphics.fillPolygon(new int[]{x - 3, x - 3, x - half}, new int[]{y - size, y - 6, y - 6}, 3);
            graphics.setColor(Color.getHSBColor(random.nextFloat(), 0.76f, 0.87f));
            graphics.fillPolygon(new int[]{x + 3, x + half, x + 3}, new int[]{y - size + 15, y - 6, y - 6}, 3);
        }
    }

    /**
     * 绘制条纹热气球和起伏的草坡。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawBalloons(Graphics2D graphics, ThreadLocalRandom random) {
        drawSky(graphics, random, random.nextFloat(0.56f, 0.74f));
        for (int i = 0; i < 5; i++) {
            int x = random.nextInt(-240, 80);
            graphics.setColor(Color.getHSBColor(0.21f + i * 0.035f, 0.52f, 0.84f - i * 0.1f));
            graphics.fillOval(x, 102 + i * 13, random.nextInt(370, 620), 150);
        }
        int count = random.nextInt(3, 6);
        int cell = WIDTH / count;
        int nearest = random.nextInt(count);
        for (int i = 1; i <= count; i++) {
            int x = (i + nearest) % count * cell + random.nextInt(cell / 4, 3 * cell / 4);
            int radius = i == count ? random.nextInt(35, 49) : random.nextInt(14, 30);
            int y = i == count ? random.nextInt(68, 98) : random.nextInt(31, 96);
            Color fabric = Color.getHSBColor(random.nextFloat(), 0.75f, 0.91f);
            graphics.setColor(new Color(100, 61, 43));
            graphics.drawLine(x - radius / 2, y + radius / 2, x - 4, y + radius + 14);
            graphics.drawLine(x + radius / 2, y + radius / 2, x + 4, y + radius + 14);
            graphics.fillRoundRect(x - 6, y + radius + 12, 12, 9, 4, 4);
            for (int stripe = 5; stripe > 0; stripe--) {
                int half = radius * stripe / 5;
                graphics.setColor(stripe % 2 == 0 ? new Color(255, 242, 202) : fabric);
                graphics.fillOval(x - half, y - radius, 2 * half, 2 * radius);
            }
            graphics.setColor(fabric.darker());
            graphics.fillRect(x - 6, y + radius - 3, 12, 5);
        }
    }

    /**
     * 绘制暮色下带有错落屋顶、窗灯和天线的城市。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawCity(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat(0.57f, 0.82f);
        graphics.setPaint(new GradientPaint(0, 0, Color.getHSBColor(hue, 0.64f, 0.49f),
                0, 119, new Color(255, 156, 123)));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        graphics.setColor(new Color(255, 226, 174));
        graphics.fillOval(random.nextInt(10, 285), random.nextInt(10, 51), 44, 44);
        for (int i = 0; i < 65; i++) {
            graphics.fillOval(random.nextInt(WIDTH), random.nextInt(78), 2, 2);
        }
        for (int row = 0; row < 3; row++) {
            int x = -random.nextInt(20);
            Color wall = Color.getHSBColor(hue - 0.04f * row, 0.49f + row * 0.12f, 0.54f - row * 0.14f);
            while (x < WIDTH) {
                int width = random.nextInt(19, 47);
                int y = random.nextInt(38, 102) + row * 32;
                graphics.setColor(wall);
                graphics.fillRect(x, y, width, HEIGHT - y);
                if (random.nextBoolean()) {
                    graphics.fillRect(x + width / 4, y - 6, width / 2, 6);
                    graphics.drawLine(x + width / 2, y - 6, x + width / 2, y - random.nextInt(10, 29));
                }
                graphics.setColor(new Color(255, 213, 184, 44));
                graphics.fillRect(x, y, width / 4, HEIGHT - y);
                graphics.setColor(new Color(255, 220, 149, 100 + row * 55));
                for (int top = y + 5; top < HEIGHT; top += 9) {
                    for (int left = x + 4; left < x + width - 4; left += 7) {
                        if (random.nextBoolean()) {
                            graphics.fillRect(left, top, 3, 5);
                        }
                    }
                }
                x += width;
            }
        }
    }

    /**
     * 绘制带斜向星环的行星和远处的星空。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawPlanets(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat(0.53f, 0.8f);
        graphics.setPaint(new GradientPaint(0, 0, new Color(14, 22, 59),
                WIDTH, HEIGHT, Color.getHSBColor(hue, 0.76f, 0.63f)));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        for (int i = 0; i < 176; i++) {
            int size = random.nextInt(1, 4);
            graphics.setColor(new Color(241, 245, 255, random.nextInt(80, 255)));
            graphics.fillOval(random.nextInt(WIDTH), random.nextInt(HEIGHT), size, size);
        }
        int x = random.nextInt(106, 235);
        int y = random.nextInt(63, 118);
        int radius = random.nextInt(45, 73);
        int moonX = x < WIDTH / 2 ? random.nextInt(252, 300) : random.nextInt(10, 52);
        graphics.setPaint(new GradientPaint(moonX, 26, new Color(182, 243, 250), moonX + 26, 59, new Color(58, 82, 165)));
        graphics.fillOval(moonX, 26, 34, 34);
        graphics.translate(x, y);
        graphics.rotate(random.nextDouble(0.29, 0.76) * (random.nextBoolean() ? 1 : -1));
        Color planet = Color.getHSBColor(random.nextFloat(), 0.61f, 0.93f);
        // 星环分前后两段绘制，圆盘遮住远端，近端穿过球面。
        graphics.setColor(new Color(255, 233, 184, 187));
        graphics.setStroke(new BasicStroke(2));
        graphics.drawOval(-2 * radius - 14, -radius / 2 - 9, 4 * radius + 28, radius + 18);
        graphics.setStroke(new BasicStroke(9));
        graphics.drawOval(-2 * radius, -radius / 2, 4 * radius, radius);
        graphics.setPaint(new GradientPaint(-radius, -radius, planet.brighter(), radius, radius, planet.darker().darker()));
        graphics.fillOval(-radius, -radius, 2 * radius, 2 * radius);
        graphics.setColor(new Color(255, 233, 184, 187));
        graphics.drawArc(-2 * radius, -radius / 2, 4 * radius, radius, 181, 178);
        graphics.setStroke(new BasicStroke(2));
        graphics.drawArc(-2 * radius - 14, -radius / 2 - 9, 4 * radius + 28, radius + 18, 181, 178);
    }

    /**
     * 绘制深海气泡和带有波浪状触须的水母。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawJellyfish(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat(0.46f, 0.6f);
        graphics.setPaint(new GradientPaint(40, 0, Color.getHSBColor(hue, 0.74f, 0.83f),
                130, HEIGHT, new Color(15, 30, 78)));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        graphics.setColor(new Color(209, 250, 255, 85));
        for (int i = 0; i < 55; i++) {
            int diameter = random.nextInt(3, 15);
            graphics.drawOval(random.nextInt(WIDTH), random.nextInt(HEIGHT), diameter, diameter);
        }
        int count = random.nextInt(3, 7);
        int cell = WIDTH / count;
        for (int i = 0; i < count; i++) {
            int x = i * cell + random.nextInt(cell / 4, 3 * cell / 4);
            int radius = random.nextInt(16, Math.min(48, cell / 2 + 3));
            int y = random.nextInt(HEIGHT / 2 - radius, HEIGHT / 2 + radius);
            Color color = Color.getHSBColor(random.nextFloat(0.76f, 1.14f), 0.48f, 1f);
            for (int strand = -2; strand <= 2; strand++) {
                int start = x + strand * radius / 3;
                double phase = random.nextDouble(Math.TAU);
                Path2D tentacle = new Path2D.Float();
                tentacle.moveTo(start, y);
                for (int step = 1; step <= 2 * radius; step += 2) {
                    tentacle.lineTo(start + Math.sin(step * 0.13 + phase) * 6, y + step);
                }
                graphics.setStroke(new BasicStroke(random.nextFloat(1.4f, 3.5f)));
                graphics.setPaint(new GradientPaint(x, y, color, x, y + 2 * radius, new Color(179, 244, 255, 50)));
                graphics.draw(tentacle);
            }
            graphics.setPaint(new GradientPaint(x, y - radius, Color.WHITE, x, y, color));
            graphics.fillArc(x - radius, y - radius, radius * 2, radius * 2, 0, 180);
            graphics.fillOval(x - radius, y - 6, radius * 2, 12);
            graphics.setColor(new Color(255, 255, 255, 157));
            graphics.fillOval(x - radius / 2, y - radius / 2, 7, 5);
        }
    }

    /**
     * 叠绘朝向和色相各异的叶片，沿叶脉保留细节。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawLeaves(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextBoolean() ? random.nextFloat(0.18f, 0.39f) : random.nextFloat(0.91f, 1.04f);
        graphics.setColor(Color.getHSBColor(hue, 0.72f, 0.29f));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        AffineTransform initial = graphics.getTransform();
        for (int i = 0; i < 42; i++) {
            graphics.setTransform(initial);
            graphics.translate(random.nextInt(WIDTH), random.nextInt(HEIGHT));
            graphics.rotate(random.nextDouble(Math.TAU));
            int length = random.nextInt(29, 73);
            int half = random.nextInt(16, 39);
            Color color = Color.getHSBColor(hue + random.nextFloat(-0.09f, 0.12f), 0.65f, random.nextFloat(0.59f, 1f));
            Path2D leaf = new Path2D.Float();
            leaf.moveTo(-length, 0);
            leaf.curveTo(-length / 2.0, -half, length / 3.0, -half, length, 0);
            leaf.curveTo(length / 2.0, half, -length / 3.0, half, -length, 0);
            graphics.setPaint(new GradientPaint(-length, 0, color.darker().darker(), length, 0, color));
            graphics.fill(leaf);
            graphics.setColor(new Color(255, 249, 183, 145));
            graphics.drawLine(-length, 0, length - 3, 0);
            for (int vein = -3; vein < 3; vein++) {
                int start = vein * length / 5;
                int end = start + length / 4;
                int offset = (int) (half * 0.68 * (1 - Math.pow((double) end / length, 2)));
                graphics.drawLine(start, 0, end, offset);
                graphics.drawLine(start, 0, end, -offset);
            }
        }
    }

    /**
     * 用错开的三角形和邻近色绘制彩色镶嵌图。
     *
     * @param graphics 背景画布
     * @param random 绘图随机源
     */
    private static void drawMosaic(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat();
        graphics.setColor(Color.getHSBColor(hue, 0.62f, 0.54f));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        int step = random.nextInt(34, 58);
        int columns = WIDTH / step + 4;
        Point[] previous = null;
        // 顶点纵向错开，避免滑动还原的切口恰好沿着整行三角形的边缘。
        for (int y = -step; y < HEIGHT + 2 * step; y += step) {
            Point[] current = new Point[columns];
            for (int i = 0; i < columns; i++) {
                current[i] = new Point((i - 1) * step + random.nextInt(-step / 4, step / 4),
                        y + random.nextInt(-step / 4, step / 4));
            }
            if (previous != null) {
                for (int i = 1; i < columns; i++) {
                    int split = random.nextBoolean() ? i : i - 1;
                    int opposite = split == i ? i - 1 : i;
                    graphics.setColor(Color.getHSBColor(hue + random.nextFloat(-0.15f, 0.15f),
                            0.59f, random.nextFloat(0.7f, 1f)));
                    fillTriangle(graphics, previous[i - 1], previous[i], current[split]);
                    graphics.setColor(Color.getHSBColor(hue + random.nextFloat(-0.15f, 0.15f),
                            0.7f, random.nextFloat(0.45f, 0.79f)));
                    fillTriangle(graphics, current[i - 1], current[i], previous[opposite]);
                }
            }
            previous = current;
        }
    }

    /**
     * 用相邻两行的三个顶点填充一块色片。
     *
     * @param graphics 背景画布
     * @param left 底边左端点
     * @param right 底边右端点
     * @param apex 相邻行顶点
     */
    private static void fillTriangle(Graphics2D graphics, Point left, Point right, Point apex) {
        graphics.fillPolygon(new int[]{left.x, right.x, apex.x}, new int[]{left.y, right.y, apex.y}, 3);
    }
}
