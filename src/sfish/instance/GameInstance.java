package sfish.instance;

import java.nio.file.Path;

/** 一个游戏实例：独立游戏目录 + 一个版本（原版或加载器版本）。 */
public final class GameInstance {

    private final String id;
    private String name;
    private String versionId;
    private String gameDir;
    private String loader;
    private boolean isolated;
    private final long created;

    public GameInstance(String id, String name, String versionId, String gameDir,
                        String loader, long created) {
        this(id, name, versionId, gameDir, loader, created, false);
    }

    public GameInstance(String id, String name, String versionId, String gameDir,
                        String loader, long created, boolean isolated) {
        this.id = id;
        this.name = name;
        this.versionId = versionId == null ? "" : versionId;
        this.gameDir = gameDir == null ? "" : gameDir;
        this.loader = loader == null ? "" : loader;
        this.isolated = isolated;
        this.created = created;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String versionId() {
        return versionId;
    }

    public void setVersionId(String versionId) {
        this.versionId = versionId == null ? "" : versionId;
    }

    public String gameDir() {
        return gameDir;
    }

    public void setGameDir(String gameDir) {
        this.gameDir = gameDir == null ? "" : gameDir;
    }

    public String loader() {
        return loader;
    }

    public void setLoader(String loader) {
        this.loader = loader == null ? "" : loader;
    }

    public boolean isolated() {
        return isolated;
    }

    public void setIsolated(boolean isolated) {
        this.isolated = isolated;
    }

    public long created() {
        return created;
    }

    public Path gameDirPath(Path dataDir) {
        if (gameDir != null && !gameDir.isBlank())
            return Path.of(gameDir).toAbsolutePath().normalize();
        Path base = dataDir.resolve("instances").resolve(id);
        if (!isolated || versionId == null || versionId.isBlank())
            return base.resolve("game");
        String safe = versionId.replaceAll("[^A-Za-z0-9._-]", "_");
        return base.resolve("versions").resolve(safe).resolve("game");
    }
}
