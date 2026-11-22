package sfish;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;
import sfish.core.LauncherService;
import sfish.ui.MainWindow;
import sfish.ui.Screenshot;

/** SFish 的 JavaFX 应用入口。 */
public final class SfishApp extends Application {

    @Override
    public void start(Stage stage) {
        LauncherService service = new LauncherService();
        MainWindow window = new MainWindow(stage, service);
        window.installScene();

        String page = null;
        String shot = null;
        boolean login = false;
        for (String raw : getParameters().getRaw()) {
            if (raw.startsWith("--page="))
                page = raw.substring("--page=".length());
            else if (raw.startsWith("--screenshot="))
                shot = raw.substring("--screenshot=".length());
            else if (raw.equals("--login"))
                login = true;
        }
        if (page != null)
            window.openPage(page);

        stage.show();
        stage.centerOnScreen();
        if (shot == null)
            window.playIntro();
        if (login)
            window.openMicrosoftLoginDialog();

        if (shot != null) {
            final String path = shot;
            final Scene scene = stage.getScene();
            PauseTransition wait = new PauseTransition(Duration.seconds(4));
            wait.setOnFinished(e -> {
                Screenshot.save(scene, path, 16, 16, 1140, 720);
                Platform.exit();
            });
            wait.play();
        }
    }
}
