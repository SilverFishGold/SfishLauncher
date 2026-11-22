package sfish.instance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import sfish.core.Config;
import sfish.util.JsonText;
import sfish.util.MiniJson;

/** 实例持久化：data/instances/&lt;id&gt;/instance.json。 */
public final class InstanceStore {

    private final Path dataDir;
    private final Path instancesDir;

    public InstanceStore(Path dataDir) {
        this.dataDir = dataDir;
        this.instancesDir = dataDir.resolve("instances");
    }

    public Path dataDir() {
        return dataDir;
    }

    public List<GameInstance> load(Config config) throws IOException {
        Files.createDirectories(instancesDir);
        List<GameInstance> list = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(instancesDir)) {
            for (Path dir : ds) {
                if (!Files.isDirectory(dir))
                    continue;
                Path json = dir.resolve("instance.json");
                if (!Files.isRegularFile(json))
                    continue;
                try {
                    GameInstance i = parse(Files.readString(json, StandardCharsets.UTF_8));
                    if (i != null)
                        list.add(i);
                } catch (RuntimeException ignored) {
                }
            }
        }
        list.sort(Comparator.comparingLong(GameInstance::created));

        if (list.isEmpty()) {
            String version = config.lastVersion == null ? "" : config.lastVersion;
            Path game = config.gameDir != null && !config.gameDir.isBlank()
                    ? Path.of(config.gameDir).toAbsolutePath().normalize()
                    : dataDir.resolve("game");
            Files.createDirectories(game);
            GameInstance def = new GameInstance("default", "默认实例", version,
                    game.toString(), loaderLabel(version), System.currentTimeMillis(), false);
            save(def);
            list.add(def);
        }
        return list;
    }

    public GameInstance create(String name, String versionId, Path gameDir, String loader)
            throws IOException {
        return create(name, versionId, gameDir, loader, false);
    }

    public GameInstance create(String name, String versionId, Path gameDir, String loader,
                               boolean isolated) throws IOException {
        String id;
        do {
            id = "inst-" + Long.toString(System.currentTimeMillis(), 36)
                    + "-" + Integer.toString(ThreadLocalRandom.current().nextInt(1296), 36);
        } while (Files.exists(instancesDir.resolve(id)));
        Path dir = instancesDir.resolve(id);
        Files.createDirectories(dir);
        GameInstance i = new GameInstance(id, name, versionId,
                gameDir == null ? "" : gameDir.toString(),
                loader == null ? loaderLabel(versionId) : loader,
                System.currentTimeMillis(), isolated);
        Path game = gameDir != null ? gameDir : i.gameDirPath(dataDir);
        Files.createDirectories(game);
        save(i);
        return i;
    }

    public void save(GameInstance instance) throws IOException {
        Path dir = instancesDir.resolve(instance.id());
        Files.createDirectories(dir);
        String json = "{\n"
                + "  \"id\": " + JsonText.quote(instance.id()) + ",\n"
                + "  \"name\": " + JsonText.quote(instance.name()) + ",\n"
                + "  \"version\": " + JsonText.quote(instance.versionId()) + ",\n"
                + "  \"gameDir\": " + JsonText.quote(instance.gameDir()) + ",\n"
                + "  \"loader\": " + JsonText.quote(instance.loader()) + ",\n"
                + "  \"isolated\": " + instance.isolated() + ",\n"
                + "  \"created\": " + instance.created() + "\n"
                + "}\n";
        Files.writeString(dir.resolve("instance.json"), json, StandardCharsets.UTF_8);
    }

    /** 删除实例目录；自定义在实例目录之外的游戏目录不会被删除。 */
    public void delete(GameInstance instance) {
        Path dir = instancesDir.resolve(instance.id());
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

    public static String loaderLabel(String versionId) {
        if (versionId == null)
            return "";
        String v = versionId.toLowerCase();
        if (v.contains("fabric"))
            return "Fabric";
        if (v.contains("quilt"))
            return "Quilt";
        if (v.contains("neoforge"))
            return "NeoForge";
        if (v.contains("forge"))
            return "Forge";
        return "原版";
    }

    private static GameInstance parse(String json) {
        Map<String, Object> m = MiniJson.parseObject(json);
        String id = MiniJson.str(m, "id");
        String name = MiniJson.str(m, "name");
        if (id == null || name == null)
            return null;
        return new GameInstance(id, name, MiniJson.str(m, "version"),
                MiniJson.str(m, "gameDir"), MiniJson.str(m, "loader"),
                MiniJson.longv(m, "created"), Boolean.TRUE.equals(m.get("isolated")));
    }
}
