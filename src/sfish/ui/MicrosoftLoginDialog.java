package sfish.ui;

import java.awt.Desktop;
import java.net.URI;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import sfish.auth.MicrosoftAuth;
import sfish.core.LauncherService;

/** Microsoft 设备码登录浮层。 */
public final class MicrosoftLoginDialog {

    private final LauncherService service;
    private final java.util.function.Consumer<String> toast;
    private final StackPane overlay = new StackPane();
    private final Label codeLabel = new Label("— — —");
    private final Label statusLabel = new Label();
    private final Label urlLabel = new Label();
    private final ProgressIndicator spinner = new ProgressIndicator();
    private final Button retryBtn = new Button("重新获取");
    private String verificationUrl = "https://www.microsoft.com/link";

    public MicrosoftLoginDialog(LauncherService service, java.util.function.Consumer<String> toast) {
        this.service = service;
        this.toast = toast;

        overlay.setVisible(false);
        overlay.setManaged(false);
        overlay.getStyleClass().add("log-scrim");

        Label title = Ui.label("使用 Microsoft 账号登录", "page-title");
        title.setStyle("-fx-font-size: 21px;");
        Label sub = Ui.label("在浏览器中输入下方代码并授权，即可进入正版服务器。", "page-subtitle");
        sub.setWrapText(true);

        codeLabel.getStyleClass().add("login-code");
        codeLabel.setAlignment(Pos.CENTER);
        codeLabel.setMaxWidth(Double.MAX_VALUE);

        urlLabel.getStyleClass().add("link");
        urlLabel.setText("microsoft.com/link");
        urlLabel.setOnMouseClicked(e -> openBrowser());

        Button open = Ui.button("打开登录页面", "btn-primary", "external", javafx.scene.paint.Color.WHITE);
        open.setOnAction(e -> openBrowser());
        Button copy = Ui.button("复制代码", "btn-ghost", "copy", Theme.BRAND);
        copy.setOnAction(e -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(codeLabel.getText());
            Clipboard.getSystemClipboard().setContent(cc);
            toast.accept("登录代码已复制");
        });
        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-text");
        cancel.setOnAction(e -> close());

        statusLabel.getStyleClass().add("hint");
        statusLabel.setWrapText(true);
        spinner.setPrefSize(18, 18);
        spinner.setMaxSize(18, 18);
        spinner.setVisible(false);
        spinner.setManaged(false);

        HBox statusRow = new HBox(8, spinner, statusLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        retryBtn.getStyleClass().add("btn-ghost");
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        retryBtn.setOnAction(e -> start());

        VBox card = new VBox(14, title, sub,
                new Region() {
                    {
                        getStyleClass().add("divider");
                        setMinHeight(1);
                        setPrefHeight(1);
                    }
                },
                codeLabel, urlLabel,
                new HBox(10, open, copy, Ui.grow(), retryBtn),
                statusRow,
                new HBox(10, Ui.grow(), cancel));
        card.getStyleClass().add("card");
        card.setPadding(new Insets(24, 26, 20, 26));
        card.setMaxWidth(500);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(card, Pos.CENTER);

        overlay.getChildren().add(card);
        overlay.setOnMouseClicked(e -> {
            if (e.getTarget() == overlay)
                close();
        });
        service.microsoftStatusProperty().addListener((o, a, b) -> {
            if (b != null && !b.isBlank())
                statusLabel.setText(b);
        });
    }

    public Node node() {
        return overlay;
    }

    public void show() {
        overlay.setVisible(true);
        overlay.setManaged(true);
        overlay.toFront();
        start();
    }

    private void start() {
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        codeLabel.setText("— — —");
        statusLabel.setStyle("");
        statusLabel.setText("正在获取登录代码…");
        spinner.setVisible(true);
        spinner.setManaged(true);
        service.loginMicrosoft(this::showCode, this::success, this::fail);
    }

    private void showCode(MicrosoftAuth.DeviceCode code) {
        verificationUrl = code.completeUri();
        codeLabel.setText(code.userCode());
        urlLabel.setText("microsoft.com/link  ·  代码 " + code.userCode());
        statusLabel.setText("等待你在浏览器中完成授权…（15 分钟内有效）");
        spinner.setVisible(true);
        spinner.setManaged(true);
    }

    private void success() {
        close();
        toast.accept("已登录 Microsoft 账号：" + service.account().name());
    }

    private void fail(String message) {
        spinner.setVisible(false);
        spinner.setManaged(false);
        statusLabel.setText(message == null ? "登录失败" : message);
        statusLabel.setStyle("-fx-text-fill: #E14D5A;");
        retryBtn.setVisible(true);
        retryBtn.setManaged(true);
        toast.accept("正版登录失败：" + message);
    }

    private void openBrowser() {
        try {
            if (Desktop.isDesktopSupported())
                Desktop.getDesktop().browse(URI.create(verificationUrl));
        } catch (Exception e) {
            toast.accept("无法打开浏览器，请手动访问 " + verificationUrl);
        }
    }

    private void close() {
        service.cancelMicrosoftLogin();
        overlay.setVisible(false);
        overlay.setManaged(false);
        spinner.setVisible(false);
        spinner.setManaged(false);
    }
}
