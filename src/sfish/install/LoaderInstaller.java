package sfish.install;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import sfish.net.Downloader;
import sfish.net.HttpJson;
import sfish.util.MiniJson;
import sfish.version.VersionJson;

/**
 * 模组加载器安装：Fabric / Quilt 使用官方 meta profile JSON，
 * Forge 运行官方 installer 后再补全依赖。加载器版本默认取最新稳定 / 推荐版。
 */
public final class LoaderInstaller {

    public record Result(String id, VersionJson version, String loaderVersion) {
    }

    private final Installer installer;
    private final Downloader downloader;
    private final Path dataDir;
    private final Path javaExe;

    public LoaderInstaller(Installer installer, Downloader downloader, Path dataDir, Path javaExe) {
        this.installer = installer;
        this.downloader = downloader;
        this.dataDir = dataDir;
        this.javaExe = javaExe;
    }

    public Result install(LoaderType type, String gameVersion, VersionJson parent,
                          Path gameDir, Installer.Listener l) throws Exception {
        return install(type, gameVersion, null, parent, gameDir, l);
    }

    /** loaderVersion 为空时自动取最新稳定 / 推荐版；整合包可指定精确版本。 */
    public Result install(LoaderType type, String gameVersion, String loaderVersion,
                          VersionJson parent, Path gameDir, Installer.Listener l) throws Exception {
        return switch (type) {
            case FABRIC, QUILT -> installProfile(type, gameVersion, loaderVersion, parent, gameDir, l);
            case FORGE -> installForge(gameVersion, loaderVersion, parent, gameDir, l);
            case NEOFORGE -> installNeoForge(gameVersion, loaderVersion, parent, gameDir, l);
            case NONE -> new Result(gameVersion, parent, "");
        };
    }

    // ---------- Fabric / Quilt ----------

    private Result installProfile(LoaderType type, String gameVersion, String requested,
                                  VersionJson parent, Path gameDir, Installer.Listener l)
            throws Exception {
        String loader = requested == null || requested.isBlank()
                ? latestProfileVersion(type, gameVersion) : requested;
        String base = type == LoaderType.FABRIC
                ? "https://meta.fabricmc.net/v2/versions/loader/"
                : "https://meta.quiltmc.org/v3/versions/loader/";
        String url = base + enc(gameVersion) + "/" + enc(loader) + "/profile/json";
        HttpJson.Response r = HttpJson.get(url, Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException(type.label + " " + loader
                    + " profile 获取失败（HTTP " + r.status() + "）");

        String json = r.body();
        VersionJson child = VersionJson.parse(json);
        String id = child.id;
        if (id == null || id.isBlank())
            id = type.label.toLowerCase() + "-loader-" + loader + "-" + gameVersion;
        VersionJson merged = VersionJson.merge(parent, child);

        l.stage("安装 " + type.label + " " + loader);
        l.log("[加载器] " + type.label + " " + loader + " → " + id);
        installer.install(json, merged, gameDir, l);
        return new Result(id, merged, loader);
    }

    private String latestProfileVersion(LoaderType type, String gameVersion) throws IOException {
        String url = type == LoaderType.FABRIC
                ? "https://meta.fabricmc.net/v2/versions/loader/" + enc(gameVersion)
                : "https://meta.quiltmc.org/v3/versions/loader/" + enc(gameVersion);
        HttpJson.Response r = HttpJson.get(url, Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException("无法获取 " + type.label + " 版本列表（HTTP " + r.status() + "）");
        List<Object> list = MiniJson.parseArray(r.body());
        String first = null;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            Map<String, Object> loader = MiniJson.map(m, "loader");
            String v = MiniJson.str(loader, "version");
            if (v == null)
                continue;
            if (first == null)
                first = v;
            if (MiniJson.bool(loader, "stable"))
                return v;
        }
        if (first == null)
            throw new IOException("该游戏版本没有可用的 " + type.label + " 加载器");
        return first;
    }

    // ---------- Forge ----------

    private Result installForge(String gameVersion, String requested,
                                VersionJson parent, Path gameDir, Installer.Listener l)
            throws Exception {
        String loader = requested == null || requested.isBlank()
                ? forgePromo(gameVersion) : requested;
        String full = gameVersion + "-" + loader;
        String url = "https://maven.minecraftforge.net/net/minecraftforge/forge/"
                + enc(full) + "/forge-" + enc(full) + "-installer.jar";
        Path cache = dataDir.resolve("cache").resolve("forge");
        Files.createDirectories(cache);
        Path jar = cache.resolve("forge-" + full + "-installer.jar");
        l.stage("下载 Forge 安装器 " + loader);
        downloader.download(List.of(url), jar, null, "Forge installer " + full, (d, t) -> {
        });

        ensureLauncherProfiles();
        l.stage("运行 Forge 安装器（可能需要几分钟）");
        List<String> cmd = List.of(javaExe.toString(), "-jar", jar.toString(),
                "--installClient", dataDir.toString());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dataDir.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null)
                l.log("[Forge] " + line);
        }
        int code = p.waitFor();
        if (code != 0)
            throw new IOException("Forge 安装器退出码 " + code);

