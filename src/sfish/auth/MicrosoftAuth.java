package sfish.auth;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;

import sfish.net.HttpJson;
import sfish.util.JsonText;
import sfish.util.MiniJson;

/**
 * Microsoft / Xbox Live / Minecraft Services 登录。
 *
 * <p>使用官方 Minecraft 启动器的 Live 设备码流程：用户在 microsoft.com/link
 * 输入代码并授权，启动器轮询令牌，再经 Xbox Live → XSTS → Minecraft Services
 * 换取游戏 access token。只保存 refresh token 与展示用资料，不接触密码。
 *
 * <p>客户端 ID 为 Minecraft 官方启动器使用的 Live 客户端；设备码流程不依赖
 * Azure 应用注册，因此开箱可用。
 */
public final class MicrosoftAuth {

    public static final String CLIENT_ID = "00000000402b5328";
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String DEVICE_CODE_URL = "https://login.live.com/oauth20_connect.srf";
    private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";

    public record DeviceCode(String userCode, String verificationUri, String deviceCode,
                             int interval, int expiresIn, String message) {
        public String completeUri() {
            return verificationUri + "?otc=" + userCode;
        }
    }

    public record Session(String name, String uuid, String accessToken, String refreshToken,
                          long expiresAt, String xuid, String skinUrl) {
    }

    public DeviceCode requestDeviceCode() throws IOException {
        HttpJson.Response r = HttpJson.postForm(DEVICE_CODE_URL, Map.of(
                "client_id", CLIENT_ID,
                "scope", SCOPE,
                "response_type", "device_code"), Map.of("Accept", "application/json"));
        Map<String, Object> m = objectOrThrow(r, "无法获取 Microsoft 登录代码");
        String userCode = MiniJson.str(m, "user_code");
        String deviceCode = MiniJson.str(m, "device_code");
        String uri = MiniJson.str(m, "verification_uri");
        if (userCode == null || deviceCode == null || uri == null)
            throw new IOException("Microsoft 返回的登录代码不完整");
        return new DeviceCode(userCode, uri, deviceCode,
                Math.max(1, MiniJson.intv(m, "interval")),
                Math.max(60, MiniJson.intv(m, "expires_in")),
                MiniJson.str(m, "message"));
    }

