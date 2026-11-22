package sfish.version;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import sfish.util.Args;
import sfish.util.MiniJson;

/**
 * 单版本 JSON（Mojang / 加载器 version JSON）。
 *
 * <p>支持 {@code inheritsFrom}：加载器（Fabric / Quilt / Forge / NeoForge）的版本
 * 只描述增量，安装/启动时通过 {@link #merge(VersionJson, VersionJson)} 与父版本合并。
 */
public final class VersionJson {

    public final String id;
    public final String mainClass;
    public final String type;
    public final String releaseTime;
    public final String inheritsFrom;
    public final String minecraftArguments;
    public final List<Object> jvmArguments;
    public final List<Object> gameArguments;
    public final List<Library> libraries;

    public final String clientUrl;
    public final String clientSha1;
    public final long clientSize;

    public final String assetIndexId;
    public final String assetIndexUrl;
    public final String assetIndexSha1;
    public final String assets;
    public final int javaMajor;

    private final boolean javaMajorPresent;

    private VersionJson(Map<String, Object> m) {
        String os = Args.currentOsName();
        this.id = MiniJson.str(m, "id");
        this.mainClass = MiniJson.str(m, "mainClass");
        this.type = MiniJson.str(m, "type");
        this.releaseTime = MiniJson.str(m, "releaseTime");
        this.inheritsFrom = MiniJson.str(m, "inheritsFrom");
        this.minecraftArguments = MiniJson.str(m, "minecraftArguments");
        this.assets = MiniJson.str(m, "assets");

        Map<String, Object> args = MiniJson.map(m, "arguments");
        this.jvmArguments = MiniJson.list(args, "jvm");
        this.gameArguments = MiniJson.list(args, "game");

        List<Object> rawLibs = MiniJson.list(m, "libraries");
        List<Library> libs = new ArrayList<>(rawLibs.size());
        for (Object o : rawLibs) {
            if (o instanceof Map<?, ?>) {
                @SuppressWarnings("unchecked")
                Map<String, Object> lib = (Map<String, Object>) o;
                libs.add(Library.parse(lib, os));
            }
        }
        this.libraries = List.copyOf(libs);

        Map<String, Object> downloads = MiniJson.map(m, "downloads");
        Map<String, Object> client = MiniJson.map(downloads, "client");
        this.clientUrl = MiniJson.str(client, "url");
        this.clientSha1 = MiniJson.str(client, "sha1");
        this.clientSize = MiniJson.longv(client, "size");

        Map<String, Object> assetIndex = MiniJson.map(m, "assetIndex");
        this.assetIndexId = MiniJson.str(assetIndex, "id");
        this.assetIndexUrl = MiniJson.str(assetIndex, "url");
        this.assetIndexSha1 = MiniJson.str(assetIndex, "sha1");

        Map<String, Object> javaVersion = MiniJson.map(m, "javaVersion");
        int major = MiniJson.intv(javaVersion, "majorVersion");
        if (major <= 0) {
            String component = MiniJson.str(javaVersion, "component");
            if (component != null && component.chars().allMatch(Character::isDigit))
                major = Integer.parseInt(component);
        }
        this.javaMajorPresent = major > 0;
        this.javaMajor = major > 0 ? major : 8;

        boolean child = this.inheritsFrom != null && !this.inheritsFrom.isBlank();
        if (!child && this.mainClass == null)
            throw new IllegalArgumentException("版本 " + id + " 的 JSON 缺少 mainClass");
        if (!child && this.clientUrl == null)
            throw new IllegalArgumentException("版本 " + id + " 的 JSON 缺少客户端下载地址");
    }

