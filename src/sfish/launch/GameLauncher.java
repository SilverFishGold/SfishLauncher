package sfish.launch;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import sfish.auth.Account;
import sfish.core.Config;
import sfish.install.Installer;
import sfish.util.Args;
import sfish.util.PathUtil;
import sfish.version.VersionJson;

/**
 * 拼装 JVM 命令行并拉起游戏进程。
 * 参数展开逻辑对应 HMCL 的 DefaultLauncher.generateCommandLine。
 */
public final class GameLauncher {

    public static final String VERSION = "1.2.0";
    public static final String BRAND = "SFish";

    private final Config config;

    public GameLauncher(Config config) {
        this.config = config;
    }

    /** 启动器当前使用的 Java；配置了自定义路径时优先使用。 */
    public Path javaExecutable() {
        if (config.javaPath != null && !config.javaPath.isBlank()) {
            Path p = Path.of(config.javaPath.trim());
            if (Files.isDirectory(p)) {
                Path win = p.resolve("bin").resolve("java.exe");
                if (Files.isRegularFile(win))
                    return win;
                Path unix = p.resolve("bin").resolve("java");
                if (Files.isRegularFile(unix))
                    return unix;
            }
            if (Files.isRegularFile(p))
                return p;
        }
        return Path.of(System.getProperty("java.home"), "bin",
                isWindows() ? "java.exe" : "java");
    }

    public String javaVersionLine() {
        return System.getProperty("java.version", "?") + " · "
                + System.getProperty("java.vendor", "Java");
    }

    public Process start(Installer.InstallResult install, Account auth,
                         Consumer<String> log, java.util.function.IntConsumer onExit)
            throws IOException {
        return start(install, auth, log, onExit, javaExecutable());
    }

