package sfish.net;

import java.util.ArrayList;
import java.util.List;

/**
 * 下载源：Mojang 官方端点 + BMCLAPI 镜像的前缀改写表。
 * 一个官方 URL 命中一条规则后，生成「优先源 → 备用源」候选列表。
 */
public final class Mirror {

    public enum Source {
        AUTO("自动选择", "镜像优先，失败时回退官方源"),
        OFFICIAL("仅官方", "只连接 Mojang 官方服务器"),
        MIRROR("仅镜像", "只使用 BMCLAPI 国内镜像");

        public final String label;
        public final String hint;

        Source(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }

        public static Source from(String s) {
            if (s == null)
                return AUTO;
            try {
                return valueOf(s.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return AUTO;
            }
        }
    }

    private record Rule(String official, String mirror) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("https://piston-meta.mojang.com/mc/game/", "https://bmclapi2.bangbang93.com/mc/game/"),
            new Rule("https://piston-meta.mojang.com/", "https://bmclapi2.bangbang93.com/"),
            new Rule("https://piston-data.mojang.com/", "https://bmclapi2.bangbang93.com/"),
            new Rule("https://launchermeta.mojang.com/", "https://bmclapi2.bangbang93.com/"),
            new Rule("https://launcher.mojang.com/", "https://bmclapi2.bangbang93.com/"),
            new Rule("https://resources.download.minecraft.net/", "https://bmclapi2.bangbang93.com/assets/"),
            new Rule("https://libraries.minecraft.net/", "https://bmclapi2.bangbang93.com/libraries/"),
            new Rule("https://repo1.maven.org/maven2/", "https://mirrors.cloud.tencent.com/nexus/repository/maven-public/"),
            new Rule("https://repo.maven.apache.org/maven2/", "https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
    );

    private volatile Source source;

    public Mirror(Source source) {
        this.source = source == null ? Source.AUTO : source;
    }

    public Source source() {
        return source;
    }

    public void setSource(Source source) {
        if (source != null)
            this.source = source;
    }

    public List<String> candidates(String officialUrl) {
        if (officialUrl == null || officialUrl.isBlank())
            return List.of();
        if (source == Source.OFFICIAL)
            return List.of(officialUrl);

        String mirrorUrl = rewrite(officialUrl);
        if (mirrorUrl == null)
            return List.of(officialUrl);
        if (source == Source.MIRROR)
            return List.of(mirrorUrl);
        return List.of(mirrorUrl, officialUrl);
    }

    private static String rewrite(String url) {
        for (Rule r : RULES) {
            if (url.startsWith(r.official))
                return r.mirror + url.substring(r.official.length());
        }
        return null;
    }

    public static List<String> dedupe(List<String> in) {
        List<String> out = new ArrayList<>(in.size());
        for (String s : in)
            if (s != null && !s.isBlank() && !out.contains(s))
                out.add(s);
        return out;
    }
}
