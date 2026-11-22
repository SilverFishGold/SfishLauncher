package sfish.install;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import sfish.net.Downloader;
import sfish.net.Mirror;
import sfish.util.Args;
import sfish.util.PathUtil;
import sfish.util.Sha1;
import sfish.version.AssetIndex;
import sfish.version.Library;
import sfish.version.VersionJson;

/**
 * 版本安装与路径解析。
 *
 * <p>目录布局与官方启动器一致：versions/&lt;id&gt;/{id}.json, {id}.jar、libraries/、
 * assets/{indexes,objects,virtual}、natives/&lt;id&gt;/、game/。
 *
 * <p>下载采用 6 线程并发；已存在且校验通过的文件直接跳过。
 */
public final class Installer {

    /** 安装结果，供启动器拼装命令行。 */
    public record InstallResult(
            Path versionDir,
            Path clientJar,
            Path nativesDir,
            Path gameDir,
            Path assetsDir,
            Path librariesDir,
            List<String> classpath,
            VersionJson version) {
    }

    /** 安装进度回调（安装器线程调用）。 */
    public interface Listener {
        void stage(String stage);

        void progress(int doneFiles, int totalFiles, long doneBytes, long totalBytes, String current);

        void log(String line);
    }

    private static final String OFFICIAL_LIBRARIES = "https://libraries.minecraft.net/";
    private static final String OFFICIAL_ASSETS = "https://resources.download.minecraft.net/";
    private static final int THREADS = 16;

    private record Job(List<String> urls, Path target, String sha1, long size, String label) {
    }

    private final Path data;
    private final Mirror mirror;
    private final Downloader downloader;

    public Installer(Path data, Mirror mirror, Downloader downloader) {
        this.data = data;
        this.mirror = mirror;
        this.downloader = downloader;
    }

    // ---------- 路径 ----------

    public Path dataDir() {
        return data;
    }

    public Path versionsDir() {
        return data.resolve("versions");
    }

    public Path versionDir(String id) {
        return versionsDir().resolve(id);
    }

    public Path clientJar(String id) {
        return versionDir(id).resolve(id + ".jar");
    }

    public Path librariesDir() {
        return data.resolve("libraries");
    }

    public Path assetsDir() {
        return data.resolve("assets");
    }

    public Path objectsDir() {
        return assetsDir().resolve("objects");
    }

    public Path indexesDir() {
        return assetsDir().resolve("indexes");
    }

    public Path nativesDir(String id) {
        return data.resolve("natives").resolve(id);
    }

    public Path virtualDir(String indexId) {
        return assetsDir().resolve("virtual").resolve(indexId);
    }

    // ---------- 已安装状态 ----------

    public boolean isInstalled(String id) {
        return id != null
                && Files.isRegularFile(versionDir(id).resolve(id + ".json"))
                && Files.isRegularFile(clientJar(id));
    }

