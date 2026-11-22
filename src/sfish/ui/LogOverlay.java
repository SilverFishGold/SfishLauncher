package sfish.ui;

import javafx.animation.FadeTransition;
import javafx.animation.TranslateTransition;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import sfish.core.LauncherService;

/** 从底部滑出的运行日志面板。 */
public final class LogOverlay {

    private final StackPane overlay = new StackPane();
    private final VBox sheet = new VBox(10);
    private final TextArea area = new TextArea();
    private boolean showing;

    public LogOverlay(LauncherService service, Toast toast) {
        overlay.getStyleClass().add("log-scrim");
        overlay.setVisible(false);
        overlay.setManaged(false);

        Label title = Ui.label("运行日志", "section-title");
        Label hint = Ui.label("游戏与下载的实时输出", "caption");
        VBox heading = new VBox(2, title, hint);

        Button copy = Ui.iconButton("copy", "复制全部", Theme.INK_2, "");
        copy.setOnAction(e -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(area.getText());
            Clipboard.getSystemClipboard().setContent(cc);
            toast.show("日志已复制");
        });
        Button clear = Ui.iconButton("trash", "清空显示", Theme.INK_2, "");
        clear.setOnAction(e -> area.clear());
        Button close = Ui.iconButton("x", "关闭", Theme.INK_2, "");
        close.setOnAction(e -> hide());

        HBox header = new HBox(8, heading, Ui.grow(), copy, clear, close);
        header.setAlignment(Pos.CENTER_LEFT);

        area.getStyleClass().add("log-area");
        area.setEditable(false);
        area.setWrapText(false);
        area.setPrefRowCount(18);
        VBox.setVgrow(area, Priority.ALWAYS);
        area.setText(String.join("\n", service.logs()));
        area.setScrollTop(Double.MAX_VALUE);

        sheet.getStyleClass().add("log-sheet");
        sheet.setPadding(new Insets(16, 22, 14, 22));
        sheet.setMaxHeight(430);
        sheet.setPrefHeight(430);
        sheet.getChildren().addAll(header, area);
        StackPane.setAlignment(sheet, Pos.BOTTOM_CENTER);

        overlay.getChildren().add(sheet);
        overlay.setOnMouseClicked(e -> {
            if (e.getTarget() == overlay)
                hide();
        });
        overlay.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE)
                hide();
        });

        service.logs().addListener((ListChangeListener<String>) c -> {
            while (c.next()) {
                if (c.wasAdded()) {
                    for (String line : c.getAddedSubList())
                        area.appendText(line + "\n");
                    area.setScrollTop(Double.MAX_VALUE);
                } else if (c.wasRemoved()) {
                    area.setText(String.join("\n", service.logs()));
                }
            }
        });
    }

    public Node node() {
        return overlay;
    }

    public boolean isShowing() {
        return showing;
    }

    public void toggle() {
        if (showing)
            hide();
        else
            show();
    }

    public void show() {
        if (showing)
            return;
        showing = true;
        overlay.setVisible(true);
        overlay.setManaged(true);
        overlay.toFront();
        overlay.setOpacity(0);
        sheet.setTranslateY(40);

        FadeTransition fade = new FadeTransition(Duration.millis(160), overlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        TranslateTransition slide = new TranslateTransition(Duration.millis(190), sheet);
        slide.setFromY(40);
        slide.setToY(0);
        fade.play();
        slide.play();
        overlay.requestFocus();
        area.setScrollTop(Double.MAX_VALUE);
    }

    public void hide() {
        if (!showing)
            return;
        showing = false;
        FadeTransition fade = new FadeTransition(Duration.millis(140), overlay);
        fade.setFromValue(1);
        fade.setToValue(0);
        fade.setOnFinished(e -> {
            overlay.setVisible(false);
            overlay.setManaged(false);
        });
        fade.play();
    }
}
