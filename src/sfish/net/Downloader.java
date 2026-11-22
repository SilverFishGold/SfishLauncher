package sfish.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import sfish.util.Sha1;

/**
 * 下载引擎：多候选 URL 回退 + 单源重试 + SHA-1 校验 + 临时文件 + 字节进度。
 * 线程安全，可被安装器并发调用。
 */
public final class Downloader {

    @FunctionalInterface
    public interface Bytes {
        void onBytes(long done, long total);
    }

    private final HttpClient http;
    private final Consumer<String> logger;

    public Downloader(Consumer<String> logger) {
        this.logger = logger != null ? logger : s -> {
        };
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public String fetchText(List<String> candidates) throws IOException {
        IOException last = null;
        for (String url : candidates) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    HttpResponse<byte[]> resp = http.send(req(url),
                            HttpResponse.BodyHandlers.ofByteArray());
                    int code = resp.statusCode();
                    if (code >= 200 && code < 300)
                        return new String(resp.body(), StandardCharsets.UTF_8);
                    last = new IOException("HTTP " + code + "：" + host(url));
                    if (code < 500 && code != 429)
                        break;
                } catch (IOException e) {
                    last = e;
                    logger.accept("连接失败，重试 " + attempt + "/2：" + host(url));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("已取消", e);
                }
                sleep(400);
            }
        }
        throw new IOException("无法获取 " + (candidates.isEmpty() ? "内容" : host(candidates.get(0))), last);
    }

    /**
     * 下载一个文件。目标已存在且 SHA-1 匹配时直接返回；每个源最多尝试两次，
     * 仍失败再换下一个候选源。
     */
    public Path download(List<String> candidates, Path target, String sha1, String label,
                         Bytes bytes) throws IOException {
        if (Files.isRegularFile(target) && (sha1 == null || sha1.isBlank()
                || sha1.equalsIgnoreCase(Sha1.ofFile(target)))) {
            long size = Files.size(target);
            bytes.onBytes(size, size);
            return target;
        }
        Files.createDirectories(target.getParent());

        IOException last = null;
        for (String url : candidates) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                Path tmp = target.resolveSibling(target.getFileName() + ".part");
                long start = Files.isRegularFile(tmp) ? Files.size(tmp) : 0;
                try {
                    HttpResponse<InputStream> resp = http.send(req(url, start),
                            HttpResponse.BodyHandlers.ofInputStream());
                    int code = resp.statusCode();
                    if (code == 416 && start > 0) {
                        resp.body().close();
                        Files.deleteIfExists(tmp);
                        start = 0;
                        continue;
                    }
                    if (code < 200 || code >= 300) {
                        resp.body().close();
                        last = new IOException("HTTP " + code + "：" + label);
                        logger.accept("源不可用（HTTP " + code + "），尝试下一个源");
                        break;
                    }
                    boolean append = code == 206 && start > 0;
                    long contentLength = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
                    long total = contentLength < 0 ? -1 : append ? start + contentLength : contentLength;
                    long done = append ? start : 0;
                    try (InputStream in = resp.body();
                         OutputStream out = append
                                 ? Files.newOutputStream(tmp, java.nio.file.StandardOpenOption.APPEND)
                                 : Files.newOutputStream(tmp,
                                         java.nio.file.StandardOpenOption.CREATE,
                                         java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        long lastTick = 0;
                        while ((n = in.read(buf)) >= 0) {
                            out.write(buf, 0, n);
                            done += n;
                            long now = System.currentTimeMillis();
                            if (now - lastTick > 100 || done == total) {
                                bytes.onBytes(done, total);
                                lastTick = now;
                            }
                        }
                    }
                    if (total >= 0 && done != total) {
                        last = new IOException("下载不完整：" + label + "（" + done + "/" + total + "）");
                        logger.accept("连接中断，继续重试 " + attempt + "/2：" + label);
                        sleep(200);
                        continue;
                    }
                    if (sha1 != null && !sha1.isBlank()) {
                        String actual = Sha1.ofFile(tmp);
                        if (!actual.equalsIgnoreCase(sha1)) {
                            Files.deleteIfExists(tmp);
                            last = new IOException("文件校验失败：" + label);
                            logger.accept("SHA-1 不匹配，重试 " + attempt + "/2：" + label);
                            sleep(200);
                            continue;
                        }
                    }
                    try {
                        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
                                StandardCopyOption.ATOMIC_MOVE);
                    } catch (IOException atomicFailed) {
                        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    bytes.onBytes(done, done);
                    return target;
                } catch (IOException e) {
                    last = e;
                    // 保留 .part，下次启动/重试从断点继续。
                    logger.accept("下载失败：" + e.getMessage()
                            + (attempt == 1 ? "，继续重试" : "，尝试下一个源"));
                    if (attempt == 1)
                        sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("已取消", e);
                }
            }
        }
        throw new IOException("下载失败：" + label, last);
    }

    private static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? url : h;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static HttpRequest req(String url) {
        return req(url, 0);
    }

    private static HttpRequest req(String url, long start) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .GET()
                .timeout(Duration.ofMinutes(30))
                .header("User-Agent", "SFishLauncher/1.0 (Minecraft launcher)");
        if (start > 0)
            b.header("Range", "bytes=" + start + "-");
        return b.build();
    }
}
