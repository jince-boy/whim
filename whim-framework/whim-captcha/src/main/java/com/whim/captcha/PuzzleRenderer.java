package com.whim.captcha;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.imaging.ImageFormats;
import org.apache.commons.imaging.Imaging;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 生成共用的随机山林背景，按题型分离活动图层，不下发原图或答案。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PuzzleRenderer {
    static final int WIDTH = 340;
    static final int PIECE_WIDTH = 56;
    static final int HEIGHT = 180;
    static final int TRAVEL = WIDTH - PIECE_WIDTH;

    /**
     * 生成指定题型的展示素材，答案只交给签发服务保存。
     *
     * @param id 挑战编号
     * @param type 本次题型
     * @param answer 供服务端保存的答案
     * @param expiresIn 有效秒数
     * @param random 生成目标位置与顺序的安全随机源
     * @return 客户端挑战
     */
    static CaptchaChallenge render(String id, CaptchaType type, Map<String, String> answer,
                                   int expiresIn, SecureRandom random) throws IOException {
        BufferedImage background = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D landscape = background.createGraphics();
        try {
            landscape.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            drawLandscape(landscape, ThreadLocalRandom.current());
        } finally {
            landscape.dispose();
        }
        CaptchaChallenge.CaptchaChallengeBuilder challenge = CaptchaChallenge.builder()
                .id(id).type(type).width(WIDTH).height(HEIGHT).expiresIn(expiresIn);
        if (type.isClick()) {
            return ClickRenderer.render(challenge, background, answer, random, type);
        }
        // 所有拖动题共享同一滑轨，避开接近初始位置的旋转或环绕距离。
        int target = type == CaptchaType.SLIDER ? random.nextInt(PIECE_WIDTH + 8, TRAVEL)
                : random.nextInt(32, TRAVEL - 31);
        answer.put("target", Integer.toString(target));
        BufferedImage piece;
        if (type == CaptchaType.CONCAT) {
            // 下半幅循环左移，浏览器向右平移同样距离时恰好复原。
            int offset = Math.round((float) target * WIDTH / TRAVEL);
            piece = new BufferedImage(WIDTH, HEIGHT / 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D lower = piece.createGraphics();
            try {
                lower.drawImage(background, -offset, -HEIGHT / 2, null);
                lower.drawImage(background, WIDTH - offset, -HEIGHT / 2, null);
            } finally {
                lower.dispose();
            }
            background = background.getSubimage(0, 0, WIDTH, HEIGHT / 2);
        } else if (type == CaptchaType.ROTATE) {
            piece = rotateCenter(background, target);
        } else {
            piece = cutSlider(background, target);
        }
        return challenge.background(encodeImage(background)).pieceWidth(PIECE_WIDTH).piece(encodeImage(piece)).build();
    }

    /**
     * 将图心圆盘逆向旋转，外围保留用于对齐的山脊，圆盘之外使用透明像素。
     *
     * @param background 需要遮住圆心区域的背景
     * @param target 一周对应全滑轨时的目标偏移
     * @return 以图心为旋转轴的方形活动图层
     */
    private static BufferedImage rotateCenter(BufferedImage background, int target) {
        int margin = 16;
        int diameter = HEIGHT - 2 * margin;
        BufferedImage piece = new BufferedImage(HEIGHT, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D disk = piece.createGraphics();
        Graphics2D landscape = background.createGraphics();
        try {
            disk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            disk.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            disk.fillOval(margin, margin, diameter, diameter);
            disk.setComposite(AlphaComposite.SrcIn);
            disk.rotate(-2 * Math.PI * target / TRAVEL, HEIGHT / 2.0, HEIGHT / 2.0);
            disk.drawImage(background, (HEIGHT - WIDTH) / 2, 0, null);
            landscape.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            landscape.setColor(Color.WHITE);
            landscape.fillOval((WIDTH - diameter) / 2 - 2, margin - 2, diameter + 4, diameter + 4);
        } finally {
            disk.dispose();
            landscape.dispose();
        }
        return piece;
    }

    /**
     * 从底图裁出透明拼图块，并用轮廓标记目标位置。
     *
     * @param background 山林背景
     * @param target 裁片左边缘的目标横坐标
     * @return 与原图等高的拼图块
     */
    private static BufferedImage cutSlider(BufferedImage background, int target) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        BufferedImage piece = new BufferedImage(PIECE_WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D landscape = background.createGraphics();
        Graphics2D cutout = piece.createGraphics();
        try {
            landscape.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            cutout.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int x = target + 10;
            int y = random.nextInt(28, HEIGHT - 54);
            Area shape = new Area(new RoundRectangle2D.Double(x, y, 36, 36, 7, 7));
            // 每条边独立决定凹凸方向，在裁片内为凸出部分和描边留足空间。
            for (int side = 0; side < 4; side++) {
                int centerX = x + (side == 1 ? 36 : side == 3 ? 0 : random.nextInt(14, 23));
                int centerY = y + (side == 0 ? 0 : side == 2 ? 36 : random.nextInt(14, 23));
                Area connector = new Area(new Ellipse2D.Double(centerX - 6, centerY - 6, 12, 12));
                if (random.nextBoolean()) {
                    shape.add(connector);
                } else {
                    shape.subtract(connector);
                }
            }

            // 先以形状作为透明蒙版裁图，再覆盖原图，避免输出完整底图或答案元数据。
            cutout.translate(-target, 0);
            cutout.setColor(Color.WHITE);
            cutout.fill(shape);
            cutout.setComposite(AlphaComposite.SrcIn);
            cutout.drawImage(background, 0, 0, null);
            cutout.setComposite(AlphaComposite.SrcOver);
            cutout.setStroke(new BasicStroke(1.8f));
            cutout.draw(shape);
            landscape.setColor(new Color(21, 36, 52, 185));
            landscape.fill(shape);
            landscape.setColor(new Color(255, 255, 255, 205));
            landscape.setStroke(new BasicStroke(1.6f));
            landscape.draw(shape);
        } finally {
            cutout.dispose();
            landscape.dispose();
        }
        return piece;
    }

    /**
     * 在内存中绘制随机天空、日照和山林，不依赖外部图片服务或本地字体。
     *
     * @param graphics 原图画布
     * @param random 仅用于背景及形状的绘图随机源
     */
    private static void drawLandscape(Graphics2D graphics, ThreadLocalRandom random) {
        float hue = random.nextFloat(0.45f, 0.72f);
        Color sky = Color.getHSBColor(hue, 0.48f, 0.78f);
        Color horizon = Color.getHSBColor(random.nextFloat(0.055f, 0.15f), 0.34f, 1f);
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
     * 将裁剪结果编码成可直接显示的 PNG 数据地址。
     *
     * @param image 裁剪后的底图或拼图块
     * @return PNG 数据地址
     */
    static String encodeImage(BufferedImage image) throws IOException {
        return "data:image/png;base64," + Base64.getEncoder()
                .encodeToString(Imaging.writeImageToBytes(image, ImageFormats.PNG));
    }
}
