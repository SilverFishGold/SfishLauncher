package sfish.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/** 顶部居中的轻提示。 */
public final class Toast {

    private final StackPane layer;
    private HBox current;

    public Toast(StackPane layer) {
        this.layer = layer;
        this.layer.setPickOnBounds(false);
        this.layer.setAlignment(Pos.TOP_CENTER);
        this.layer.setMouseTransparent(true);
    }

    public void show(String message) {
        show(message, false);
    }

    public void show(String message, boolean error) {
        if (message == null || message.isBlank())
            return;
        if (current != null)
            layer.getChildren().remove(current);

        Label text = new Label(message);
        HBox box = new HBox(text);
        box.getStyleClass().add("toast");
        if (error)
            box.getStyleClass().add("error");
        box.setMaxWidth(720);
        box.setMaxHeight(Region.USE_PREF_SIZE);
        box.setMinHeight(Region.USE_PREF_SIZE);
        box.setAlignment(Pos.CENTER);
        StackPane.setMargin(box, new javafx.geometry.Insets(20, 24, 0, 24));

        FadeTransition in = new FadeTransition(Duration.millis(160), box);
        in.setFromValue(0);
        in.setToValue(1);
        FadeTransition out = new FadeTransition(Duration.millis(220), box);
        out.setFromValue(1);
        out.setToValue(0);
        PauseTransition hold = new PauseTransition(Duration.millis(error ? 4200 : 2200));
        SequentialTransition seq = new SequentialTransition(in, hold, out);
        seq.setOnFinished(e -> layer.getChildren().remove(box));

        current = box;
        layer.toFront();
        layer.getChildren().add(box);
        seq.play();
    }
}
