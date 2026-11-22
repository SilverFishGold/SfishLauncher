package sfish.content;

/** 资源类型与对应游戏目录。 */
public enum ContentType {
    MOD("模组", "mods", "mod", 6),
    MODPACK("整合包", "modpacks", "modpack", 4471),
    RESOURCEPACK("资源包", "resourcepacks", "resourcepack", 12),
    SHADER("光影", "shaderpacks", "shader", 6552);

    public final String label;
    public final String folder;
    public final String modrinthType;
    public final int curseClassId;

    ContentType(String label, String folder, String modrinthType, int curseClassId) {
        this.label = label;
        this.folder = folder;
        this.modrinthType = modrinthType;
        this.curseClassId = curseClassId;
    }

    public boolean hasLoader() {
        return this == MOD || this == MODPACK;
    }
}
