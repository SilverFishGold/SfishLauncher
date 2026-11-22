package sfish.content;

import java.io.IOException;
import java.util.List;

/** 内容源客户端。 */
public interface ContentClient {

    default List<Project> search(ContentType type, String query, String gameVersion, String loader)
            throws IOException {
        return search(type, query, gameVersion, loader, 0, 20);
    }

    List<Project> search(ContentType type, String query, String gameVersion, String loader,
                         int offset, int limit) throws IOException;

    List<ProjectVersion> versions(Project project, String gameVersion, String loader)
            throws IOException;

    /** 资源详情，用于前置模组解析；不支持时返回 null。 */
    default Project project(String projectId, ContentType type) throws IOException {
        return null;
    }

    /** 指定版本，用于前置模组固定版本；不支持时返回 null。 */
    default ProjectVersion version(String versionId) throws IOException {
        return null;
    }
}
