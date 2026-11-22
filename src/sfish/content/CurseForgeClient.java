package sfish.content;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import sfish.net.HttpJson;
import sfish.util.MiniJson;

/**
 * CurseForge 官方 API v1。
 * 需要 CurseForge API Key（console.curseforge.com）；Key 只保存在本地配置中。
 */
public final class CurseForgeClient implements ContentClient {

    private static final String BASE = "https://api.curseforge.com/v1";
    private static final long GAME_ID = 432;

    private final String apiKey;

    public CurseForgeClient(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    @Override
    public List<Project> search(ContentType type, String query, String gameVersion, String loader,
                                int offset, int limit)
            throws IOException {
        if (apiKey.isBlank())
            throw new IOException("请先在设置中填写 CurseForge API Key");
        StringBuilder url = new StringBuilder(BASE).append("/mods/search?gameId=").append(GAME_ID)
                .append("&classId=").append(type.curseClassId)
                .append("&sortField=6&sortOrder=desc&pageSize=").append(Math.max(1, limit))
                .append("&index=").append(Math.max(0, offset))
                .append("&searchFilter=").append(enc(query == null ? "" : query));
        if (gameVersion != null && !gameVersion.isBlank())
            url.append("&gameVersion=").append(enc(gameVersion));
        int loaderId = loaderId(loader);
        if (loaderId > 0 && type.hasLoader())
            url.append("&modLoaderType=").append(loaderId);

        Map<String, Object> json = get(url.toString());
        List<Project> out = new ArrayList<>();
        for (Object o : MiniJson.list(json, "data")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            long id = MiniJson.longv(m, "id");
            String name = MiniJson.str(m, "name");
            if (id <= 0 || name == null)
                continue;
            String author = "";
            List<Object> authors = MiniJson.list(m, "authors");
            if (!authors.isEmpty() && authors.get(0) instanceof Map<?, ?>) {
                @SuppressWarnings("unchecked")
                Map<String, Object> a = (Map<String, Object>) authors.get(0);
                author = MiniJson.str(a, "name");
            }
            Map<String, Object> logo = MiniJson.map(m, "logo");
            String icon = MiniJson.str(logo, "thumbnailUrl");
            if (icon == null)
                icon = MiniJson.str(logo, "url");
            out.add(new Project(String.valueOf(id), MiniJson.str(m, "slug"), name,
                    author == null ? "" : author, strip(MiniJson.str(m, "summary")),
                    icon, MiniJson.longv(m, "downloadCount"), type, ContentSource.CURSEFORGE));
        }
        return out;
    }

    @Override
    public List<ProjectVersion> versions(Project project, String gameVersion, String loader)
            throws IOException {
        if (apiKey.isBlank())
            throw new IOException("请先在设置中填写 CurseForge API Key");
        StringBuilder url = new StringBuilder(BASE).append("/mods/").append(project.id())
                .append("/files?pageSize=50");
        if (gameVersion != null && !gameVersion.isBlank())
            url.append("&gameVersion=").append(enc(gameVersion));
        int loaderId = loaderId(loader);
        if (loaderId > 0 && project.type().hasLoader())
            url.append("&modLoaderType=").append(loaderId);

        Map<String, Object> json = get(url.toString());
        List<ProjectVersion> out = new ArrayList<>();
        for (Object o : MiniJson.list(json, "data")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            long fileId = MiniJson.longv(m, "id");
            String fileName = MiniJson.str(m, "fileName");
            if (fileId <= 0 || fileName == null)
                continue;
            String download = MiniJson.str(m, "downloadUrl");
            if (download == null || download.isBlank())
                download = "https://edge.forgecdn.net/files/" + (fileId / 1000) + "/"
                        + String.format("%03d", fileId % 1000) + "/" + fileName;

            List<String> allVersions = new ArrayList<>();
            for (Object gv : MiniJson.list(m, "gameVersions"))
                if (gv != null)
                    allVersions.add(gv.toString());
            List<String> loaders = new ArrayList<>();
            List<String> gameVersions = new ArrayList<>();
            for (String v : allVersions) {
                if (isLoader(v))
                    loaders.add(v);
                else
                    gameVersions.add(v);
            }

            out.add(new ProjectVersion(
                    String.valueOf(fileId),
                    MiniJson.str(m, "displayName"),
                    MiniJson.str(m, "displayName"),
                    gameVersions, loaders, fileName, download,
                    MiniJson.str(MiniJson.map(m, "hashes"), "sha1"),
                    MiniJson.longv(m, "fileLength"),
                    shortDate(MiniJson.str(m, "fileDate")),
                    MiniJson.longv(m, "downloadCount"),
                    MiniJson.longv(m, "releaseType") == 2 ? "beta"
                            : MiniJson.longv(m, "releaseType") == 3 ? "alpha" : "release",
                    dependencies(m)));
        }
        return out;
    }

    /** CurseForge 前置项目信息。 */
    public Project project(String projectId, ContentType type) throws IOException {
        Map<String, Object> json = get(BASE + "/mods/" + projectId);
        Map<String, Object> m = MiniJson.map(json, "data");
        String id = String.valueOf(MiniJson.longv(m, "id"));
        String name = MiniJson.str(m, "name");
        if (name == null)
            return null;
        String author = "";
        List<Object> authors = MiniJson.list(m, "authors");
        if (!authors.isEmpty() && authors.get(0) instanceof Map<?, ?>)
            author = MiniJson.str((Map<String, Object>) authors.get(0), "name");
        Map<String, Object> logo = MiniJson.map(m, "logo");
        String icon = MiniJson.str(logo, "thumbnailUrl");
        if (icon == null)
            icon = MiniJson.str(logo, "url");
        return new Project(id, MiniJson.str(m, "slug"), name, author,
                strip(MiniJson.str(m, "summary")), icon,
                MiniJson.longv(m, "downloadCount"), type, ContentSource.CURSEFORGE);
    }

    private static List<ProjectVersion.Dependency> dependencies(Map<String, Object> m) {
        List<ProjectVersion.Dependency> out = new ArrayList<>();
        for (Object o : MiniJson.list(m, "dependencies")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> d = (Map<String, Object>) o;
            if (MiniJson.longv(d, "relationType") != 3)
                continue;
            long modId = MiniJson.longv(d, "modId");
            long fileId = MiniJson.longv(d, "fileId");
            if (modId > 0)
                out.add(new ProjectVersion.Dependency(String.valueOf(modId),
                        fileId > 0 ? String.valueOf(fileId) : null, "required"));
        }
        return out;
    }

    /** 整合包 manifest 中用 projectID/fileID 定位下载地址。 */
    public record RemoteFile(String fileName, String url, String sha1, long size) {
    }

    public RemoteFile file(long projectId, long fileId) throws IOException {
        if (apiKey.isBlank())
            throw new IOException("导入 CurseForge 整合包需要 API Key");
        Map<String, Object> json = get(BASE + "/mods/" + projectId + "/files/" + fileId);
        Map<String, Object> data = MiniJson.map(json, "data");
        String fileName = MiniJson.str(data, "fileName");
        String url = MiniJson.str(data, "downloadUrl");
        if (fileName == null)
            throw new IOException("CurseForge 文件不存在：" + projectId + "/" + fileId);
        if (url == null || url.isBlank())
            url = "https://edge.forgecdn.net/files/" + (fileId / 1000) + "/"
                    + String.format("%03d", fileId % 1000) + "/" + fileName;
        return new RemoteFile(fileName, url,
                MiniJson.str(MiniJson.map(data, "hashes"), "sha1"),
                MiniJson.longv(data, "fileLength"));
    }

    private Map<String, Object> get(String url) throws IOException {
        HttpJson.Response r = HttpJson.get(url, Map.of(
                "x-api-key", apiKey,
                "Accept", "application/json"));
        if (r.status() == 403)
            throw new IOException("CurseForge 拒绝了请求：API Key 无效或没有权限");
        if (r.status() == 429)
            throw new IOException("CurseForge 请求过于频繁，请稍后再试");
        if (!r.ok())
            throw new IOException("CurseForge 请求失败（HTTP " + r.status() + "）");
        return MiniJson.parseObject(r.body());
    }

    private static int loaderId(String loader) {
        if (loader == null)
            return 0;
        return switch (loader) {
            case "forge" -> 1;
            case "fabric" -> 4;
            case "quilt" -> 5;
            case "neoforge" -> 6;
            default -> 0;
        };
    }

    private static boolean isLoader(String value) {
        return switch (value) {
            case "Forge", "Fabric", "Quilt", "NeoForge", "LiteLoader", "Cauldron", "Rift" -> true;
            default -> false;
        };
    }

    private static String shortDate(String iso) {
        return iso == null || iso.length() < 10 ? "" : iso.substring(0, 10);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String strip(String html) {
        if (html == null)
            return "";
        String s = html.replaceAll("<[^>]+>", " ").replace("&amp;", "&")
                .replace("&quot;", "\"").replaceAll("\\s+", " ").trim();
        return s.length() > 180 ? s.substring(0, 177) + "…" : s;
    }
}
