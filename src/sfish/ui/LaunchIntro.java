package sfish.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

/** 启动动画：底部海面 → 鱼跃出 → 鱼放大变为启动器。 */
public final class LaunchIntro {

    private final StackPane overlay = new StackPane();
    private final VBox logo;
    private Runnable onFinished;
    private SequentialTransition timeline;
    private boolean finished;

    public LaunchIntro() {
        overlay.setStyle("-fx-background-color: linear-gradient(to bottom, #F7FAFF, #EAF2FF);");
        overlay.setPickOnBounds(true);

        Region sea = new Region();
        sea.setStyle("-fx-background-color: linear-gradient(to bottom,"
                + " rgba(47,107,255,0.18), #2F6BFF 48%, #0E2F73);");
        sea.prefHeightProperty().bind(overlay.heightProperty().multiply(0.56));
        sea.setMaxWidth(Double.MAX_VALUE);
        StackPane.setAlignment(sea, Pos.BOTTOM_CENTER);

        Circle b1 = bubble(8, 0.32, -220, -150);
        Circle b2 = bubble(5, 0.45, -80, -90);
        Circle b3 = bubble(11, 0.22, 160, -190);
        Circle b4 = bubble(6, 0.38, 250, -120);

        StackPane fish = new StackPane(Icons.fish(42));
        fish.setPrefSize(76, 76);
        fish.setMinSize(76, 76);
        fish.setMaxSize(76, 76);
        fish.setStyle("-fx-background-color: linear-gradient(to bottom right, #2F6BFF, #6FA8FF);"
                + " -fx-background-radius: 26;");

        Label title = new Label("SFish");
        title.getStyleClass().add("intro-title");
        Label sub = new Label("MINECRAFT LAUNCHER");
        sub.getStyleClass().add("intro-sub");
        logo = new VBox(10, fish, title, sub);
        logo.setAlignment(Pos.CENTER);
        logo.setTranslateY(300);
        logo.setOpacity(0);

        overlay.getChildren().addAll(sea, b1, b2, b3, b4, logo);
        overlay.setOnMouseClicked(e -> finish());
    }

    private Circle bubble(double radius, double opacity, double x, double y) {
        Circle c = new Circle(radius, Color.web("#FFFFFF", opacity));
        c.setTranslateX(x);
        c.setTranslateY(y);
        return c;
    }

    public Node node() {
        return overlay;
    }

    public void play(Runnable onFinished) {
        this.onFinished = onFinished;
        FadeTransition appear = new FadeTransition(Duration.millis(140), logo);
        appear.setFromValue(0);
        appear.setToValue(1);
        TranslateTransition jump = new TranslateTransition(Duration.millis(560), logo);
        jump.setFromY(300);
        jump.setToY(-12);
        jump.setInterpolator(Interpolator.SPLINE(0.18, 0.82, 0.28, 1));
        ScaleTransition pop = new ScaleTransition(Duration.millis(560), logo);
        pop.setFromX(0.72);
        pop.setFromY(0.72);
        pop.setToX(1);
        pop.setToY(1);
        ParallelTransition rise = new ParallelTransition(appear, jump, pop);
        PauseTransition hold = new PauseTransition(Duration.millis(220));
        // 原来是 11 倍缩放，文字和 DropShadow 会逐帧重新栅格化，容易掉帧。
        ScaleTransition expand = new ScaleTransition(Duration.millis(240), logo);
        expand.setToX(2.15);
        expand.setToY(2.15);
        expand.setInterpolator(Interpolator.EASE_BOTH);
        FadeTransition vanish = new FadeTransition(Duration.millis(240), logo);
        vanish.setToValue(0);
        ParallelTransition burst = new ParallelTransition(expand, vanish);
        timeline = new SequentialTransition(rise, hold, burst);
        timeline.setOnFinished(e -> finish());
        timeline.play();
    }

    private void finish() {
        if (finished)
            return;
        finished = true;
        if (timeline != null)
            timeline.stop();
        if (onFinished != null)
            onFinished.run();
    }
}
