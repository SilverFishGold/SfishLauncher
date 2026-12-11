package sfish.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.SnapshotParameters;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** 设计常量与应用图标。 */
public final class Theme {

    public static Color BRAND = Color.web("#2F6BFF");
    public static Color BRAND_DARK = Color.web("#2258E8");
    public static Color BRAND_SOFT = Color.web("#EAF2FF");
    public static final Color INK = Color.web("#16233B");
    public static final Color INK_2 = Color.web("#5B6B85");
    public static final Color MUTED = Color.web("#8B9AB0");
    public static final Color LINE = Color.web("#E5EDFA");
    public static final Color SUCCESS = Color.web("#1FA971");
    public static final Color DANGER = Color.web("#E14D5A");
    public static final Color WHITE = Color.WHITE;

    private Theme() {
    }

    public static void setBrand(Color color) {
        if (color == null)
            return;
        BRAND = color;
        BRAND_DARK = color.deriveColor(0, 1, 0.82, 1);
        BRAND_SOFT = color.interpolate(Color.WHITE, 0.88);
    }

    public static Font font(double size, FontWeight weight) {
        return Font.font("Microsoft YaHei UI", weight, size);
    }

    /** 优先使用打包的 PNG 图标；缺失时用 Canvas 画一个。 */
    public static Image appIcon() {
        try (java.io.InputStream in = Theme.class.getResourceAsStream("/sfish.png")) {
            if (in != null)
                return new Image(in);
        } catch (Exception ignored) {
        }
        int size = 96;
        Canvas canvas = new Canvas(size, size);
        GraphicsContext g = canvas.getGraphicsContext2D();
        LinearGradient bg = new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#3A78FF")), new Stop(1, Color.web("#7FB8FF")));
        g.setFill(bg);
        g.fillRoundRect(0, 0, size, size, 26, 26);

        g.setFill(Color.WHITE);
        g.beginPath();
        g.moveTo(14, 48);
        g.bezierCurveTo(26, 30, 56, 27, 70, 38);
        g.lineTo(84, 28);
        g.lineTo(84, 68);
        g.lineTo(70, 58);
        g.bezierCurveTo(56, 69, 26, 66, 14, 48);
        g.closePath();
        g.fill();

        g.setFill(Color.web("#2F6BFF"));
        g.fillOval(33, 43, 7, 7);

        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return canvas.snapshot(params, new WritableImage(size, size));
    }
}
