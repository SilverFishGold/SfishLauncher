package sfish.version;

import java.util.LinkedHashMap;
import java.util.Map;

import sfish.util.MiniJson;

/** 资源索引：对象名 → SHA-1 + 大小。 */
public final class AssetIndex {

    public static final class ObjectInfo {
        public final String hash;
        public final long size;

        ObjectInfo(String hash, long size) {
            this.hash = hash;
            this.size = size;
        }

        public String location() {
            return hash.substring(0, 2) + "/" + hash;
        }
    }

    public final Map<String, ObjectInfo> objects;
    public final boolean mapToResources;

    private AssetIndex(Map<String, ObjectInfo> objects, boolean mapToResources) {
        this.objects = Map.copyOf(objects);
        this.mapToResources = mapToResources;
    }

    public static AssetIndex parse(String json) {
        Map<String, Object> m = MiniJson.parseObject(json);
        Map<String, ObjectInfo> objs = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : MiniJson.map(m, "objects").entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> o = (Map<String, Object>) e.getValue();
            String hash = MiniJson.str(o, "hash");
            if (hash == null || hash.length() < 2)
                continue;
            objs.put(e.getKey(), new ObjectInfo(hash, MiniJson.longv(o, "size")));
        }
        return new AssetIndex(objs, MiniJson.bool(m, "map_to_resources"));
    }
}
