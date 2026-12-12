package sfish.ui.pages;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

import javafx.application.Platform;
import javafx.animation.PauseTransition;
import javafx.concurrent.Worker;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import sfish.core.LauncherService;
import sfish.ui.Theme;
import sfish.ui.Ui;

/** 陶瓦联机：下载并启动 Terracotta 组件。 */
public final class TerracottaPage {

    private static final String URL_CNB =
            "https://cnb.cool/HMCL-Terracotta/Terracotta/-/releases/download/v0.4.2/"
                    + "terracotta-0.4.2-windows-x86_64-pkg.tar.gz";
    private static final String URL_GITEE =
            "https://gitee.com/burningtnt/Terracotta/releases/download/v0.4.2/"
                    + "terracotta-0.4.2-windows-x86_64-pkg.tar.gz";

    private static final String ROLE_CSS = """
            .role-selection {
              flex-direction: row !important;
              flex-wrap: nowrap !important;
              align-items: center !important;
              justify-content: center !important;
              gap: 12px !important;
              margin: 18px 0 !important;
            }
            .tile {
              display: grid !important;
              grid-template-columns: auto 1fr !important;
              grid-template-rows: auto auto !important;
              column-gap: 12px !important;
              width: 300px !important;
              height: 96px !important;
              padding: 14px 18px !important;
              border-radius: 12px !important;
              text-align: left !important;
              box-sizing: border-box !important;
            }
            .tile-icon {
              grid-row: 1 / 3 !important;
              font-size: 1.8rem !important;
              margin: 0 !important;
            }
            .tile-title {
              grid-column: 2 !important;
              margin: 0 !important;
              font-size: 1.08rem !important;
            }
            .tile-description {
              grid-column: 2 !important;
              margin: 3px 0 0 0 !important;
              font-size: .72rem !important;
              line-height: 1.25 !important;
              opacity: .75 !important;
            }
            .tile::before { height: 4px !important; }
            """;

    private final LauncherService launcher;
    private final Consumer<String> toast;
    private final VBox root = new VBox(16);
    private final ScrollPane view;
    private final Label status = Ui.label("尚未安装陶瓦联机组件", "hint");
    private final ProgressBar progress = new ProgressBar(0);
    private final Button action = Ui.button("下载并启动", "btn-primary", "download",
            javafx.scene.paint.Color.WHITE);
    private WebView webView;
    private WebEngine engine;
    private final StackPane browserHost = new StackPane();

    public TerracottaPage(LauncherService launcher, Consumer<String> toast) {
        this.launcher = launcher;
        this.toast = toast;

        Label title = Ui.title("陶瓦联机");
        Label sub = Ui.subtitle("点对点联机，不需要公网 IP；由 Terracotta 提供支持");
        VBox head = new VBox(3, title, sub);

        Label note = Ui.label("首次使用会下载约 8 MB 组件，页面会直接嵌入启动器。", "hint");
        note.setWrapText(true);

        progress.setMaxWidth(Double.MAX_VALUE);
        action.setOnAction(e -> installAndLaunch());
        Button open = Ui.button("打开组件目录", "btn-ghost", "folder", Theme.INK_2);
        open.setOnAction(e -> {
            try {
                Path dir = dir();
                Files.createDirectories(dir);
                java.awt.Desktop.getDesktop().open(dir.toFile());
            } catch (Exception ex) {
                toast.accept("无法打开目录：" + ex.getMessage());
            }
        });
        HBox actions = new HBox(9, action, open);
        actions.setAlignment(Pos.CENTER_LEFT);

        browserHost.getStyleClass().add("card");
        browserHost.setPadding(new Insets(6));
        browserHost.setMaxWidth(960);
        browserHost.setVisible(false);
        browserHost.setManaged(false);

        VBox card = new VBox(12, Ui.label("联机组件", "section-title"), note,
                status, progress, actions, browserHost);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(22));
        card.setMaxWidth(1000);

