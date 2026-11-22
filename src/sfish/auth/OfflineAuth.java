package sfish.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 离线账号：玩家名 + 离线 UUID（MD5("OfflinePlayer:"+name) 的 version-3 UUID）。
 * 无需联网验证，适合单人 / 局域网。
 */
public final class OfflineAuth {

    private final String username;
    private final String uuid;

    public OfflineAuth(String username) {
        this.username = sanitize(username);
        this.uuid = offlineUuid(this.username);
    }

    public String username() {
        return username;
    }

    public String uuid() {
        return uuid;
    }

    /** 离线令牌固定为 "0"。 */
    public String accessToken() {
        return "0";
    }

    public String session() {
        return "0";
    }

    /** 离线账号的 user_type。 */
    public String userType() {
        return "legacy";
    }

    public String userProperties() {
        return "{}";
    }

    public static String offlineUuid(String name) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
            d[6] = (byte) ((d[6] & 0x0F) | 0x30);
            d[8] = (byte) ((d[8] & 0x3F) | 0x80);
            StringBuilder sb = new StringBuilder(32);
            for (byte b : d)
                sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少 MD5 支持", e);
        }
    }

    /** 去空白、截断到 16 字符；保留大小写（离线 UUID 与大小写相关）。 */
    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank())
            return "Player";
        String s = raw.trim().replaceAll("[\\s\\p{Cntrl}]", "");
        if (s.isEmpty())
            return "Player";
        return s.length() > 16 ? s.substring(0, 16) : s;
    }
}
