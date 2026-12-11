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
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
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

    private final LauncherService launcher;
    private final Consumer<String> toast;
    private final VBox root = new VBox(16);
    private final Label status = Ui.label("尚未安装陶瓦联机组件", "hint");
    private final ProgressBar progress = new ProgressBar(0);
    private final Button action = Ui.button("下载并启动", "btn-primary", "download",
            javafx.scene.paint.Color.WHITE);

    public TerracottaPage(LauncherService launcher, Consumer<String> toast) {
        this.launcher = launcher;
        this.toast = toast;

        Label title = Ui.title("陶瓦联机");
        Label sub = Ui.subtitle("点对点联机，不需要公网 IP；由 Terracotta 提供支持");
        VBox head = new VBox(3, title, sub);

        Label note = Ui.label("首次使用会下载约 8 MB 组件。启动后按窗口提示创建或加入房间。", "hint");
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

        VBox card = new VBox(12, Ui.label("联机组件", "section-title"), note,
                status, progress, actions);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(22));
        card.setMaxWidth(620);

        root.getChildren().addAll(head, card);
        root.setPadding(new Insets(24, 26, 20, 26));
        VBox.setVgrow(card, Priority.NEVER);
    }

    public Node view() {
        return root;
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
        try {
            new ProcessBuilder(exe.toString())
                    .directory(exe.getParent().toFile())
                    .start();
            status.setText("已启动，请在弹出的窗口创建或加入房间");
        } catch (Exception e) {
            status.setText("启动失败：" + e.getMessage());
            toast.accept("陶瓦联机启动失败");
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