    /** 使用指定 Java 启动；自动检测/下载的 Java 走这个入口。 */
    public Process start(Installer.InstallResult install, Account auth,
                         Consumer<String> log, java.util.function.IntConsumer onExit,
                         Path javaExe) throws IOException {
        List<String> cmd = buildCommand(install, auth, javaExe);
        log.accept("[SFish] 游戏目录：" + install.gameDir());
        log.accept("[SFish] 启动命令：");
        for (int i = 0; i < cmd.size(); i++)
            log.accept("  " + i + "  " + PathUtil.quoteIfNeeded(cmd.get(i)));

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(install.gameDir().toFile());
        pb.redirectErrorStream(true);
        Process process = pb.start();

        Thread pump = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null)
                    log.accept(line);
            } catch (IOException ignored) {
            }
        }, "sfish-game-log");
        pump.setDaemon(true);
        pump.start();

        Thread waiter = new Thread(() -> {
            try {
                int code = process.waitFor();
                onExit.accept(code);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "sfish-game-wait");
        waiter.setDaemon(true);
        waiter.start();
        return process;
    }

    /** 生成完整命令行（不含 ProcessBuilder 细节）。 */
    public List<String> buildCommand(Installer.InstallResult install, Account auth) {
        return buildCommand(install, auth, javaExecutable());
    }

    public List<String> buildCommand(Installer.InstallResult install, Account auth, Path javaExe) {
        VersionJson v = install.version();
        Map<String, String> cfg = placeholders(install, auth);
        Map<String, Boolean> features = new LinkedHashMap<>();
        boolean customRes = config.width > 0 && config.height > 0;
        features.put("has_custom_resolution", customRes);
        features.put("is_demo_user", false);
        features.put("has_quick_plays_support", false);
        features.put("is_quick_play_singleplayer", false);
        features.put("is_quick_play_multiplayer", false);
        features.put("is_quick_play_realms", false);

        List<String> cmd = new ArrayList<>();
        cmd.add(javaExe.toString());
        cmd.add("-Xms" + Math.min(2048, Math.max(512, config.memoryMb / 4)) + "M");
        cmd.add("-Xmx" + config.memoryMb + "M");
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-Dstdout.encoding=UTF-8");
        cmd.add("-Dstderr.encoding=UTF-8");
        cmd.add("-Dminecraft.launcher.brand=" + BRAND);
        cmd.add("-Dminecraft.launcher.version=" + VERSION);

        for (String extra : splitArgs(config.jvmArgs))
            cmd.add(extra);

        if (v.isLegacy()) {
            cmd.add("-Djava.library.path=" + install.nativesDir().toAbsolutePath());
            cmd.add("-cp");
            cmd.add(cfg.get("${classpath}"));
        } else {
            for (Object arg : v.jvmArguments)
                cmd.addAll(Args.expand(arg, cfg, features));
            if (!cmd.contains("-cp") && !cmd.contains("-classpath") && !cmd.contains("--class-path"))
                cmd.add("-cp");
            if (cmd.get(cmd.size() - 1).equals("-cp"))
                cmd.add(cfg.get("${classpath}"));
            boolean hasLibraryPath = cmd.stream().anyMatch(s -> s.startsWith("-Djava.library.path="));
            if (!hasLibraryPath)
                cmd.add("-Djava.library.path=" + install.nativesDir().toAbsolutePath());
        }

        cmd.add(v.mainClass);

        if (v.isLegacy()) {
            for (String token : v.minecraftArguments.split("\\s+"))
                if (!token.isBlank())
                    cmd.add(Args.replace(token, cfg));
        } else {
            for (Object arg : v.gameArguments)
                cmd.addAll(Args.expand(arg, cfg, features));
        }

        if (customRes) {
            cmd.add("--width");
            cmd.add(String.valueOf(config.width));
            cmd.add("--height");
            cmd.add(String.valueOf(config.height));
        }
        if (config.fullscreen)
            cmd.add("--fullscreen");

        return cmd;
    }

    private Map<String, String> placeholders(Installer.InstallResult install, Account auth) {
        VersionJson v = install.version();
        String sep = java.io.File.pathSeparator;
        Map<String, String> cfg = new LinkedHashMap<>();
        cfg.put("${auth_player_name}", auth.name());
        cfg.put("${auth_session}", auth.session());
        cfg.put("${auth_access_token}", auth.accessToken());
        cfg.put("${auth_uuid}", auth.uuid());
        cfg.put("${auth_type}", auth.userType());
        cfg.put("${user_type}", auth.userType());
        cfg.put("${user_properties}", auth.userProperties());
        cfg.put("${clientid}", auth.clientId());
        cfg.put("${auth_xuid}", auth.xuid());
        cfg.put("${version_name}", v.id);
        cfg.put("${version_type}", v.type == null ? "release" : v.type);
        cfg.put("${profile_name}", "SFish");
        cfg.put("${game_directory}", install.gameDir().toAbsolutePath().toString());
        cfg.put("${assets_directory}", install.assetsDir().toAbsolutePath().toString());
        cfg.put("${assets_index_name}", v.assetIndexId == null ? "legacy" : v.assetIndexId);
        cfg.put("${natives_directory}", install.nativesDir().toAbsolutePath().toString());
        cfg.put("${library_directory}", install.librariesDir().toAbsolutePath().toString());
        cfg.put("${classpath}", String.join(sep, install.classpath()));
        cfg.put("${classpath_separator}", sep);
        cfg.put("${primary_jar}", install.clientJar().toAbsolutePath().toString());
        cfg.put("${launcher_name}", BRAND);
        cfg.put("${launcher_version}", VERSION);
        cfg.put("${resolution_width}", String.valueOf(config.width > 0 ? config.width : 854));
        cfg.put("${resolution_height}", String.valueOf(config.height > 0 ? config.height : 480));
        cfg.put("${game_assets}", install.assetsDir().toAbsolutePath().toString());
        cfg.put("${assets_root}", install.assetsDir().toAbsolutePath().toString());
        cfg.put("${level_name}", "");
        return cfg;
    }

    private static List<String> splitArgs(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank())
            return out;
        for (String s : raw.trim().split("\\s+"))
            if (!s.isBlank())
                out.add(s);
        return out;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
