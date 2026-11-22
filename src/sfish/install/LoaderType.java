package sfish.install;

/** 安装游戏版本时可选的模组加载器。 */
public enum LoaderType {
    NONE("原版"),
    FABRIC("Fabric"),
    QUILT("Quilt"),
    FORGE("Forge"),
    NEOFORGE("NeoForge");

    public final String label;

    LoaderType(String label) {
        this.label = label;
    }

    public boolean isLoader() {
        return this != NONE;
    }
}
