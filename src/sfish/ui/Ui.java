package sfish.ui;

import javafx.beans.value.ObservableBooleanValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

/** JavaFX 小工具：统一间距、文字样式与常用组合。 */
public final class Ui {

    private Ui() {
    }

    public static Label label(String text, String... classes) {
        Label l = new Label(text);
        for (String c : classes)
            l.getStyleClass().add(c);
        return l;
    }

    public static Label title(String text) {
        return label(text, "page-title");
    }

    public static Label subtitle(String text) {
        return label(text, "page-subtitle");
    }

    public static Label caption(String text) {
        return label(text, "caption");
    }

    public static HBox hbox(double spacing, Node... nodes) {
        HBox box = new HBox(spacing, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    public static VBox vbox(double spacing, Node... nodes) {
        return new VBox(spacing, nodes);
    }

    public static Region grow() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Region spacer(double height) {
        Region r = new Region();
        r.setMinHeight(height);
        r.setPrefHeight(height);
        return r;
    }

    public static Button button(String text, String styleClass, String iconName, Color iconColor) {
        Button b = new Button(text);
        b.getStyleClass().add(styleClass);
        if (iconName != null)
            b.setGraphic(Icons.icon(iconName, 16, iconColor));
        b.setGraphicTextGap(8);
        b.setFocusTraversable(false);
        return b;
    }

    public static Button iconButton(String iconName, String tooltip, Color color, String styleClass) {
        Button b = new Button();
        b.setGraphic(Icons.icon(iconName, 17, color));
        b.getStyleClass().addAll("icon-btn", styleClass);
        b.setFocusTraversable(false);
        if (tooltip != null) {
            Tooltip t = new Tooltip(tooltip);
            t.setShowDelay(Duration.millis(350));
            b.setTooltip(t);
        }
        return b;
    }

    public static StackPane iconBubble(String iconName, Color iconColor, String background, double size) {
        StackPane p = new StackPane(Icons.icon(iconName, size * 0.46, iconColor));
        p.getStyleClass().add("icon-bubble");
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        p.setStyle("-fx-background-color: " + background + ";"
                + "-fx-background-radius: " + (size * 0.32) + ";");
        return p;
    }

    public static Label badge(String text, String styleClass) {
        Label l = new Label(text);
        l.getStyleClass().addAll("badge", styleClass);
        return l;
    }

    public static ScrollPane scroll(Node content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        sp.getStyleClass().add("transparent-scroll");
        sp.setPannable(false);
        return sp;
    }

    public static void bindVisible(Node node, ObservableBooleanValue value) {
        node.visibleProperty().bind(value);
        node.managedProperty().bind(value);
    }

    public static void pad(Node node, double top, double right, double bottom, double left) {
        if (node instanceof Region r)
            r.setPadding(new Insets(top, right, bottom, left));
    }

    public static String date(String iso) {
        if (iso == null || iso.length() < 10)
            return "—";
        return iso.substring(0, 10).replace('-', '.');
    }

    public static String ellipsis(String s, int max) {
        if (s == null)
            return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
