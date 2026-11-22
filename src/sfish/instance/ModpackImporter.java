package sfish.instance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import sfish.content.CurseForgeClient;
import sfish.install.Installer;
import sfish.install.LoaderType;
import sfish.net.Downloader;
import sfish.util.MiniJson;

/**
 * 整合包读取与文件落地。
 * 支持 Modrinth `.mrpack`/`modrinth.index.json` 与 CurseForge `manifest.json`。
 */
public final class ModpackImporter {

    public record PackFile(String path, List<String> urls, String sha1, long size) {
    }

    public record PackDefinition(String name, String gameVersion, LoaderType loader,
                                 String loaderVersion, List<PackFile> files,
                                 Path overrides, Path clientOverrides) {
    }

    private final Downloader downloader;
    private final String curseForgeKey;

    public ModpackImporter(Downloader downloader, String curseForgeKey) {
        this.downloader = downloader;
        this.curseForgeKey = curseForgeKey == null ? "" : curseForgeKey;
    }

    public static Path extract(Path archive, Path dest) throws IOException {
        Files.createDirectories(dest);
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (e.isDirectory() || name.startsWith("__MACOSX/"))
                    continue;
                Path target = dest.resolve(name).normalize();
                if (!target.startsWith(dest))
                    continue;
                Path parent = target.getParent();
                if (parent != null)
                    Files.createDirectories(parent);
                try (var out = Files.newOutputStream(target)) {
                    zip.transferTo(out);
                }
            }
        }
        return dest;
    }

    /** mciMirror 的 Java 下载经常卡 0 B/s，统一换成 Modrinth 官方 CDN。 */
    private static String downloadUrl(String url) {
        if (url.startsWith("https://mod.mcimirror.top/"))
            return "https://cdn.modrinth.com/" + url.substring("https://mod.mcimirror.top/".length());
        if (url.startsWith("http://mod.mcimirror.top/"))
            return "https://cdn.modrinth.com/" + url.substring("http://mod.mcimirror.top/".length());
        return url;
    }

    public PackDefinition read(Path extracted) throws IOException {
        Path mr = extracted.resolve("modrinth.index.json");
        if (Files.isRegularFile(mr))
            return readModrinth(MiniJson.parseObject(Files.readString(mr, StandardCharsets.UTF_8)), extracted);
        Path cf = extracted.resolve("manifest.json");
        if (Files.isRegularFile(cf))
            return readCurseForge(MiniJson.parseObject(Files.readString(cf, StandardCharsets.UTF_8)), extracted);
        throw new IOException("无法识别整合包：缺少 modrinth.index.json 或 manifest.json");
    }

    private PackDefinition readModrinth(Map<String, Object> m, Path root) throws IOException {
        Map<String, Object> deps = MiniJson.map(m, "dependencies");
        String game = MiniJson.str(deps, "minecraft");
        if (game == null)
            game = MiniJson.str(m, "game");
        if (game == null)
            throw new IOException("整合包未声明 Minecraft 版本");

        LoaderType loader = LoaderType.NONE;
        String loaderVersion = "";
        if (MiniJson.str(deps, "fabric-loader") != null) {
            loader = LoaderType.FABRIC;
            loaderVersion = MiniJson.str(deps, "fabric-loader");
        } else if (MiniJson.str(deps, "quilt-loader") != null) {
            loader = LoaderType.QUILT;
            loaderVersion = MiniJson.str(deps, "quilt-loader");
        } else if (MiniJson.str(deps, "forge") != null) {
            loader = LoaderType.FORGE;
            loaderVersion = MiniJson.str(deps, "forge");
        } else if (MiniJson.str(deps, "neoforge") != null) {
            loader = LoaderType.NEOFORGE;
            loaderVersion = MiniJson.str(deps, "neoforge");
        }

        List<PackFile> files = new ArrayList<>();
        for (Object o : MiniJson.list(m, "files")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> f = (Map<String, Object>) o;
            Map<String, Object> env = MiniJson.map(f, "env");
            if ("unsupported".equalsIgnoreCase(MiniJson.str(env, "client")))
                continue;
            String path = MiniJson.str(f, "path");
            List<String> urls = new ArrayList<>();
            for (Object u : MiniJson.list(f, "downloads")) {
                if (u == null)
                    continue;
                String raw = u.toString();
                String cdn = downloadUrl(raw);
                urls.add(cdn);
                if (!cdn.equals(raw))
                    urls.add(raw);
            }
            if (path == null || urls.isEmpty())
                continue;
            files.add(new PackFile(path, urls,
                    MiniJson.str(MiniJson.map(f, "hashes"), "sha1"),
                    MiniJson.longv(f, "fileSize")));
        }

        String name = MiniJson.str(m, "name");
        if (name == null)
            name = MiniJson.str(m, "versionId");
        if (name == null)
            name = "整合包实例";
        return new PackDefinition(name, game, loader, loaderVersion, files,
                root.resolve("overrides"), root.resolve("client-overrides"));
    }

    private PackDefinition readCurseForge(Map<String, Object> m, Path root) throws IOException {
        Map<String, Object> mc = MiniJson.map(m, "minecraft");
        String game = MiniJson.str(mc, "version");
        if (game == null)
            throw new IOException("整合包未声明 Minecraft 版本");

        LoaderType loader = LoaderType.NONE;
        String loaderVersion = "";
        List<Object> loaders = MiniJson.list(mc, "modLoaders");
        if (!loaders.isEmpty() && loaders.get(0) instanceof Map<?, ?>) {
            @SuppressWarnings("unchecked")
            Map<String, Object> l = (Map<String, Object>) loaders.get(0);
            String id = MiniJson.str(l, "id");
            if (id != null) {
                String low = id.toLowerCase();
                int dash = id.indexOf('-');
                if (low.startsWith("forge-")) {
                    loader = LoaderType.FORGE;
                    loaderVersion = id.substring(dash + 1);
                } else if (low.startsWith("fabric-")) {
                    loader = LoaderType.FABRIC;
                    loaderVersion = id.substring(dash + 1);
                } else if (low.startsWith("quilt-")) {
                    loader = LoaderType.QUILT;
                    loaderVersion = id.substring(dash + 1);
                } else if (low.startsWith("neoforge-")) {
                    loader = LoaderType.NEOFORGE;
                    loaderVersion = id.substring(dash + 1);
                }
            }
        }

        List<Object> rawFiles = MiniJson.list(m, "files");
        List<PackFile> files = new ArrayList<>();
        boolean needKey = rawFiles.stream().anyMatch(o ->
                o instanceof Map<?, ?> map && !Boolean.FALSE.equals(map.get("required")));
        if (needKey && curseForgeKey.isBlank())
            throw new IOException("导入 CurseForge 整合包需要在设置中填写 API Key");
        CurseForgeClient cf = needKey ? new CurseForgeClient(curseForgeKey) : null;

        for (Object o : rawFiles) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> f = (Map<String, Object>) o;
            if (Boolean.FALSE.equals(f.get("required")))
                continue;
            long projectId = MiniJson.longv(f, "projectID");
            long fileId = MiniJson.longv(f, "fileID");
            if (projectId <= 0 || fileId <= 0)
                continue;
            CurseForgeClient.RemoteFile remote = cf.file(projectId, fileId);
            String targetPath = targetPathFor(remote.fileName());
            files.add(new PackFile(targetPath, List.of(remote.url()),
                    remote.sha1(), remote.size()));
        }

        String name = MiniJson.str(m, "name");
        if (name == null)
            name = "CurseForge 整合包";
        return new PackDefinition(name, game, loader, loaderVersion, files,
                root.resolve("overrides"), root.resolve("client-overrides"));
    }

    /** CurseForge 只给文件名，按扩展名放对应目录。 */
    private static String targetPathFor(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".jar"))
            return "mods/" + fileName;
        if (lower.endsWith(".zip"))
            return "resourcepacks/" + fileName;
        return "mods/" + fileName;
    }

    public void download(PackDefinition pack, Path gameDir, Installer.Listener l) throws Exception {
        Files.createDirectories(gameDir);
        int total = pack.files().size();
        long totalBytes = pack.files().stream().mapToLong(PackFile::size).sum();
        AtomicInteger done = new AtomicInteger();
        AtomicLong bytes = new AtomicLong();
        AtomicReference<Throwable> error = new AtomicReference<>();

        // 整合包文件数多，按 5–16 个并发连接下载；小包不浪费线程。
        int threads = Math.max(5, Math.min(16, total));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (PackFile f : pack.files()) {
            futures.add(pool.submit(() -> {
                try {
                    Path target = gameDir.resolve(f.path()).normalize();
                    if (!target.startsWith(gameDir))
                        return;
                    Path parent = target.getParent();
                    if (parent != null)
                        Files.createDirectories(parent);
                    if (f.size() > 0 && Files.isRegularFile(target) && Files.size(target) == f.size()) {
                        bytes.addAndGet(f.size());
                        int n = done.incrementAndGet();
                        l.stage("下载整合包文件 " + n + "/" + total);
                        l.progress(n, total, bytes.get(), totalBytes, f.path());
                        return;
                    }
                    AtomicLong last = new AtomicLong();
                    downloader.download(f.urls(), target, f.sha1(), f.path(), (d, t) -> {
                        long delta = d - last.getAndSet(d);
                        if (delta <= 0)
                            return;
                        long aggregate = bytes.addAndGet(delta);
                        l.progress(done.get(), total, aggregate, totalBytes, f.path());
                    });
                    int n = done.incrementAndGet();
                    l.stage("下载整合包文件 " + n + "/" + total);
                    l.progress(n, total, bytes.get(), totalBytes, f.path());
                } catch (Throwable ex) {
                    error.compareAndSet(null, ex);
                }
            }));
        }
        pool.shutdown();
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (Exception ignored) {
            }
        }
        if (error.get() != null)
            throw new IOException("下载整合包失败：" + error.get().getMessage(), error.get());
        copyOverrides(pack.overrides(), gameDir);
        copyOverrides(pack.clientOverrides(), gameDir);
    }

    public static void copyOverrides(Path overrides, Path gameDir) throws IOException {
        if (overrides == null || !Files.isDirectory(overrides))
            return;
        try (var walk = Files.walk(overrides)) {
            for (Path p : walk.toList()) {
                if (Files.isDirectory(p))
                    continue;
                Path rel = overrides.relativize(p);
                Path target = gameDir.resolve(rel.toString()).normalize();
                if (!target.startsWith(gameDir))
                    continue;
                Path parent = target.getParent();
                if (parent != null)
                    Files.createDirectories(parent);
                Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** 解压 + 读取 + 下载，供服务层调用；返回整合包定义。 */
    public PackDefinition prepare(Path archive, Path temp, Path gameDir, Installer.Listener l)
            throws Exception {
        extract(archive, temp);
        PackDefinition pack = read(temp);
        download(pack, gameDir, l);
        return pack;
    }
}
