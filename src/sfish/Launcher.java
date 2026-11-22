package sfish;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javafx.application.Application;
import sfish.core.SfishPaths;

/**
 * SFish 启动入口。
 * 用独立的主类调用 Application.launch，确保从 classpath 启动时 JavaFX 能正确初始化。
 */
public final class Launcher {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Launcher() {
    }

    public static void main(String[] args) {
        // 优先硬件渲染，驱动异常时由 JavaFX 回退软件渲染；强制 sw 会明显卡顿。
        System.setProperty("prism.order", "d3d,sw");

        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            error.printStackTrace();
            try {
                Path log = SfishPaths.dataDir().resolve("logs").resolve("crash.log");
                Files.createDirectories(log.getParent());
                Files.writeString(log,
                        "[" + LocalDateTime.now().format(TIME) + "] thread=" + thread.getName()
                                + "\n" + stack(error) + "\n\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception ignored) {
            }
        });
        Application.launch(SfishApp.class, args);
    }

    private static String stack(Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append(error).append('\n');
        for (StackTraceElement e : error.getStackTrace())
            sb.append("    at ").append(e).append('\n');
        Throwable cause = error.getCause();
        if (cause != null) {
            sb.append("Caused by: ").append(cause).append('\n');
            for (StackTraceElement e : cause.getStackTrace())
                sb.append("    at ").append(e).append('\n');
        }
        return sb.toString();
    }
}
