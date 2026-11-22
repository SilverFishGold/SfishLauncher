package sfish.launch;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import sfish.core.Config;
import sfish.net.Downloader;
import sfish.net.HttpJson;
import sfish.util.MiniJson;

/**
 * Java 运行环境自动检测与补全。
 * 优先使用设置里的路径，其次 JAVA_HOME / PATH / 常见安装目录 / data/java；
 * 找不到满足版本要求的 Java 时，从 Adoptium 下载 Temurin JRE 到 data/java。
 */
public final class JavaManager {

    public record JavaInfo(Path exe, int major, String version, String vendor, String source) {
        public String label() {
            return "Java " + major + (version == null || version.isBlank() ? "" : " · " + version);
        }
    }

    private static final String API = "https://api.adoptium.net/v3/assets/latest/";
    private static final Pattern VERSION = Pattern.compile("version \"([^\"]+)\"");

    private final Path dataDir;
    private final Config config;
    private final Downloader downloader;

    public JavaManager(Path dataDir, Config config, Downloader downloader) {
        this.dataDir = dataDir;
        this.config = config;
        this.downloader = downloader;
    }

    /** 扫描本机 Java；按版本升序去重。 */
    public List<JavaInfo> scan() {
        Set<Path> candidates = new LinkedHashSet<>();
        Path configured = configuredJava();
        if (configured != null)
            candidates.add(configured);
        Path bundled = Path.of(System.getProperty("java.home"), "bin",
                isWindows() ? "java.exe" : "java");
        candidates.add(bundled.toAbsolutePath());
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank())
            addJava(candidates, Path.of(javaHome));
        String path = System.getenv("PATH");
        if (path != null) {
            for (String part : path.split(java.io.File.pathSeparator)) {
                if (part != null && !part.isBlank()) {
                    Path exe = Path.of(part, isWindows() ? "java.exe" : "java");
                    if (Files.isRegularFile(exe))
                        candidates.add(exe.toAbsolutePath());
                }
            }
        }
        for (Path root : searchRoots()) {
            if (root == null || !Files.isDirectory(root))
                continue;
            try (var walk = Files.walk(root, 4)) {
                walk.filter(p -> p.getFileName() != null
                                && (p.getFileName().toString().equals("java.exe")
                                    || p.getFileName().toString().equals("java")))
                        .filter(p -> Files.isRegularFile(p))
                        .limit(80)
                        .forEach(p -> candidates.add(p.toAbsolutePath()));
            } catch (IOException ignored) {
            }
        }