        Path versionDir = findForgeVersion(gameVersion, loader);
        if (versionDir == null)
            throw new IOException("Forge 安装完成，但没有找到生成的版本目录");
        String id = versionDir.getFileName().toString();
        String raw = Files.readString(versionDir.resolve(id + ".json"), StandardCharsets.UTF_8);
        VersionJson child = VersionJson.parse(raw);
        VersionJson merged = VersionJson.merge(parent, child);
        l.stage("补全 Forge 依赖");
        installer.install(raw, merged, gameDir, l);
        return new Result(id, merged, loader);
    }

    private String forgePromo(String gameVersion) throws IOException {
        HttpJson.Response r = HttpJson.get(
                "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json",
                Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException("无法获取 Forge 版本信息（HTTP " + r.status() + "）");
        Map<String, Object> promos = MiniJson.map(MiniJson.parseObject(r.body()), "promos");
        String v = MiniJson.str(promos, gameVersion + "-recommended");
        if (v == null || v.isBlank())
            v = MiniJson.str(promos, gameVersion + "-latest");
        if (v == null || v.isBlank())
            throw new IOException("Forge 没有适配 " + gameVersion + " 的版本");
        return v;
    }

    // ---------- NeoForge ----------

    private Result installNeoForge(String gameVersion, String requested,
                                   VersionJson parent, Path gameDir, Installer.Listener l)
            throws Exception {
        boolean legacy = "1.20.1".equals(gameVersion);
        String loader = requested == null || requested.isBlank()
                ? neoForgeVersion(gameVersion) : requested;
        if (legacy && loader.startsWith(gameVersion + "-"))
            loader = loader.substring(gameVersion.length() + 1);

        Path existing = findNeoForgeVersion(gameVersion, loader);
        if (existing != null) {
            String installedId = existing.getFileName().toString();
            if (installer.isInstalled(installedId)) {
                String raw = Files.readString(existing.resolve(installedId + ".json"),
                        StandardCharsets.UTF_8);
                VersionJson child = VersionJson.parse(raw);
                l.stage("NeoForge 已在本地，直接复用");
                l.log("[NeoForge] 复用 " + installedId);
                return new Result(installedId, VersionJson.merge(parent, child), loader);
            }
        }

        String full = legacy ? gameVersion + "-" + loader : loader;
        String path = legacy
                ? "net/neoforged/forge/" + full + "/forge-" + full + "-installer.jar"
                : "net/neoforged/neoforge/" + loader + "/neoforge-" + loader + "-installer.jar";
        String official = "https://maven.neoforged.net/releases/" + path;
        String bmcl = "https://bmclapi2.bangbang93.com/maven/" + path;
        Path cache = dataDir.resolve("cache").resolve("neoforge");
        Files.createDirectories(cache);
        Path jar = cache.resolve("neoforge-" + full + "-installer.jar");
        l.stage("下载 NeoForge 安装器 " + loader);
        if (copyBundled(loader, "installer.jar", jar)) {
            l.log("[NeoForge] 使用内置安装器 " + loader);
        } else {
            downloader.download(List.of(bmcl, official), jar, null, "NeoForge installer " + full,
                    (d, t) -> {
                    });
        }
        prefetchNeoForgeLibraries(jar, loader, l);

        ensureLauncherProfiles();
        l.stage("运行 NeoForge 安装器（可能需要几分钟）");
        ProcessBuilder pb = new ProcessBuilder(javaExe.toString(), "-jar", jar.toString(),
                "--installClient", dataDir.toString());
        pb.directory(dataDir.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null)
                l.log("[NeoForge] " + line);
        }
        int code = p.waitFor();
        if (code != 0)
            throw new IOException("NeoForge 安装器退出码 " + code);

        Path versionDir = findNeoForgeVersion(gameVersion, loader);
        if (versionDir == null)
            throw new IOException("NeoForge 安装完成，但没有找到生成的版本目录");
        String id = versionDir.getFileName().toString();
        String raw = Files.readString(versionDir.resolve(id + ".json"), StandardCharsets.UTF_8);
        VersionJson child = VersionJson.parse(raw);
        VersionJson merged = VersionJson.merge(parent, child);
        l.stage("补全 NeoForge 依赖");
        installer.install(raw, merged, gameDir, l);
        return new Result(id, merged, loader);
    }

    private String neoForgeVersion(String gameVersion) throws IOException {
        boolean legacy = "1.20.1".equals(gameVersion);
        String artifact = legacy ? "forge" : "neoforge";
        String prefix = legacy ? gameVersion + "-" : neoPrefix(gameVersion) + ".";
        String fallback = switch (gameVersion) {
            case "1.20.1" -> "47.1.106";
            case "1.20.2" -> "20.2.86";
            case "1.20.4" -> "20.4.237";
            case "1.20.6" -> "20.6.119";
            case "1.21" -> "21.0.167";
            case "1.21.1" -> "21.1.80";
            case "26.1" -> "26.1.2.128";
            case "26.3" -> "26.3.0.115";
            default -> null;
        };
        if (fallback != null)
            return fallback;
        try {
            String meta = "net/neoforged/" + artifact + "/maven-metadata.xml";
            HttpJson.Response r = null;
            for (String base : List.of("https://bmclapi2.bangbang93.com/maven/",
                    "https://maven.neoforged.net/releases/")) {
                try {
                    HttpJson.Response candidate = HttpJson.get(base + meta,
                            Map.of("Accept", "application/xml"));
                    if (candidate.ok()) {
                        r = candidate;
                        break;
                    }
                } catch (Exception ignored) {
                }
            }
            if (r != null) {
                Matcher m = Pattern.compile("<version>([^<]+)</version>").matcher(r.body());
                String best = null;
                while (m.find()) {
                    String v = m.group(1).trim();
                    if (!v.startsWith(prefix) || v.contains("beta"))
                        continue;
                    if (best == null || compareVersion(v, best) > 0)
                        best = v;
                }
                if (best != null)
                    return legacy ? best.substring(gameVersion.length() + 1) : best;
            }
        } catch (Exception ignored) {
        }
        throw new IOException("NeoForge 没有适配 " + gameVersion + " 的版本");
    }

    private static String neoPrefix(String gameVersion) {
        String[] p = gameVersion.split("\\.");
        if (p.length < 2)
            return gameVersion;
        // 旧版 1.x：1.21.1 -> 21.1；新版 26.3 本身就是 NeoForge 前缀。
        if (!"1".equals(p[0]))
            return gameVersion;
        return p[1] + "." + (p.length > 2 ? p[2] : "0");
    }

    private static int compareVersion(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length && !x[i].isBlank() ? Integer.parseInt(x[i]) : 0;
            int yi = i < y.length && !y[i].isBlank() ? Integer.parseInt(y[i]) : 0;
            if (xi != yi)
                return Integer.compare(xi, yi);
        }
        return 0;
    }

    private Path findNeoForgeVersion(String gameVersion, String loader) throws IOException {
        Path versions = dataDir.resolve("versions");
        if (!Files.isDirectory(versions))
            return null;
        List<Path> candidates = new ArrayList<>();
        try (var ds = Files.newDirectoryStream(versions)) {
            for (Path dir : ds) {
                if (!Files.isDirectory(dir))
                    continue;
                String id = dir.getFileName().toString().toLowerCase();
                Path json = dir.resolve(dir.getFileName() + ".json");
                if (!Files.isRegularFile(json))
                    continue;
                if (loader != null && !id.contains(loader.toLowerCase()))
                    continue;
                try {
                    VersionJson v = VersionJson.parse(Files.readString(json, StandardCharsets.UTF_8));
                    if (v.inheritsFrom == null || gameVersion.equals(v.inheritsFrom))
                        candidates.add(dir);
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (candidates.isEmpty())
            return null;
        candidates.sort(Comparator.comparingLong(p -> p.toFile().lastModified()));
        return candidates.get(candidates.size() - 1);
    }

    private void prefetchNeoForgeLibraries(Path jar, String loader, Installer.Listener l) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            List<Object> libs = new ArrayList<>();
            for (String name : new String[]{"version.json", "install_profile.json"}) {
                ZipEntry entry = zip.getEntry(name);
                if (entry == null)
                    continue;
                String json = new String(zip.getInputStream(entry).readAllBytes(),
                        StandardCharsets.UTF_8);
                libs.addAll(MiniJson.list(MiniJson.parseObject(json), "libraries"));
            }
            if (libs.isEmpty())
                return;
            Path root = dataDir.resolve("libraries");
            int done = 0;
            for (Object o : libs) {
                if (!(o instanceof Map<?, ?>))
                    continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> lib = (Map<String, Object>) o;
                Map<String, Object> artifact = MiniJson.map(MiniJson.map(lib, "downloads"), "artifact");
                String path = MiniJson.str(artifact, "path");
                String url = MiniJson.str(artifact, "url");
                if (path == null || path.isBlank() || url == null || url.isBlank())
                    continue;
                Path target = root.resolve(path).normalize();
                if (!target.startsWith(root))
                    continue;
                if (Files.isRegularFile(target))
                    continue;
                if (copyBundled(loader, "libraries/" + path, target))
                    continue;
                String bmcl = url.replace("https://maven.neoforged.net/releases/",
                        "https://bmclapi2.bangbang93.com/maven/");
                l.stage("预置 NeoForge 依赖 " + (++done) + "/" + libs.size());
                try {
                    downloader.download(List.of(bmcl, url), target,
                            MiniJson.str(artifact, "sha1"), target.getFileName().toString(),
                            (d, t) -> {
                            });
                } catch (Exception e) {
                    l.log("[NeoForge] 依赖预置失败：" + target.getFileName() + " " + e.getMessage());
                }
            }
        } catch (Exception e) {
            l.log("[NeoForge] 无法预置依赖，安装器将继续：" + e.getMessage());
        }
    }

    /** 复制随启动器打包的 NeoForge 安装器/依赖；只对内置版本生效。 */
    private static boolean copyBundled(String loader, String relative, Path target) {
        String res = "/bundled/neoforge/" + loader + "/" + relative;
        try (var in = LoaderInstaller.class.getResourceAsStream(res)) {
            if (in == null)
                return false;
            Files.createDirectories(target.getParent());
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void ensureLauncherProfiles() throws IOException {
        Path file = dataDir.resolve("launcher_profiles.json");
        if (Files.isRegularFile(file))
            return;
        Files.createDirectories(dataDir);
        Files.writeString(file,
                "{\"profiles\":{},\"settings\":{},\"version\":3}",
                StandardCharsets.UTF_8);
    }

    private Path findForgeVersion(String gameVersion, String loader) throws IOException {
        Path versions = dataDir.resolve("versions");
        if (!Files.isDirectory(versions))
            return null;
        List<Path> candidates = new ArrayList<>();
        try (var ds = Files.newDirectoryStream(versions)) {
            for (Path dir : ds) {
                if (!Files.isDirectory(dir))
                    continue;
                String id = dir.getFileName().toString();
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json))
                    continue;
                try {
                    VersionJson v = VersionJson.parse(Files.readString(json, StandardCharsets.UTF_8));
                    if (gameVersion.equals(v.inheritsFrom)
                            && id.toLowerCase().contains("forge")
                            && (loader == null || id.contains(loader)))
                        candidates.add(dir);
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (candidates.isEmpty())
            return null;
        candidates.sort(Comparator.comparingLong(p -> p.toFile().lastModified()));
        return candidates.get(candidates.size() - 1);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
