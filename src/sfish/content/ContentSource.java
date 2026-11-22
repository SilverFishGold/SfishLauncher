package sfish.content;

/** 下载源。 */
public enum ContentSource {
    MODRINTH("Modrinth"),
    CURSEFORGE("CurseForge");

    public final String label;

    ContentSource(String label) {
        this.label = label;
    }
}
