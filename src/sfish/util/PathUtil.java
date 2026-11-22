package sfish.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 路径工具。 */
public final class PathUtil {

    private PathUtil() {
    }

    public static Path ensureDir(Path dir) throws IOException {
        if (!Files.exists(dir))
            Files.createDirectories(dir);
        return dir;
    }

    public static long sizeOf(Path p) {
        try {
            return Files.isRegularFile(p) ? Files.size(p) : -1L;
        } catch (IOException e) {
            return -1L;
        }
    }

    public static String humanSize(long bytes) {
        if (bytes < 0)
            return "—";
        if (bytes < 1024)
            return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024)
            return String.format("%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024)
            return String.format("%.1f MB", mb);
        return String.format("%.2f GB", mb / 1024.0);
    }

    /** 空格安全的命令行形式（仅用于日志展示）。 */
    public static String quoteIfNeeded(String s) {
        if (s == null || s.isEmpty())
            return "\"\"";
        if (s.indexOf(' ') < 0 && s.indexOf('\t') < 0)
            return s;
        return '"' + s + '"';
    }
}
