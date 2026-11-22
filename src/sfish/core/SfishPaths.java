package sfish.core;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 启动器目录布局。
 *
 * <pre>
 * &lt;home&gt;/
 *   data/  sfish.properties, versions/, libraries/, assets/, natives/, game/, logs/
 *   lib/   JavaFX 运行库
 * </pre>
 */
public final class SfishPaths {

    private SfishPaths() {
    }

    /** -Dsfish.home > jpackage 启动器路径 > jar 所在目录 > 当前工作目录。 */
    public static Path home() {
        String prop = System.getProperty("sfish.home");
        if (prop != null && !prop.isBlank())
            return Path.of(prop).toAbsolutePath().normalize();

        // jpackage 启动器会注入该属性，指向 SFish.exe 的完整路径。
        // 用它定位安装目录，不能依赖工作目录（安装器可能从临时目录启动）。
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path exe = Path.of(appPath);
            if (exe.getParent() != null)
                return exe.getParent().toAbsolutePath().normalize();
        }

        try {
            Path loc = Path.of(SfishPaths.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(loc) && loc.toString().toLowerCase().endsWith(".jar")) {
                Path parent = loc.getParent();
                if (parent != null && parent.getFileName() != null
                        && "app".equals(parent.getFileName().toString()))
                    return parent.getParent().toAbsolutePath().normalize();
                return parent == null ? loc.toAbsolutePath().normalize()
                        : parent.toAbsolutePath().normalize();
            }
        } catch (URISyntaxException | RuntimeException ignored) {
        }
        return Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
    }

    public static Path dataDir() {
        return home().resolve("data");
    }

    public static Path configFile() {
        return dataDir().resolve("sfish.properties");
    }

    public static Path manifestCache() {
        return dataDir().resolve("cache").resolve("version_manifest.json");
    }

    public static Path gameDir(Config cfg) {
        if (cfg != null && cfg.gameDir != null && !cfg.gameDir.isBlank())
            return Path.of(cfg.gameDir).toAbsolutePath().normalize();
        return dataDir().resolve("game");
    }
}
