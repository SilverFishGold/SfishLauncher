package sfish.content;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import sfish.net.HttpJson;
import sfish.util.MiniJson;

/** Modrinth v2 API。无需 API Key。 */
public final class ModrinthClient implements ContentClient {

    private static final String BASE = "https://api.modrinth.com/v2";

    @Override
    public List<Project> search(ContentType type, String query, String gameVersion, String loader,
                                int offset, int limit)
            throws IOException {
        StringBuilder url = new StringBuilder(BASE)
                .append("/search?limit=").append(Math.max(1, limit))
                .append("&offset=").append(Math.max(0, offset))
                .append("&index=downloads&query=")
                .append(enc(query == null ? "" : query));
        StringBuilder facets = new StringBuilder("[[\"project_type:")
                .append(type.modrinthType).append("\"]");
        if (gameVersion != null && !gameVersion.isBlank())
            facets.append(",[\"versions:").append(gameVersion).append("\"]");
        if (loader != null && !loader.isBlank() && type.hasLoader())
            facets.append(",[\"categories:").append(loader).append("\"]");
        facets.append(']');
        url.append("&facets=").append(enc(facets.toString()));

        HttpJson.Response r = HttpJson.get(url.toString(), Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException("Modrinth 搜索失败（HTTP " + r.status() + "）");
        Map<String, Object> json = MiniJson.parseObject(r.body());
        List<Project> out = new ArrayList<>();
        for (Object o : MiniJson.list(json, "hits")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            String id = MiniJson.str(m, "project_id");
            String title = MiniJson.str(m, "title");
            if (id == null || title == null)
                continue;
            out.add(new Project(id, MiniJson.str(m, "slug"), title,
                    MiniJson.str(m, "author"), strip(MiniJson.str(m, "description")),
                    MiniJson.str(m, "icon_url"), MiniJson.longv(m, "downloads"),
                    type, ContentSource.MODRINTH));
        }
        return out;
    }

    @Override
    public List<ProjectVersion> versions(Project project, String gameVersion, String loader)
            throws IOException {
        StringBuilder url = new StringBuilder(BASE).append("/project/")
                .append(enc(project.id())).append("/version");
        List<String> params = new ArrayList<>();
        if (gameVersion != null && !gameVersion.isBlank())
            params.add("game_versions=" + enc("[\"" + gameVersion + "\"]"));
        if (loader != null && !loader.isBlank() && project.type().hasLoader())
            params.add("loaders=" + enc("[\"" + loader + "\"]"));
        if (!params.isEmpty())
            url.append('?').append(String.join("&", params));

        HttpJson.Response r = HttpJson.get(url.toString(), Map.of("Accept", "application/json"));
        if (!r.ok())
            throw new IOException("Modrinth 版本获取失败（HTTP " + r.status() + "）");
        List<ProjectVersion> out = new ArrayList<>();
        for (Object o : MiniJson.parseArray(r.body())) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            Map<String, Object> file = primaryFile(MiniJson.list(m, "files"));
            if (file == null)
                continue;
            String urlFile = MiniJson.str(file, "url");
            String fileName = MiniJson.str(file, "filename");
            if (urlFile == null || fileName == null)
                continue;
            out.add(new ProjectVersion(
                    MiniJson.str(m, "id"),
                    MiniJson.str(m, "name"),
                    MiniJson.str(m, "version_number"),
                    strings(MiniJson.list(m, "game_versions")),
                    strings(MiniJson.list(m, "loaders")),
                    fileName, urlFile,
                    MiniJson.str(MiniJson.map(file, "hashes"), "sha1"),
                    MiniJson.longv(file, "size"),
                    shortDate(MiniJson.str(m, "date_published")),
                    MiniJson.longv(m, "downloads"),
                    MiniJson.str(m, "version_type"),
                    dependencies(m)));
        }
        return out;
    }

    /** 单独取一个版本，用于解析前置依赖里固定了 version_id 的情况。 */
    public ProjectVersion version(String versionId) throws IOException {
        HttpJson.Response r = HttpJson.get(BASE + "/version/" + enc(versionId),
                Map.of("Accept", "application/json"));
        if (!r.ok())
            return null;
        Object o = MiniJson.parse(r.body());
        if (!(o instanceof Map<?, ?>))
            return null;
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) o;
        Map<String, Object> file = primaryFile(MiniJson.list(m, "files"));
        if (file == null)
            return null;
        String urlFile = MiniJson.str(file, "url");
        String fileName = MiniJson.str(file, "filename");
        if (urlFile == null || fileName == null)
            return null;
        return new ProjectVersion(MiniJson.str(m, "id"), MiniJson.str(m, "name"),
                MiniJson.str(m, "version_number"),
                strings(MiniJson.list(m, "game_versions")),
                strings(MiniJson.list(m, "loaders")), fileName, urlFile,
                MiniJson.str(MiniJson.map(file, "hashes"), "sha1"),
                MiniJson.longv(file, "size"),
                shortDate(MiniJson.str(m, "date_published")),
                MiniJson.longv(m, "downloads"), MiniJson.str(m, "version_type"),
                dependencies(m));
    }

    /** 取前置项目的标题/图标信息。 */
    public Project project(String projectId, ContentType type) throws IOException {
        HttpJson.Response r = HttpJson.get(BASE + "/project/" + enc(projectId),
                Map.of("Accept", "application/json"));
        if (!r.ok())
            return null;
        Map<String, Object> m = MiniJson.parseObject(r.body());
        String id = MiniJson.str(m, "id");
        String title = MiniJson.str(m, "title");
        if (id == null || title == null)
            return null;
        List<Object> authorList = MiniJson.list(m, "authors");
        String author = "";
        if (!authorList.isEmpty() && authorList.get(0) instanceof Map<?, ?> a)
            author = MiniJson.str((Map<String, Object>) a, "name");
        return new Project(id, MiniJson.str(m, "slug"), title, author,
                strip(MiniJson.str(m, "description")), MiniJson.str(m, "icon_url"),
                MiniJson.longv(m, "downloads"), type, ContentSource.MODRINTH);
    }

    private static List<ProjectVersion.Dependency> dependencies(Map<String, Object> m) {
        List<ProjectVersion.Dependency> out = new ArrayList<>();
        for (Object o : MiniJson.list(m, "dependencies")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> d = (Map<String, Object>) o;
            String type = MiniJson.str(d, "dependency_type");
            String project = MiniJson.str(d, "project_id");
            String version = MiniJson.str(d, "version_id");
            if ("required".equalsIgnoreCase(type))
                out.add(new ProjectVersion.Dependency(project, version, type));
        }
        return out;
    }

    private static Map<String, Object> primaryFile(List<Object> files) {
        Map<String, Object> first = null;
        for (Object o : files) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (first == null)
                first = m;
            if (MiniJson.bool(m, "primary"))
                return m;
        }
        return first;
    }

    private static List<String> strings(List<Object> raw) {
        List<String> out = new ArrayList<>();
        for (Object o : raw)
            if (o != null)
                out.add(o.toString());
        return out;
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