    public List<String> installedIds() {
        List<String> ids = new ArrayList<>();
        if (!Files.isDirectory(versionsDir()))
            return ids;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(versionsDir())) {
            for (Path dir : ds) {
                if (!Files.isDirectory(dir))
                    continue;
                String id = dir.getFileName().toString();
                if (isInstalled(id))
                    ids.add(id);
            }
        } catch (IOException ignored) {
        }
        ids.sort((a, b) -> b.compareToIgnoreCase(a));
        return ids;
    }

    public VersionJson readInstalled(String id) throws IOException {
        Path json = versionDir(id).resolve(id + ".json");
        VersionJson child = VersionJson.parse(Files.readString(json, StandardCharsets.UTF_8));
        if (child.inheritsFrom != null && !child.inheritsFrom.isBlank()) {
            VersionJson parent = readInstalled(child.inheritsFrom);
            return VersionJson.merge(parent, child);
        }
        return child;
    }

    /** 读取磁盘上的原始版本 JSON（不做继承合并）。 */
    public String readRaw(String id) throws IOException {
        return Files.readString(versionDir(id).resolve(id + ".json"), StandardCharsets.UTF_8);
    }

    // ---------- 安装 ----------

    public InstallResult install(String versionJsonText, VersionJson v, Path gameDir, Listener l)
            throws Exception {
        Files.createDirectories(gameDir);
        String id = v.id;
        Path vdir = versionDir(id);
        Files.createDirectories(vdir);
        Files.writeString(vdir.resolve(id + ".json"), versionJsonText, StandardCharsets.UTF_8);

        l.stage("收集版本文件");
        List<Job> jobs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();

        addClientJob(jobs, seen, v);
        for (Library lib : v.libraries) {
            if (!lib.osMatch)
                continue;
            addLibraryJob(jobs, seen, lib);
            addNativeJob(jobs, seen, lib);
        }

        // 资源索引 + 对象
        AssetIndex index = null;
        if (v.assetIndexUrl != null && !v.assetIndexUrl.isBlank()) {
            Path indexFile = indexesDir().resolve(v.assetIndexId + ".json");
            if (!validFile(indexFile, v.assetIndexSha1, -1)) {
                downloader.download(mirror.candidates(v.assetIndexUrl), indexFile,
                        v.assetIndexSha1, "资源索引 " + v.assetIndexId,
                        (d, t) -> {
                        });
            }
            index = AssetIndex.parse(Files.readString(indexFile, StandardCharsets.UTF_8));
            for (var e : index.objects.entrySet()) {
                AssetIndex.ObjectInfo obj = e.getValue();
                Path target = objectsDir().resolve(obj.location());
                if (Files.isRegularFile(target))
                    continue;
                if (!seen.add(target))
                    continue;
                String url = OFFICIAL_ASSETS + obj.location();
                jobs.add(new Job(mirror.candidates(url), target, obj.hash, obj.size,
                        "资源 " + e.getKey()));
            }
        }

        long totalBytes = 0;
        for (Job j : jobs)
            totalBytes += Math.max(0, j.size);
        l.log("待下载 " + jobs.size() + " 个文件，共 " + PathUtil.humanSize(totalBytes));

        runJobs(jobs, totalBytes, l);

        // 解压 natives
        l.stage("解压原生库");
        extractNatives(v, nativesDir(id), l);

        // 旧版资源映射
        Path assetsForLaunch = assetsDir();
        if (index != null && "legacy".equals(v.assets)) {
            l.stage("整理旧版资源");
            assetsForLaunch = index.mapToResources
                    ? gameDir.resolve("resources")
                    : virtualDir(v.assetIndexId);
            buildVirtualAssets(index, assetsForLaunch);
        }

        List<String> classpath = buildClasspath(v);
        return new InstallResult(vdir, clientJar(id), nativesDir(id), gameDir,
                assetsForLaunch, librariesDir(), classpath, v);
    }

    private void addClientJob(List<Job> jobs, Set<Path> seen, VersionJson v) {
        Path target = clientJar(v.id);
        if (validFile(target, v.clientSha1, v.clientSize) || !seen.add(target))
            return;
        jobs.add(new Job(mirror.candidates(v.clientUrl), target, v.clientSha1, v.clientSize,
                "客户端核心 " + v.id + ".jar"));
    }

    private void addLibraryJob(List<Job> jobs, Set<Path> seen, Library lib) {
        if (!lib.includeInClasspath)
            return;
        String path = lib.mainRepoPath();
        Library.LibSpec spec = lib.artifact;
        String base = lib.url != null && !lib.url.isBlank() ? lib.url : OFFICIAL_LIBRARIES;
        String url = spec != null && spec.url() != null && !spec.url().isBlank()
                ? spec.url()
                : ensureSlash(base) + path;
        Path target = librariesDir().resolve(path);
        String sha1 = spec != null ? spec.sha1() : null;
        long size = spec != null ? spec.size() : -1;
        if (validFile(target, sha1, size) || !seen.add(target))
            return;
        jobs.add(new Job(mirror.candidates(url), target, sha1, size, "依赖 " + shortName(path)));
    }

    private void addNativeJob(List<Job> jobs, Set<Path> seen, Library lib) {
        if (!lib.natives)
            return;
        String clf = lib.nativeClassifierFor(Args.currentOsName());
        if (clf == null)
            return;
        Library.LibSpec spec = lib.classifiers.get(clf);
        if (spec == null && clf.equals(lib.coord().classifier()))
            spec = lib.artifact;
        if (spec == null)
            return;
        String base = lib.url != null && !lib.url.isBlank() ? lib.url : OFFICIAL_LIBRARIES;
        String path = spec.path() != null && !spec.path().isBlank()
                ? spec.path()
                : lib.mainRepoPath();
        String url = spec.url() != null && !spec.url().isBlank()
                ? spec.url()
                : ensureSlash(base) + path;
        Path target = librariesDir().resolve(path);
        if (validFile(target, spec.sha1(), spec.size()) || !seen.add(target))
            return;
        jobs.add(new Job(mirror.candidates(url), target, spec.sha1(), spec.size(),
                "原生库 " + clf));
    }

    private void runJobs(List<Job> jobs, long totalBytes, Listener l) throws Exception {
        int total = jobs.size();
        if (total == 0) {
            l.progress(0, 0, 0, 0, "全部文件已就绪");
            return;
        }
        l.stage("下载游戏文件");

        AtomicInteger done = new AtomicInteger();
        AtomicLong bytes = new AtomicLong();
        AtomicLong lastReport = new AtomicLong();
        AtomicReference<String> current = new AtomicReference<>("");
        AtomicReference<Throwable> failure = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(THREADS, r -> {
            Thread t = new Thread(r, "sfish-download");
            t.setDaemon(true);
            return t;
        });

        Runnable report = () -> {
            long now = System.currentTimeMillis();
            if (now - lastReport.get() < 120 && done.get() < total)
                return;
            lastReport.set(now);
            l.progress(done.get(), total, bytes.get(), totalBytes, current.get());
        };

        List<Future<?>> futures = new ArrayList<>(total);
        for (Job job : jobs) {
            futures.add(pool.submit(() -> {
                if (failure.get() != null)
                    return;
                current.set(job.label);
                report.run();
                try {
                    AtomicLong last = new AtomicLong();
                    downloader.download(job.urls, job.target, job.sha1, job.label, (d, t) -> {
                        long delta = d - last.getAndSet(d);
                        if (delta > 0)
                            bytes.addAndGet(delta);
                        report.run();
                    });
                    done.incrementAndGet();
                    report.run();
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            }));
        }

        pool.shutdown();
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception ignored) {
            }
        }
        pool.shutdownNow();

        Throwable err = failure.get();
        if (err != null) {
            if (err instanceof Exception e)
                throw e;
            throw new IOException("下载失败", err);
        }
        l.progress(total, total, totalBytes, totalBytes, "下载完成");
    }

    // ---------- 启动前的解析 ----------

    public InstallResult resolve(VersionJson v, Path gameDir) throws IOException {
        Files.createDirectories(gameDir);
        String id = v.id;
        Path jar = clientJar(id);
        if (!Files.isRegularFile(jar))
            throw new IOException("客户端核心缺失，请重新安装 " + id);

        List<String> classpath = buildClasspath(v);
        for (String cp : classpath) {
            if (!Files.isRegularFile(Path.of(cp)))
                throw new IOException("依赖缺失：" + Path.of(cp).getFileName() + "，请重新安装");
        }

        Path natives = nativesDir(id);
        Files.createDirectories(natives);
        extractNatives(v, natives, noopListener());

        Path assetsForLaunch = assetsDir();
        if ("legacy".equals(v.assets)) {
            Path virtual = virtualDir(v.assetIndexId);
            if (Files.isDirectory(virtual))
                assetsForLaunch = virtual;
            Path indexFile = indexesDir().resolve(v.assetIndexId + ".json");
            if (indexFile.toFile().isFile()) {
                AssetIndex index = AssetIndex.parse(Files.readString(indexFile, StandardCharsets.UTF_8));
                if (index.mapToResources)
                    assetsForLaunch = gameDir.resolve("resources");
            }
        }
        return new InstallResult(versionDir(id), jar, natives, gameDir, assetsForLaunch,
                librariesDir(), classpath, v);
    }

    private List<String> buildClasspath(VersionJson v) {
        Set<String> cp = new LinkedHashSet<>();
        for (Library lib : v.libraries) {
            if (!lib.osMatch || !lib.includeInClasspath)
                continue;
            cp.add(librariesDir().resolve(lib.mainRepoPath()).toAbsolutePath().toString());
        }
        cp.add(clientJar(v.id).toAbsolutePath().toString());
        return new ArrayList<>(cp);
    }

    // ---------- 原生库 / 旧资源 ----------

    private void extractNatives(VersionJson v, Path dest, Listener l) throws IOException {
        clearDir(dest);
        String os = Args.currentOsName();
        int count = 0;
        for (Library lib : v.libraries) {
            if (!lib.osMatch || !lib.natives)
                continue;
            String clf = lib.nativeClassifierFor(os);
            if (clf == null)
                continue;
            Library.LibSpec spec = lib.classifiers.get(clf);
            if (spec == null && clf.equals(lib.coord().classifier()))
                spec = lib.artifact;
            if (spec == null)
                continue;
            String path = spec.path() != null && !spec.path().isBlank()
                    ? spec.path() : lib.mainRepoPath();
            Path jar = librariesDir().resolve(path);
            if (!Files.isRegularFile(jar))
                continue;
            count += extractJar(jar, dest, lib.extractExclude);
        }
        l.log("原生库已就绪（" + count + " 个文件）");
    }

    private static int extractJar(Path jar, Path dest, Set<String> excludes) throws IOException {
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (e.isDirectory() || name.startsWith("META-INF"))
                    continue;
                if (excluded(name, excludes))
                    continue;
                String lower = name.toLowerCase();
                if (!(lower.endsWith(".dll") || lower.endsWith(".so")
                        || lower.endsWith(".dylib") || lower.endsWith(".jnilib")
                        || lower.endsWith(".jsa")))
                    continue;
                Path target = dest.resolve(name);
                Path parent = target.getParent();
                if (parent != null)
                    Files.createDirectories(parent);
                try (OutputStream out = Files.newOutputStream(target,
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                        StandardOpenOption.TRUNCATE_EXISTING)) {
                    zip.transferTo(out);
                }
                count++;
            }
        }
        return count;
    }

    private static boolean excluded(String name, Set<String> excludes) {
        for (String ex : excludes) {
            String p = ex.endsWith("*") ? ex.substring(0, ex.length() - 1) : ex;
            if (name.startsWith(p))
                return true;
        }
        return false;
    }

    private static void clearDir(Path dir) throws IOException {
        Files.createDirectories(dir);
        try (var walk = Files.walk(dir)) {
            var paths = walk.sorted(java.util.Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                if (p.equals(dir))
                    continue;
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void buildVirtualAssets(AssetIndex index, Path dest) throws IOException {
        Files.createDirectories(dest);
        for (var e : index.objects.entrySet()) {
            Path from = objectsDir().resolve(e.getValue().location());
            Path to = dest.resolve(e.getKey());
            if (Files.isRegularFile(to) || !Files.isRegularFile(from))
                continue;
            Path parent = to.getParent();
            if (parent != null)
                Files.createDirectories(parent);
            Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ---------- 工具 ----------

    private static boolean validFile(Path target, String sha1, long size) {
        if (!Files.isRegularFile(target))
            return false;
        if (sha1 != null && !sha1.isBlank()) {
            try {
                return sha1.equalsIgnoreCase(Sha1.ofFile(target));
            } catch (IOException e) {
                return false;
            }
        }
        if (size > 0)
            return PathUtil.sizeOf(target) == size;
        return true;
    }

    private static String ensureSlash(String s) {
        return s.endsWith("/") ? s : s + "/";
    }

    private static String shortName(String path) {
        int i = path.lastIndexOf('/');
        return i >= 0 ? path.substring(i + 1) : path;
    }

    private static Listener noopListener() {
        return new Listener() {
            @Override
            public void stage(String stage) {
            }

            @Override
            public void progress(int doneFiles, int totalFiles, long doneBytes, long totalBytes,
                                 String current) {
            }

            @Override
            public void log(String line) {
            }
        };
    }
}
