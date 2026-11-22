package sfish;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import sfish.auth.Account;
import sfish.core.Config;
import sfish.core.SfishPaths;
import sfish.install.Installer;
import sfish.launch.GameLauncher;
import sfish.net.Downloader;
import sfish.net.Mirror;
import sfish.util.PathUtil;
import sfish.version.VersionJson;
import sfish.version.VersionManifest;

/**
 * 无界面自检 / 命令行安装器。
 *
 * <pre>
 *   java ... sfish.SfCli install 1.20.1
 *   java ... sfish.SfCli install 1.20.1 --launch
 *   java ... sfish.SfCli list
 * </pre>
 */
public final class SfCli {

    private static final String MANIFEST =
            "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: sfish.SfCli <install|list> [version] [--launch]");
            return;
        }
        Mirror mirror = new Mirror(Mirror.Source.AUTO);
        Downloader downloader = new Downloader(msg -> System.out.println("[net] " + msg));
        Installer installer = new Installer(SfishPaths.dataDir(), mirror, downloader);

        String cmd = args[0].toLowerCase(Locale.ROOT);
        if ("list".equals(cmd)) {
            System.out.println("已安装：" + installer.installedIds());
            return;
        }
        if (!"install".equals(cmd) || args.length < 2) {
            System.out.println("usage: sfish.SfCli install <version> [--launch]");
            return;
        }
        String id = args[1];
        boolean launch = List.of(args).contains("--launch");

        String manifestJson = downloader.fetchText(mirror.candidates(MANIFEST));
        VersionManifest manifest = VersionManifest.parse(manifestJson);
        VersionManifest.Entry entry = manifest.find(id);
        if (entry == null) {
            System.out.println("找不到版本 " + id);
            return;
        }

        String json = downloader.fetchText(mirror.candidates(entry.url));
        VersionJson v = VersionJson.parse(json);
        System.out.println("版本 " + v.id + " · " + v.typeLabel() + " · Java " + v.javaMajor
                + "+ · " + v.libraries.size() + " 个依赖");

        long start = System.currentTimeMillis();
        Installer.Listener listener = new Installer.Listener() {
            @Override
            public void stage(String stage) {
                System.out.println("[stage] " + stage);
            }

            @Override
            public void progress(int done, int total, long doneBytes, long totalBytes,
                                 String current) {
                if (total > 0)
                    System.out.printf("\r[%d/%d] %d%%  %s / %s   %s          ", done, total,
                            totalBytes > 0 ? doneBytes * 100 / totalBytes : 0,
                            PathUtil.humanSize(doneBytes), PathUtil.humanSize(totalBytes),
                            current);
            }

            @Override
            public void log(String line) {
                System.out.println("\n[log] " + line);
            }
        };

        Path gameDir = SfishPaths.dataDir().resolve("game");
        Installer.InstallResult result = installer.install(json, v, gameDir, listener);
        System.out.println("\n安装完成，用时 "
                + ((System.currentTimeMillis() - start) / 1000) + "s");
        System.out.println("classpath: " + result.classpath().size() + " 项");

        if (launch) {
            Config cfg = Config.load(SfishPaths.configFile());
            cfg.username = "Tester";
            cfg.memoryMb = 2048;
            GameLauncher gl = new GameLauncher(cfg);
            Account account = Account.offline(cfg.username);
            System.out.println("Java: " + gl.javaExecutable());
            System.out.println("命令：");
            for (String s : gl.buildCommand(result, account))
                System.out.println("  " + s);

            Process p = gl.start(result, account,
                    line -> System.out.println("[game] " + line),
                    code -> System.out.println("[game] exit=" + code));
            Thread.sleep(20000);
            System.out.println("游戏进程存活：" + p.isAlive());
            if (p.isAlive())
                p.destroy();
        }

        Path log = SfishPaths.dataDir().resolve("cli-last.json");
        Files.createDirectories(log.getParent());
        Files.writeString(log, "{\"version\":\"" + v.id + "\"}", StandardCharsets.UTF_8);
    }
}
