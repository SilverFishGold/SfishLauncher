package sfish.content;

/** 搜索结果的统一项目模型。 */
public record Project(String id, String slug, String title, String author, String description,
                      String iconUrl, long downloads, ContentType type, ContentSource source) {
}
