package sfish.net;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.StringJoiner;

import sfish.util.MiniJson;

/** 轻量 HTTP JSON 客户端（Microsoft OAuth / Modrinth / CurseForge）。 */
public final class HttpJson {

    public record Response(int status, String body) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    private HttpJson() {
    }

    public static Response get(String url, Map<String, String> headers) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .GET()
                .timeout(Duration.ofSeconds(45))
                .header("User-Agent", "SFishLauncher/1.1 (Minecraft launcher)");
        apply(b, headers);
        return send(b.build());
    }

    public static Response postForm(String url, Map<String, String> form,
                                    Map<String, String> headers) throws IOException {
        String body = encodeForm(form);
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .header("User-Agent", "SFishLauncher/1.1 (Minecraft launcher)")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        apply(b, headers);
        return send(b.build());
    }

    public static Response postJson(String url, String json,
                                    Map<String, String> headers) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "SFishLauncher/1.1 (Minecraft launcher)")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        apply(b, headers);
        return send(b.build());
    }

    public static Map<String, Object> parseObject(Response r) {
        return MiniJson.parseObject(r.body());
    }

    private static Response send(HttpRequest req) throws IOException {
        try {
            HttpResponse<String> resp = CLIENT.send(req,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(resp.statusCode(), resp.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求已取消", e);
        }
    }

    private static void apply(HttpRequest.Builder b, Map<String, String> headers) {
        if (headers != null)
            headers.forEach(b::header);
    }

    private static String encodeForm(Map<String, String> form) {
        StringJoiner joiner = new StringJoiner("&");
        for (Map.Entry<String, String> e : form.entrySet()) {
            if (e.getValue() == null)
                continue;
            joiner.add(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                    + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        }
        return joiner.toString();
    }
}
