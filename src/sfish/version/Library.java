package sfish.version;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import sfish.util.Args;
import sfish.util.MiniJson;

/**
 * 版本 JSON 中的一条 library。
 *
 * <p>负责 Maven 坐标 → 仓库路径、按当前系统挑选 natives classifier、rules 判定、
 * 以及是否进入 classpath。规则语义与 HMCL / 官方启动器一致。
 */
public final class Library {

    /** 下载目标：仓库相对路径 + 可选直连 URL + SHA-1 + 大小。 */
    public record LibSpec(String path, String url, String sha1, long size) {
    }

    public final String descriptor;
    public final String url;
    public final LibSpec artifact;
    public final Map<String, LibSpec> classifiers;
    public final Map<String, String> nativeMap;
    public final boolean natives;
    public final boolean includeInClasspath;
    public final Set<String> extractExclude;
    public final boolean osMatch;

    private Library(String descriptor, String url, LibSpec artifact,
                    Map<String, LibSpec> classifiers, Map<String, String> nativeMap,
                    boolean natives, boolean includeInClasspath,
                    Set<String> extractExclude, boolean osMatch) {
        this.descriptor = descriptor;
        this.url = url;
        this.artifact = artifact;
        this.classifiers = Map.copyOf(classifiers);
        this.nativeMap = Map.copyOf(nativeMap);
        this.natives = natives;
        this.includeInClasspath = includeInClasspath;
        this.extractExclude = Set.copyOf(extractExclude);
        this.osMatch = osMatch;
    }

    public record MavenCoord(String body, String classifier, String extension) {
    }

    public MavenCoord coord() {
        String ext = "jar";
        String body = descriptor == null ? "" : descriptor;
        int at = body.lastIndexOf('@');
        if (at > 0) {
            ext = body.substring(at + 1);
            body = body.substring(0, at);
        }
        String[] parts = body.split(":");
        String classifier = parts.length >= 4 ? parts[3] : null;
        return new MavenCoord(body, classifier, ext);
    }

    /**
     * 版本继承合并键：group:artifact:classifier（忽略版本），
     * 既能让子版本覆盖旧依赖，又不会把 base jar 与 natives classifier 合并掉。
     */
    public String mergeKey() {
        String[] p = coord().body().split(":");
        if (p.length < 2)
            return descriptor;
        String classifier = coord().classifier();
        return p[0] + ":" + p[1] + ":" + (classifier == null ? "" : classifier);
    }

    public String mainRepoPath() {
        if (artifact != null && artifact.path() != null && !artifact.path().isBlank())
            return artifact.path();
        MavenCoord c = coord();
        String[] p = c.body().split(":");
        if (p.length < 3)
            return descriptor;
        String group = p[0].replace('.', '/');
        String fileName = p[1] + "-" + p[2]
                + (c.classifier() != null ? "-" + c.classifier() : "")
                + "." + c.extension();
        return group + "/" + p[1] + "/" + p[2] + "/" + fileName;
    }

    /** 当前系统对应的 natives classifier，没有则返回 null。 */
    public String nativeClassifierFor(String os) {
        if (!natives)
            return null;
        String descriptorClf = coord().classifier();
        if (descriptorClf != null && descriptorClf.startsWith("natives-" + os))
            return descriptorClf;
        String template = nativeMap.get(os);
        if (template != null) {
            String clf = template.replace("${arch}", archToken());
            if (classifiers.containsKey(clf))
                return clf;
            // 有些模板固定为 64，而实际 classifier 带 arch；退化为“前缀最接近”匹配
            for (String key : classifiers.keySet())
                if (key.startsWith("natives-" + os))
                    return key;
        }
        String exact = "natives-" + os;
        if (classifiers.containsKey(exact))
            return exact;
        boolean arm = "arm64".equals(archToken());
        for (String key : classifiers.keySet()) {
            if (!key.startsWith("natives-" + os))
                continue;
            if (!arm && key.contains("arm64"))
                continue;
            return key;
        }
        return null;
    }

    public static String archToken() {
        String a = System.getProperty("os.arch", "").toLowerCase();
        if (a.contains("aarch64") || a.contains("arm64"))
            return "arm64";
        if (a.contains("64"))
            return "64";
        return "32";
    }

    public static Library parse(Map<String, Object> json, String currentOs) {
        String descriptor = MiniJson.str(json, "name");
        String url = MiniJson.str(json, "url");

        Map<String, Object> downloads = MiniJson.map(json, "downloads");
        LibSpec artifact = spec(MiniJson.map(downloads, "artifact"));

        Map<String, LibSpec> classifiers = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : MiniJson.map(downloads, "classifiers").entrySet()) {
            if (e.getValue() instanceof Map<?, ?>) {
                @SuppressWarnings("unchecked")
                Map<String, Object> raw = (Map<String, Object>) e.getValue();
                LibSpec s = spec(raw);
                if (s != null)
                    classifiers.put(e.getKey(), s);
            }
        }

        Map<String, String> nativeMap = new LinkedHashMap<>();
        Object nativesRaw = json.get("natives");
        if (nativesRaw instanceof Map<?, ?>) {
            @SuppressWarnings("unchecked")
            Map<String, Object> nm = (Map<String, Object>) nativesRaw;
            for (Map.Entry<String, Object> e : nm.entrySet())
                if (e.getValue() != null)
                    nativeMap.put(e.getKey(), e.getValue().toString());
        }

        boolean natives = !nativeMap.isEmpty()
                || classifiers.keySet().stream().anyMatch(k -> k.startsWith("natives-"));
        String[] nameParts = descriptor == null ? new String[0] : descriptor.split(":");
        boolean nativeEntry = nameParts.length >= 4 && nameParts[3].startsWith("natives-");

        Set<String> exclude = new LinkedHashSet<>();
        for (Object o : MiniJson.list(MiniJson.map(json, "extract"), "exclude"))
            exclude.add(String.valueOf(o));

        @SuppressWarnings("unchecked")
        List<Object> rules = (List<Object>) (List<?>) MiniJson.list(json, "rules");
        boolean osMatch = Args.enabled(rules, Map.of(), currentOs)
                && (!nativeEntry || archCompatible(nameParts[3]));

        boolean hasClassifier = descriptor != null && descriptor.split(":").length >= 4;
        boolean includeInClasspath = osMatch
                && (artifact != null || (!natives && !hasClassifier));

        return new Library(descriptor, url, artifact, classifiers, nativeMap,
                natives, includeInClasspath, exclude, osMatch);
    }

    private static LibSpec spec(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty())
            return null;
        String path = MiniJson.str(raw, "path");
        String u = MiniJson.str(raw, "url");
        String sha1 = MiniJson.str(raw, "sha1");
        long size = MiniJson.longv(raw, "size");
        if (path == null && (u == null || u.isBlank()))
            return null;
        return new LibSpec(path, u, sha1, size);
    }

    /** 现代版本的 natives classifier 自带架构后缀，需要按本机架构过滤。 */
    private static boolean archCompatible(String classifier) {
        String a = System.getProperty("os.arch", "").toLowerCase();
        boolean arm = a.contains("aarch64") || a.contains("arm64");
        boolean is64 = arm || a.contains("64");
        if (classifier.endsWith("-arm64"))
            return arm;
        if (classifier.endsWith("-x86"))
            return !is64;
        return true;
    }
}
