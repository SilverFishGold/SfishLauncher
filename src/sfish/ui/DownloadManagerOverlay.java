package sfish.ui;

import javafx.animation.FadeTransition;
import javafx.animation.TranslateTransition;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import sfish.content.ContentService;
import sfish.core.LauncherService;

/** Steam 式下载管理：点击底部进度条滑出，查看当前游戏/模组下载。 */
public final class DownloadManagerOverlay {

    private final StackPane overlay = new StackPane();
    private final VBox sheet = new VBox(12);
    private final Label gameTask = new Label();
    private final Label gameMeta = new Label();
    private final ProgressBar gameBar = new ProgressBar(0);
    private final Label modTask = new Label();
    private final Label modMeta = new Label();
    private final ProgressBar modBar = new ProgressBar(0);
    private boolean showing;

    public DownloadManagerOverlay(LauncherService service, ContentService content) {
        overlay.getStyleClass().add("log-scrim");
        overlay.setVisible(false);
        overlay.setManaged(false);

        Label title = Ui.label("下载管理", "section-title");
        Label hint = Ui.label("游戏版本、加载器、模组与整合包下载", "caption");
        VBox heading = new VBox(2, title, hint);
        Button close = Ui.iconButton("x", "关闭", Theme.INK_2, "");
        close.setOnAction(e -> hide());
        HBox header = new HBox(8, heading, Ui.grow(), close);
        header.setAlignment(Pos.CENTER_LEFT);

        gameTask.getStyleClass().add("download-title");
        gameMeta.getStyleClass().add("caption");
        gameMeta.setWrapText(true);
        gameBar.setMaxWidth(Double.MAX_VALUE);
        gameBar.progressProperty().bind(service.progressProperty());
        gameTask.textProperty().bind(Bindings.createStringBinding(() -> {
            LauncherService.State s = service.state();
            if (s == LauncherService.State.IDLE)
                return "当前没有游戏下载任务";
            return service.statusProperty().get();
        }, service.stateProperty(), service.statusProperty()));
        gameMeta.textProperty().bind(Bindings.createStringBinding(() -> {
            String d = service.progressDetailProperty().get();
            String sp = service.speedProperty().get();
            String base = d == null ? "" : d;
            if (sp != null && !sp.isBlank())
                base = base.isBlank() ? sp : base + " · " + sp;
            return base;
        }, service.progressDetailProperty(), service.speedProperty()));

        VBox gameCard = card("游戏 / 加载器下载", gameTask, gameBar, gameMeta);

        modTask.getStyleClass().add("download-title");
        modMeta.getStyleClass().add("caption");
        modMeta.setWrapText(true);
        modBar.setMaxWidth(Double.MAX_VALUE);
        modBar.progressProperty().bind(content.progressProperty());
        modTask.textProperty().bind(Bindings.createStringBinding(() -> {
            if (content.downloadingProperty().get())
                return "正在下载模组";
            String s = content.statusProperty().get();
            return s == null || s.isBlank() ? "当前没有模组下载任务" : s;
        }, content.downloadingProperty(), content.statusProperty()));
        modMeta.textProperty().bind(content.progressTextProperty());

        VBox modCard = card("模组下载", modTask, modBar, modMeta);

        VBox body = new VBox(10, gameCard, modCard);
        sheet.getStyleClass().add("log-sheet");
        sheet.setPadding(new Insets(16, 22, 16, 22));
        sheet.setMaxWidth(720);
        sheet.setPrefWidth(680);
        sheet.getChildren().addAll(header, body);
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
    }

    private VBox card(String title, Label task, ProgressBar bar, Label meta) {
        Label head = Ui.label(title, "card-title");
        VBox box = new VBox(7, head, task, bar, meta);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(14, 16, 14, 16));
        VBox.setVgrow(box, Priority.NEVER);
        return box;
    }

    public Node node() {
        return overlay;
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
        FadeTransition fade = new FadeTransition(Duration.millis(150), overlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        TranslateTransition slide = new TranslateTransition(Duration.millis(180), sheet);
        slide.setFromY(40);
        slide.setToY(0);
        fade.play();
        slide.play();
        overlay.requestFocus();
    }

    public void hide() {
        if (!showing)
            return;
        showing = false;
        FadeTransition fade = new FadeTransition(Duration.millis(120), overlay);
        fade.setFromValue(1);
        fade.setToValue(0);
        fade.setOnFinished(e -> {
            overlay.setVisible(false);
            overlay.setManaged(false);
        });
        fade.play();
    }
}