        List<JavaInfo> out = new ArrayList<>();
        int probed = 0;
        for (Path p : candidates) {
            if (probed++ >= 40)
                break;
            JavaInfo info = probe(p, "本机");
            if (info != null)
                out.add(info);
        }
        out.sort(Comparator.comparingInt(JavaInfo::major));
        return out;
    }

    public JavaInfo best(int requiredMajor) {
        List<JavaInfo> list = scan();
        JavaInfo exact = null;
        JavaInfo higher = null;
        for (JavaInfo i : list) {
            if (i.major == requiredMajor)
                exact = i;
            else if (i.major > requiredMajor && higher == null)
                higher = i;
        }
        if (requiredMajor <= 8)
            return exact;
        if (exact != null)
            return exact;
        return higher;
    }

    /** 返回可启动该版本的 Java；缺失时自动下载 Temurin JRE。 */
    public JavaInfo ensure(int requiredMajor, Consumer<String> log) throws IOException {
        int need = requiredMajor <= 0 ? 8 : requiredMajor;
        JavaInfo found = best(need);
        if (found != null) {
            log.accept("[Java] 自动检测到 " + found.label() + " → " + found.exe());
            return found;
        }
        int feature = need <= 8 ? 8 : need <= 11 ? 11 : need <= 16 ? 17 : need;
        log.accept("[Java] 未找到 Java " + need + "，从清华镜像下载 JRE " + feature + "…");
        Path home = download(feature, log);
        Path exe = home.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
        JavaInfo info = probe(exe, "自动下载");
        if (info == null)
            throw new IOException("Java " + feature + " 下载完成但无法运行：" + exe);
        log.accept("[Java] 已补全 " + info.label());
        return info;
    }

    private Path download(int feature, Consumer<String> log) throws IOException {
        String arch = System.getProperty("os.arch", "").toLowerCase().contains("aarch64")
                ? "aarch64" : "x64";
        String base = "https://mirrors.tuna.tsinghua.edu.cn/Adoptium/" + feature
                + "/jre/" + arch + "/windows/";
        String html = curlText(base);
        Matcher m = Pattern.compile("href=\"([^\"]+\\.zip)\"").matcher(html);
        String file = null;
        while (m.find()) {
            if (m.group(1).toLowerCase().contains("jre")) {
                file = m.group(1);
                break;
            }
        }
        if (file == null)
            throw new IOException("清华镜像没有 Java " + feature + " 的 Windows JRE：" + base);

        Path dir = dataDir.resolve("java");
        Files.createDirectories(dir);
        Path zip = dir.resolve("tuna-jre-" + feature + ".zip");
        Files.deleteIfExists(zip);
        String url = base + file;
        log.accept("[Java] 使用清华 TUNA 镜像下载 JRE " + feature + "：" + file);
        try {
            curlDownload(url, zip);
        } catch (IOException e) {
            Files.deleteIfExists(zip);
            downloader.download(List.of(url), zip, null, "TUNA JRE " + feature,
                    (done, total) -> {
                    });
        }

        Path target = dir.resolve("jre-" + feature);
        deleteTree(target);
        extract(zip, target);
        Path java = findJava(target);
        if (java == null)
            throw new IOException("Java 解压后未找到 bin/java.exe");
        Path home = java.getParent().getParent();
        log.accept("[Java] 已从清华镜像补全 JRE " + feature + " → " + home);
        return home;
    }

    private static String curlText(String url) throws IOException {
        ProcessBuilder pb = new ProcessBuilder("curl.exe", "-L", "--fail", "--silent",
                "--show-error", "--connect-timeout", "15", "--max-time", "30", url);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out;
        try (InputStream in = p.getInputStream()) {
            out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try {
            if (!p.waitFor(35, java.util.concurrent.TimeUnit.SECONDS))
                p.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (p.exitValue() != 0)
            throw new IOException("清华镜像目录读取失败：" + out.strip());
        return out;
    }

    private Path configuredJava() {
        if (config.javaPath == null || config.javaPath.isBlank())
            return null;
        try {
            Path p = Path.of(config.javaPath.trim());
            if (Files.isDirectory(p)) {
                Path exe = p.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
                return Files.isRegularFile(exe) ? exe.toAbsolutePath() : null;
            }
            return Files.isRegularFile(p) ? p.toAbsolutePath() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private JavaInfo probe(Path exe, String source) {
        if (exe == null || !Files.isRegularFile(exe))
            return null;
        try {
            ProcessBuilder pb = new ProcessBuilder(exe.toString(), "-version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            String text;
            try (InputStream in = p.getInputStream()) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            Matcher m = VERSION.matcher(text);
            if (!m.find())
                return null;
            String version = m.group(1);
            int major;
            if (version.startsWith("1.")) {
                int dot = version.indexOf('.', 2);
                major = Integer.parseInt(version.substring(2, dot < 0 ? version.length() : dot));
            } else {
                int dot = version.indexOf('.');
                major = Integer.parseInt(version.substring(0, dot < 0 ? version.length() : dot));
            }
            String vendor = text.toLowerCase().contains("temurin") ? "Temurin"
                    : text.toLowerCase().contains("microsoft") ? "Microsoft"
                    : text.toLowerCase().contains("corretto") ? "Corretto"
                    : text.toLowerCase().contains("zulu") ? "Zulu" : "OpenJDK";
            return new JavaInfo(exe.toAbsolutePath(), major, version, vendor, source);
        } catch (Exception e) {
            return null;
        }
    }

    private List<Path> searchRoots() {
        List<Path> roots = new ArrayList<>();
        String pf = System.getenv("ProgramFiles");
        if (pf != null) {
            Path base = Path.of(pf);
            for (String name : new String[]{"Eclipse Adoptium", "Java", "Microsoft",
                    "Zulu", "Amazon Corretto", "BellSoft", "Semeru", "GraalVM"})
                roots.add(base.resolve(name));
        }
        String lad = System.getenv("LOCALAPPDATA");
        if (lad != null) {
            Path base = Path.of(lad, "Programs");
            roots.add(base.resolve("Eclipse Adoptium"));
            roots.add(base.resolve("Java"));
        }
        roots.add(Path.of(System.getProperty("user.home"), ".jdks"));
        roots.add(dataDir.resolve("java"));
        return roots;
    }

    private static void addJava(Set<Path> out, Path home) {
        Path exe = home.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
        if (Files.isRegularFile(exe))
            out.add(exe.toAbsolutePath());
    }

    private static Path findJava(Path home) {
        Path direct = home.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
        if (Files.isRegularFile(direct))
            return direct;
        try (var walk = Files.walk(home, 4)) {
            return walk.filter(p -> p.getFileName() != null
                            && p.getFileName().toString().equals(isWindows() ? "java.exe" : "java"))
                    .filter(p -> Files.isRegularFile(p))
                    .findFirst().orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private void bellsoftDownload(int feature, Path zip) throws IOException {
        String api = "https://api.bell-sw.com/v1/liberica/releases?version-feature="
                + feature + "&os=windows";
        HttpJson.Response r = HttpJson.get(api, Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException("BellSoft API 请求失败（HTTP " + r.status() + "）");
        String prefix = "jre" + feature;
        for (Object o : MiniJson.parseArray(r.body())) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            String file = MiniJson.str(m, "filename");
            String version = MiniJson.str(m, "version");
            String sha1 = MiniJson.str(m, "sha1");
            if (file == null || version == null || file.startsWith("bellsoft-jdk"))
                continue;
            String low = file.toLowerCase();
            if (!low.startsWith("bellsoft-" + prefix) || !low.endsWith(".zip")
                    || !low.contains("windows-amd64") || low.contains("-full"))
                continue;
            String url = "https://download.bell-sw.com/java/" + version + "/" + file;
            downloader.download(List.of(url), zip, sha1, "Liberica JRE " + feature,
                    (done, total) -> {
                    });
            return;
        }
        throw new IOException("没有找到 Java " + feature + " 的 BellSoft Windows JRE");
    }

    /** Windows 自带 curl 走系统证书链，避免部分机器 Java 根证书缺失或连接卡住。 */
    private static void curlDownload(String url, Path target) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".curl");
        Files.deleteIfExists(tmp);
        ProcessBuilder pb = new ProcessBuilder("curl.exe", "-L", "--fail", "--silent",
                "--show-error", "--retry", "2", "--connect-timeout", "20",
                "--max-time", "600", "-o", tmp.toString(), url);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (!p.waitFor(620, java.util.concurrent.TimeUnit.SECONDS))
                p.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (p.exitValue() != 0 || !Files.isRegularFile(tmp) || Files.size(tmp) < 1024) {
            Files.deleteIfExists(tmp);
            throw new IOException("curl 下载失败：" + out.strip());
        }
        Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static void extract(Path zip, Path dest) throws IOException {
        Files.createDirectories(dest);
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (e.isDirectory())
                    continue;
                Path target = dest.resolve(name).normalize();
                if (!target.startsWith(dest))
                    continue;
                Path parent = target.getParent();
                if (parent != null)
                    Files.createDirectories(parent);
                try (var out = Files.newOutputStream(target)) {
                    in.transferTo(out);
                }
            }
        }
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0)
                    md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest())
                sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IOException("计算 SHA-256 失败", e);
        }
    }

    private static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir))
            return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
