package sfish.ui;

import java.util.Map;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** 线性图标（Lucide 风格）与 SFish 的鱼形 Logo。 */
public final class Icons {

    private Icons() {
    }

    private static final Map<String, String> STROKE = Map.ofEntries(
            Map.entry("home", "M3 10.5 12 3l9 7.5M5 9.8V21h14V9.8"),
            Map.entry("layers", "m12 2 9 5-9 5-9-5 9-5zm9 10-9 5-9-5m18 5-9 5-9-5"),
            Map.entry("sliders", "M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6"),
            Map.entry("file", "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M16 13H8M16 17H8M10 9H8"),
            Map.entry("download", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"),
            Map.entry("search", "m21 21-4.3-4.3M19 11a8 8 0 1 1-16 0 8 8 0 0 1 16 0z"),
            Map.entry("refresh", "M21 12a9 9 0 1 1-2.64-6.36M21 3v6h-6"),
            Map.entry("x", "M18 6 6 18M6 6l12 12"),
            Map.entry("minus", "M5 12h14"),
            Map.entry("folder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
            Map.entry("user", "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"),
            Map.entry("check", "M20 6 9 17l-5-5"),
            Map.entry("alert", "M12 9v4M12 17h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"),
            Map.entry("chevron", "m9 18 6-6-6-6"),
            Map.entry("arrow", "M5 12h14M12 5l7 7-7 7"),
            Map.entry("chip", "M6 6h12v12H6zM9 9h6v6H9zM9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4"),
            Map.entry("sparkles", "m12 3 1.9 5.8L20 11l-6.1 2.2L12 19l-1.9-5.8L4 11l6.1-2.2z"),
            Map.entry("copy", "M8 8h10v12H8zM16 8V4H4v12h4"),
            Map.entry("trash", "M3 6h18M8 6V4h8v2M19 6l-1 15H6L5 6"),
            Map.entry("external", "M14 3h7v7M10 14 21 3M21 14v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5"),
            Map.entry("coffee", "M17 8h1a4 4 0 1 1 0 8h-1M3 8h14v9a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4zM6 2v2M10 2v2M14 2v2"),
            Map.entry("info", "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 16v-4M12 8h.01"),
            Map.entry("clock", "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2"),
            Map.entry("box", "m21 8-9-5-9 5v8l9 5 9-5zM3.3 8.3 12 13l8.7-4.7M12 22V13")
    );

    private static final Map<String, String> FILL = Map.of(
            "play", "M8 5v14l11-7z",
            "stop", "M6 6h12v12H6z"
    );

    public static Node icon(String name, double size, Color color) {
        String data = STROKE.get(name);
        if (data == null)
            data = STROKE.get("info");
        SVGPath p = new SVGPath();
        p.setContent(data);
        p.setFill(null);
        p.setStroke(color);
        p.setStrokeWidth(1.9);
        p.setStrokeLineCap(StrokeLineCap.ROUND);
        p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        p.setScaleX(size / 24.0);
        p.setScaleY(size / 24.0);
        StackPane box = new StackPane(p);
        box.setMinSize(24, 24);
        box.setPrefSize(24, 24);
        box.setMaxSize(24, 24);
        box.getStyleClass().add("icon");
        return box;
    }

    public static Node filled(String name, double size, Color color) {
        SVGPath p = new SVGPath();
        p.setContent(FILL.getOrDefault(name, FILL.get("play")));
        p.setFill(color);
        p.setStroke(null);
        p.setScaleX(size / 24.0);
        p.setScaleY(size / 24.0);
        StackPane box = new StackPane(p);
        box.setMinSize(24, 24);
        box.setPrefSize(24, 24);
        box.setMaxSize(24, 24);
        box.getStyleClass().add("icon");
        return box;
    }

    /** 白色鱼形图标，用于渐变 Logo 底色上。 */
    public static Node fish(double size) {
        SVGPath body = new SVGPath();
        body.setContent("M3.5 12C6.6 6.4 13.2 5.3 17.8 8.9L23 4.8V19.2L17.8 15.1C13.2 18.7 6.6 17.6 3.5 12Z");
        body.setFill(Color.WHITE);
        body.setScaleX(size / 24.0);
        body.setScaleY(size / 24.0);

        Circle eye = new Circle(7.6, 10.6, 1.15, Color.web("#2F6BFF"));
        eye.setScaleX(size / 24.0);
        eye.setScaleY(size / 24.0);

        Group g = new Group(body, eye);
        StackPane box = new StackPane(g);
        box.setMinSize(24, 24);
        box.setPrefSize(24, 24);
        box.setMaxSize(24, 24);
        return box;
    }

    /** 圆形头像：浅蓝底 + 首字母。 */
    public static StackPane avatar(String name, double size) {
        String letter = (name == null || name.isBlank()) ? "S"
                : name.substring(0, 1).toUpperCase();
        javafx.scene.text.Text t = new javafx.scene.text.Text(letter);
        t.setFont(Font.font("Segoe UI", FontWeight.BOLD, size * 0.42));
        t.setFill(Color.web("#2F6BFF"));
        StackPane p = new StackPane(t);
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        p.setStyle("-fx-background-color: linear-gradient(to bottom right, #E7F0FF, #D6E6FF);"
                + "-fx-background-radius: " + (size / 2) + ";");
        return p;
    }
}