    /** 轮询设备码，直到用户完成授权、取消或代码过期。 */
    public Session awaitLogin(DeviceCode code, BooleanSupplier cancelled) throws Exception {
        long deadline = System.currentTimeMillis()
                + Math.min(code.expiresIn(), 900) * 1000L;
        long interval = Math.max(1, code.interval()) * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (cancelled.getAsBoolean())
                throw new IOException("已取消登录");
            Thread.sleep(interval);
            if (cancelled.getAsBoolean())
                throw new IOException("已取消登录");

            HttpJson.Response r = HttpJson.postForm(TOKEN_URL, Map.of(
                    "client_id", CLIENT_ID,
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
                    "device_code", code.deviceCode()), Map.of("Accept", "application/json"));
            Map<String, Object> m = MiniJson.parseObject(r.body());
            String error = MiniJson.str(m, "error");
            if (error != null) {
                switch (error) {
                    case "authorization_pending" -> {
                        continue;
                    }
                    case "slow_down" -> {
                        interval += 5000;
                        continue;
                    }
                    case "expired_token" -> throw new IOException("登录代码已过期，请重新获取");
                    case "authorization_declined", "access_denied" ->
                            throw new IOException("你取消了 Microsoft 授权");
                    default -> throw new IOException("Microsoft 登录失败："
                            + MiniJson.str(m, "error_description"));
                }
            }
            String access = MiniJson.str(m, "access_token");
            String refresh = MiniJson.str(m, "refresh_token");
            int expires = MiniJson.intv(m, "expires_in");
            if (access == null)
                throw new IOException("Microsoft 未返回访问令牌");
            return completeLogin(access, refresh, expires);
        }
        throw new IOException("登录超时，请重新获取代码");
    }

    public Session refresh(String refreshToken) throws IOException {
        if (refreshToken == null || refreshToken.isBlank())
            throw new IOException("没有可用的刷新令牌，请重新登录");
        HttpJson.Response r = HttpJson.postForm(TOKEN_URL, Map.of(
                "client_id", CLIENT_ID,
                "grant_type", "refresh_token",
                "refresh_token", refreshToken,
                "scope", SCOPE), Map.of("Accept", "application/json"));
        Map<String, Object> m = objectOrThrow(r, "Microsoft 登录已过期，请重新登录");
        String access = MiniJson.str(m, "access_token");
        String refresh = MiniJson.str(m, "refresh_token");
        int expires = MiniJson.intv(m, "expires_in");
        if (access == null)
            throw new IOException("Microsoft 登录已过期，请重新登录");
        return completeLogin(access, refresh != null ? refresh : refreshToken, expires);
    }

    // ---------- Xbox Live → Minecraft ----------

    private Session completeLogin(String liveAccess, String refreshToken, int expiresIn)
            throws IOException {
        // 1. Xbox Live user token
        String xboxBody = "{\"Properties\":{\"AuthMethod\":\"RPS\","
                + "\"SiteName\":\"user.auth.xboxlive.com\","
                + "\"RpsTicket\":" + JsonText.quote("d=" + liveAccess) + "},"
                + "\"RelyingParty\":\"http://auth.xboxlive.com\",\"TokenType\":\"JWT\"}";
        HttpJson.Response xbox = HttpJson.postJson(
                "https://user.auth.xboxlive.com/user/authenticate", xboxBody,
                Map.of("Accept", "application/json"));
        Map<String, Object> xboxJson = objectOrThrow(xbox, "Xbox Live 认证失败");
        String xboxToken = MiniJson.str(xboxJson, "Token");
        String uhs = firstClaim(xboxJson, "uhs");
        if (xboxToken == null || uhs == null)
            throw new IOException("Xbox Live 返回的令牌不完整");

        // 2. XSTS token
        String xstsBody = "{\"Properties\":{\"SandboxId\":\"RETAIL\","
                + "\"UserTokens\":[" + JsonText.quote(xboxToken) + "]},"
                + "\"RelyingParty\":\"rp://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}";
        HttpJson.Response xsts = HttpJson.postJson(
                "https://xsts.auth.xboxlive.com/xsts/authorize", xstsBody,
                Map.of("Accept", "application/json"));
        if (!xsts.ok()) {
            Map<String, Object> err = safeObject(xsts.body());
            long xerr = err == null ? 0 : MiniJson.longv(err, "XErr");
            throw new IOException(xstsMessage(xerr));
        }
        Map<String, Object> xstsJson = objectOrThrow(xsts, "Xbox 授权失败");
        String xstsToken = MiniJson.str(xstsJson, "Token");
        String xuid = firstClaim(xstsJson, "xid");
        if (xstsToken == null)
            throw new IOException("Xbox 返回的 XSTS 令牌不完整");

        // 3. Minecraft access token
        String mcBody = "{\"identityToken\":" + JsonText.quote("XBL3.0 x=" + uhs + ";" + xstsToken) + "}";
        HttpJson.Response mc = HttpJson.postJson(
                "https://api.minecraftservices.com/authentication/login_with_xbox", mcBody,
                Map.of("Accept", "application/json"));
        Map<String, Object> mcJson = objectOrThrow(mc, "Minecraft 登录失败（该账号可能未拥有游戏）");
        String accessToken = MiniJson.str(mcJson, "access_token");
        int mcExpires = MiniJson.intv(mcJson, "expires_in");
        if (accessToken == null)
            throw new IOException("Minecraft 未返回访问令牌");

        // 4. Profile
        HttpJson.Response profile = HttpJson.get(
                "https://api.minecraftservices.com/minecraft/profile",
                Map.of("Authorization", "Bearer " + accessToken));
        if (!profile.ok()) {
            if (profile.status() == 404)
                throw new IOException("该 Microsoft 账号未购买 Minecraft: Java Edition");
            throw new IOException("获取 Minecraft 档案失败（HTTP " + profile.status() + "）");
        }
        Map<String, Object> p = objectOrThrow(profile, "获取 Minecraft 档案失败");
        String name = MiniJson.str(p, "name");
        String uuid = MiniJson.str(p, "id");
        if (name == null || uuid == null)
            throw new IOException("Minecraft 档案数据不完整");
        String skin = null;
        List<Object> skins = MiniJson.list(p, "skins");
        if (!skins.isEmpty() && skins.get(0) instanceof Map<?, ?>) {
            @SuppressWarnings("unchecked")
            Map<String, Object> s = (Map<String, Object>) skins.get(0);
            skin = MiniJson.str(s, "url");
        }

        long expiresAt = System.currentTimeMillis()
                + Math.max(60, mcExpires) * 1000L - 60_000L;
        return new Session(name, uuid, accessToken, refreshToken, expiresAt,
                xuid == null ? "" : xuid, skin);
    }

    private static String firstClaim(Map<String, Object> json, String key) {
        List<Object> xui = MiniJson.list(MiniJson.map(json, "DisplayClaims"), "xui");
        if (xui.isEmpty() || !(xui.get(0) instanceof Map<?, ?>))
            return null;
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) xui.get(0);
        return MiniJson.str(first, key);
    }

    private static Map<String, Object> objectOrThrow(HttpJson.Response r, String message)
            throws IOException {
        if (!r.ok()) {
            Map<String, Object> err = safeObject(r.body());
            String detail = err == null ? null : MiniJson.str(err, "error_description");
            if (detail == null && err != null)
                detail = MiniJson.str(err, "errorMessage");
            throw new IOException(message + (detail == null ? "（HTTP " + r.status() + "）" : "：" + detail));
        }
        return MiniJson.parseObject(r.body());
    }

    private static Map<String, Object> safeObject(String body) {
        try {
            return MiniJson.parseObject(body);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String xstsMessage(long xerr) {
        if (xerr == 2148916233L)
            return "该 Microsoft 账号还没有 Xbox 档案，请先登录 xbox.com 创建";
        if (xerr == 2148916235L)
            return "当前地区不支持 Xbox Live";
        if (xerr == 2148916236L || xerr == 2148916237L)
            return "该账号需要在 Xbox 页面完成成人验证";
        if (xerr == 2148916238L)
            return "未成年账号需要先加入 Microsoft 家庭组";
        return "Xbox 授权失败（XErr " + xerr + "）";
    }

    /** 表单编码辅助（保留给外部调用）。 */
    public static String form(Map<String, String> values) {
        StringJoiner joiner = new StringJoiner("&");
        for (Map.Entry<String, String> e : values.entrySet())
            joiner.add(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                    + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        return joiner.toString();
    }
}
