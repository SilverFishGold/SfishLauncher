package sfish.version;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import sfish.util.MiniJson;

/** Mojang 版本清单（version_manifest_v2.json）。 */
public final class VersionManifest {

    public static final class Entry {
        public final String id;
        public final String url;
        public final String type;
        /** 清单最后修改时间；老版本可能都是同一天，不适合展示。 */
        public final String time;
        /** 实际发布时间，用于排序与展示。 */
        public final String releaseTime;

        public Entry(String id, String url, String type, String time, String releaseTime) {
            this.id = id;
            this.url = url;
            this.type = type;
            this.time = time;
            this.releaseTime = releaseTime;
        }

        public boolean isRelease() {
            return "release".equals(type);
        }

        public boolean isSnapshot() {
            return "snapshot".equals(type);
        }

        public String typeLabel() {
            if (type == null)
                return "未知";
            return switch (type) {
                case "release" -> "正式版";
                case "snapshot" -> "快照";
                case "modded" -> "模组";
                case "old_beta" -> "远古 Beta";
                case "old_alpha" -> "远古 Alpha";
                default -> type;
            };
        }

        public String date() {
            String t = releaseTime != null ? releaseTime : time;
            if (t == null || t.length() < 10)
                return "—";
            return t.substring(0, 10).replace('-', '.');
        }

        @Override
        public String toString() {
            return id == null ? "" : id;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Entry e && (id == null ? e.id == null : id.equals(e.id));
        }

        @Override
        public int hashCode() {
            return id == null ? 0 : id.hashCode();
        }
    }

    public final List<Entry> versions;
    public final String latestRelease;
    public final String latestSnapshot;

    private VersionManifest(List<Entry> versions, String latestRelease, String latestSnapshot) {
        this.versions = List.copyOf(versions);
        this.latestRelease = latestRelease;
        this.latestSnapshot = latestSnapshot;
    }

    public static VersionManifest parse(String json) {
        Map<String, Object> m = MiniJson.parseObject(json);
        List<Entry> entries = new ArrayList<>();
        for (Object o : MiniJson.list(m, "versions")) {
            if (!(o instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> e = (Map<String, Object>) o;
            String id = MiniJson.str(e, "id");
            if (id == null)
                continue;
            String time = MiniJson.str(e, "time");
            String releaseTime = MiniJson.str(e, "releaseTime");
            entries.add(new Entry(id, MiniJson.str(e, "url"), MiniJson.str(e, "type"),
                    time, releaseTime != null ? releaseTime : time));
        }
        Map<String, Object> latest = MiniJson.map(m, "latest");
        return new VersionManifest(entries,
                MiniJson.str(latest, "release"), MiniJson.str(latest, "snapshot"));
    }

    public List<Entry> sortedNewestFirst() {
        List<Entry> copy = new ArrayList<>(versions);
        copy.sort(Comparator.comparing((Entry e) -> e.releaseTime == null ? "" : e.releaseTime)
                .reversed());
        return copy;
    }

    public Entry find(String id) {
        for (Entry e : versions)
            if (e.id.equals(id))
                return e;
        return null;
    }

    public Entry latestReleaseEntry() {
        return find(latestRelease);
    }

    public Entry latestSnapshotEntry() {
        return find(latestSnapshot);
    }
}