    private VersionJson(String id, String mainClass, String type, String releaseTime,
                        String inheritsFrom, String minecraftArguments,
                        List<Object> jvmArguments, List<Object> gameArguments,
                        List<Library> libraries, String clientUrl, String clientSha1,
                        long clientSize, String assetIndexId, String assetIndexUrl,
                        String assetIndexSha1, String assets, int javaMajor,
                        boolean javaMajorPresent) {
        this.id = id;
        this.mainClass = mainClass;
        this.type = type;
        this.releaseTime = releaseTime;
        this.inheritsFrom = inheritsFrom;
        this.minecraftArguments = minecraftArguments;
        this.jvmArguments = List.copyOf(jvmArguments);
        this.gameArguments = List.copyOf(gameArguments);
        this.libraries = List.copyOf(libraries);
        this.clientUrl = clientUrl;
        this.clientSha1 = clientSha1;
        this.clientSize = clientSize;
        this.assetIndexId = assetIndexId;
        this.assetIndexUrl = assetIndexUrl;
        this.assetIndexSha1 = assetIndexSha1;
        this.assets = assets;
        this.javaMajor = javaMajor;
        this.javaMajorPresent = javaMajorPresent;
    }

    public static VersionJson parse(String json) {
        return new VersionJson(MiniJson.parseObject(json));
    }

    /** 合并父版本与加载器增量版本；child 的字段优先。 */
    public static VersionJson merge(VersionJson parent, VersionJson child) {
        String id = child.id != null ? child.id : parent.id;
        String mainClass = child.mainClass != null ? child.mainClass : parent.mainClass;
        String type = child.type != null ? child.type : parent.type;
        String releaseTime = child.releaseTime != null ? child.releaseTime : parent.releaseTime;
        String minecraftArguments = child.minecraftArguments != null
                ? child.minecraftArguments : parent.minecraftArguments;

        List<Object> jvm = new ArrayList<>(parent.jvmArguments);
        jvm.addAll(child.jvmArguments);
        List<Object> game = new ArrayList<>(parent.gameArguments);
        game.addAll(child.gameArguments);

        // 同一个 group:artifact:classifier 由子版本覆盖；保留 base 与不同 natives
        LinkedHashMap<String, Library> libs = new LinkedHashMap<>();
        for (Library lib : parent.libraries)
            libs.put(lib.mergeKey(), lib);
        for (Library lib : child.libraries)
            libs.put(lib.mergeKey(), lib);

        String clientUrl = child.clientUrl != null ? child.clientUrl : parent.clientUrl;
        String clientSha1 = child.clientSha1 != null ? child.clientSha1 : parent.clientSha1;
        long clientSize = child.clientUrl != null ? child.clientSize : parent.clientSize;

        String assetId = child.assetIndexId != null ? child.assetIndexId : parent.assetIndexId;
        String assetUrl = child.assetIndexUrl != null ? child.assetIndexUrl : parent.assetIndexUrl;
        String assetSha1 = child.assetIndexSha1 != null ? child.assetIndexSha1 : parent.assetIndexSha1;
        String assets = child.assets != null ? child.assets : parent.assets;
        int javaMajor = child.javaMajorPresent ? child.javaMajor : parent.javaMajor;

        if (mainClass == null)
            throw new IllegalArgumentException("合并后的版本 " + id + " 缺少 mainClass");
        if (clientUrl == null)
            throw new IllegalArgumentException("合并后的版本 " + id + " 缺少客户端下载地址");

        return new VersionJson(id, mainClass, type, releaseTime, null, minecraftArguments,
                jvm, game, new ArrayList<>(libs.values()), clientUrl, clientSha1, clientSize,
                assetId, assetUrl, assetSha1, assets, javaMajor,
                child.javaMajorPresent || parent.javaMajorPresent);
    }

    /** 是否使用旧式 minecraftArguments（1.12 及以下）。 */
    public boolean isLegacy() {
        return jvmArguments.isEmpty() && gameArguments.isEmpty() && minecraftArguments != null;
    }

    /** 显示用类型名。 */
    public String typeLabel() {
        if (type == null)
            return "未知";
        return switch (type) {
            case "release" -> "正式版";
            case "snapshot" -> "快照";
            case "old_beta" -> "远古 Beta";
            case "old_alpha" -> "远古 Alpha";
            default -> type;
        };
    }
}