        root.getChildren().addAll(head, card);
        root.setPadding(new Insets(24, 26, 20, 26));
        VBox.setVgrow(card, Priority.NEVER);
        view = Ui.scroll(root);
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        Path exe = findExe();
        status.setText(exe == null ? "尚未安装陶瓦联机组件"
                : "已安装：" + exe.getFileName());
        action.setText(exe == null ? "下载并启动" : "启动陶瓦联机");
    }

    private Path dir() {
        return launcher.dataDir().resolve("terracotta");
    }

    private Path findExe() {
        Path dir = dir();
        if (!Files.isDirectory(dir))
            return null;
        try (var walk = Files.walk(dir)) {
            return walk.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".exe"))
                    .findFirst().orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private void installAndLaunch() {
        Path exe = findExe();
        if (exe != null) {
            launch(exe);
            return;
        }
        action.setDisable(true);
        action.setText("准备中…");
        progress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        status.setText("正在下载陶瓦联机组件…");
        CompletableFuture.runAsync(() -> {
            try {
                Path dir = dir();
                Files.createDirectories(dir);
                Path archive = dir.resolve("terracotta.tar.gz");
                launcher.downloader().download(List.of(URL_CNB, URL_GITEE), archive,
                        null, "Terracotta", (d, t) -> Platform.runLater(() ->
                                progress.setProgress(t > 0 ? (double) d / t : -1)));
                status.setText("正在解压…");
                extractTarGz(archive, dir);
                Path found = findExe();
                if (found == null)
                    throw new IOException("组件中没有找到 exe");
                Platform.runLater(() -> {
                    progress.setProgress(1);
                    status.setText("已安装：" + found.getFileName());
                    action.setText("启动陶瓦联机");
                    action.setDisable(false);
                    launch(found);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    progress.setProgress(0);
                    action.setDisable(false);
                    action.setText("重试下载");
                    status.setText("下载/解压失败：" + e.getMessage());
                    toast.accept("陶瓦联机组件安装失败");
                });
            }
        });
    }

    private void launch(Path exe) {
        status.setText("正在启动内置陶瓦联机…");
        action.setDisable(true);
        CompletableFuture.runAsync(() -> {
            try {
                Path portFile = exe.getParent().resolve("hmcl-port.json");
                Files.deleteIfExists(portFile);
                new ProcessBuilder(exe.toString(), "--hmcl", portFile.toString())
                        .directory(exe.getParent().toFile())
                        .start();

                String port = null;
                for (int i = 0; i < 40; i++) {
                    Thread.sleep(300);
                    if (!Files.isRegularFile(portFile))
                        continue;
                    String json = Files.readString(portFile);
                    var m = java.util.regex.Pattern.compile("\"port\"\\s*:\\s*(\\d+)").matcher(json);
                    if (m.find()) {
                        port = m.group(1);
                        break;
                    }
                }
                if (port == null)
                    throw new IOException("未能读取陶瓦联机端口");
                String url = "http://127.0.0.1:" + port + "/";
                Platform.runLater(() -> {
                    ensureWebView();
                    engine.setJavaScriptEnabled(true);
                    try {
                        Path cssFile = exe.getParent().resolve("sfish-web.css");
                        Files.writeString(cssFile, ROLE_CSS);
                        engine.setUserStyleSheetLocation(cssFile.toUri().toString());
                    } catch (Exception ignored) {
                    }
                    engine.getLoadWorker().stateProperty().addListener((obs, old, now) -> {
                        if (now == Worker.State.SUCCEEDED) {
                            compactRoleButtons();
                            PauseTransition again = new PauseTransition(javafx.util.Duration.millis(700));
                            again.setOnFinished(e -> compactRoleButtons());
                            again.play();
                        }
                    });
                    engine.load(url);
                    browserHost.setVisible(true);
                    browserHost.setManaged(true);
                    webView.setVisible(true);
                    webView.setManaged(true);
                    status.setText("已连接内置陶瓦联机：" + url);
                    action.setDisable(false);
                    action.setText("重新打开陶瓦联机");
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    action.setDisable(false);
                    status.setText("启动失败：" + e.getMessage());
                    toast.accept("陶瓦联机启动失败");
                });
            }
        });
    }

    private void ensureWebView() {
        if (webView != null)
            return;
        webView = new WebView();
        webView.setPrefSize(900, 430);
        webView.setMinHeight(360);
        engine = webView.getEngine();
        browserHost.getChildren().setAll(webView);
    }

    private void compactRoleButtons() {
        if (engine == null)
            return;
        String js = """
                (() => {
                  const row = document.querySelector('.role-selection');
                  if (row) {
                    row.style.setProperty('display', 'flex', 'important');
                    row.style.setProperty('flex-direction', 'row', 'important');
                    row.style.setProperty('flex-wrap', 'nowrap', 'important');
                    row.style.setProperty('align-items', 'center', 'important');
                    row.style.setProperty('justify-content', 'center', 'important');
                    row.style.setProperty('gap', '12px', 'important');
                    row.style.setProperty('margin', '18px 0', 'important');
                  }
                  document.querySelectorAll('.tile').forEach(t => {
                    t.style.setProperty('display', 'grid', 'important');
                    t.style.setProperty('grid-template-columns', 'auto 1fr', 'important');
                    t.style.setProperty('grid-template-rows', 'auto auto', 'important');
                    t.style.setProperty('column-gap', '12px', 'important');
                    t.style.setProperty('width', '300px', 'important');
                    t.style.setProperty('height', '96px', 'important');
                    t.style.setProperty('padding', '14px 18px', 'important');
                    t.style.setProperty('box-sizing', 'border-box', 'important');
                    t.style.setProperty('text-align', 'left', 'important');
                  });
                  document.querySelectorAll('.tile-icon').forEach(e => {
                    e.style.setProperty('grid-row', '1 / 3', 'important');
                    e.style.setProperty('font-size', '1.8rem', 'important');
                    e.style.setProperty('margin', '0', 'important');
                  });
                  document.querySelectorAll('.tile-title').forEach(e => {
                    e.style.setProperty('grid-column', '2', 'important');
                    e.style.setProperty('margin', '0', 'important');
                    e.style.setProperty('font-size', '1.08rem', 'important');
                  });
                  document.querySelectorAll('.tile-description').forEach(e => {
                    e.style.setProperty('grid-column', '2', 'important');
                    e.style.setProperty('margin', '3px 0 0 0', 'important');
                    e.style.setProperty('font-size', '.72rem', 'important');
                    e.style.setProperty('line-height', '1.25', 'important');
                  });
                })();
                """;
        try {
            engine.executeScript(js);
        } catch (Exception ignored) {
        }
    }

    private static void extractTarGz(Path archive, Path dir) throws IOException {
        try (InputStream raw = Files.newInputStream(archive);
             GZIPInputStream gz = new GZIPInputStream(raw)) {
            byte[] header = new byte[512];
            while (true) {
                int read = gz.readNBytes(header, 0, 512);
                if (read < 512)
                    break;
                String name = new String(header, 0, 100, java.nio.charset.StandardCharsets.UTF_8)
                        .replace("\0", "").trim();
                if (name.isEmpty())
                    break;
                long size = 0;
                try {
                    size = Long.parseLong(new String(header, 124, 12,
                            java.nio.charset.StandardCharsets.US_ASCII)
                            .replace("\0", "").trim(), 8);
                } catch (NumberFormatException ignored) {
                }
                Path out = dir.resolve(name).normalize();
                if (!out.startsWith(dir)) {
                    skip(gz, size);
                    continue;
                }
                if (name.endsWith("/")) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    try (OutputStream os = Files.newOutputStream(out)) {
                        copy(gz, os, size);
                    }
                }
                long pad = (512 - (size % 512)) % 512;
                skip(gz, pad);
            }
        }
    }

    private static void copy(InputStream in, OutputStream out, long size) throws IOException {
        byte[] buf = new byte[8192];
        long left = size;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0)
                break;
            out.write(buf, 0, n);
            left -= n;
        }
    }

    private static void skip(InputStream in, long size) throws IOException {
        long left = size;
        while (left > 0) {
            long n = in.skip(left);
            if (n <= 0)
                break;
            left -= n;
        }
    }
}
