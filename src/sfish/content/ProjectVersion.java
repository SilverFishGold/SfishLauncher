package sfish.content;

import java.util.List;

/** 某个项目的可下载文件（一个版本可能对应多个 loader 文件，这里取主文件）。 */
public record ProjectVersion(String id, String name, String versionNumber,
                             List<String> gameVersions, List<String> loaders,
                             String fileName, String url, String sha1, long size,
                             String date, long downloads, String versionType,
                             List<Dependency> dependencies) {

    /** Modrinth/CurseForge 的前置依赖。projectId 可能为空，versionId 也可能为空。 */
    public record Dependency(String projectId, String versionId, String type) {
        public boolean required() {
            return "required".equalsIgnoreCase(type);
        }
    }

    public boolean isRelease() {
        return versionType == null || versionType.isBlank()
                || "release".equalsIgnoreCase(versionType);
    }

    public String channel() {
        if (isRelease())
            return "正式版";
        return "beta".equalsIgnoreCase(versionType) ? "Beta" : "Alpha";
    }

    public String label() {
        String v = versionNumber == null || versionNumber.isBlank() ? name : versionNumber;
        String gv = gameVersions == null || gameVersions.isEmpty()
                ? "" : " · " + String.join(", ", gameVersions.subList(0, Math.min(2, gameVersions.size())));
        return (v == null ? "—" : v) + gv;
    }
}
