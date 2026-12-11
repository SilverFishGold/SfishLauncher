package sfish.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** 本地配置：data/sfish.properties（UTF-8）。 */
public final class Config {

    public String username = "Player";
    public int memoryMb = 4096;
    public String gameDir = "";
    public String javaPath = "";
    public int width = 0;
    public int height = 0;
    public boolean fullscreen = false;
    public String source = "AUTO";
    public String lastVersion = "";
    public String jvmArgs = "";
    public String accentColor = "#2F6BFF";
    public String backgroundColor = "#F5F8FF";
    public String backgroundImage = "";
    public String themeMode = "light";
    public double backgroundOpacity = 1.0;

    /** 账号类型：offline / microsoft。 */
    public String accountType = "offline";
    public String msRefreshToken = "";
    public String msAccessToken = "";
    public String msName = "";
    public String msUuid = "";
    public String msXuid = "";
    public String msSkin = "";
    public long msExpiresAt = 0L;

    /** CurseForge 官方 API Key（可选；填写后才能搜索 CurseForge）。 */
    public String curseForgeKey = "";

    /** 当前选中的实例 id。 */
    public String currentInstanceId = "";

    public static Config load(Path file) {
        Config c = new Config();
        if (file == null || !Files.isRegularFile(file))
            return c;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | IllegalArgumentException ignored) {
            return c;
        }
        c.username = p.getProperty("username", c.username);
        c.memoryMb = parseInt(p.getProperty("memoryMb"), c.memoryMb);
        c.gameDir = p.getProperty("gameDir", c.gameDir);
        c.javaPath = p.getProperty("javaPath", c.javaPath);
        c.width = parseInt(p.getProperty("width"), c.width);
        c.height = parseInt(p.getProperty("height"), c.height);
        c.fullscreen = Boolean.parseBoolean(p.getProperty("fullscreen", "false"));
        c.source = p.getProperty("source", c.source);
        c.lastVersion = p.getProperty("lastVersion", c.lastVersion);
        c.jvmArgs = p.getProperty("jvmArgs", c.jvmArgs);
        c.accentColor = p.getProperty("accentColor", c.accentColor);
        c.backgroundColor = p.getProperty("backgroundColor", c.backgroundColor);
        c.backgroundImage = p.getProperty("backgroundImage", c.backgroundImage);
        c.themeMode = p.getProperty("themeMode", c.themeMode);
        c.backgroundOpacity = parseDouble(p.getProperty("backgroundOpacity"), c.backgroundOpacity);
        c.accountType = p.getProperty("accountType", c.accountType);
        c.msRefreshToken = p.getProperty("msRefreshToken", c.msRefreshToken);
        c.msAccessToken = p.getProperty("msAccessToken", c.msAccessToken);
        c.msName = p.getProperty("msName", c.msName);
        c.msUuid = p.getProperty("msUuid", c.msUuid);
        c.msXuid = p.getProperty("msXuid", c.msXuid);
        c.msSkin = p.getProperty("msSkin", c.msSkin);
        c.msExpiresAt = parseLong(p.getProperty("msExpiresAt"), c.msExpiresAt);
        c.curseForgeKey = p.getProperty("curseForgeKey", c.curseForgeKey);
        c.currentInstanceId = p.getProperty("currentInstanceId", c.currentInstanceId);
        c.memoryMb = Math.max(512, Math.min(c.memoryMb, 32768));
        if (c.username == null || c.username.isBlank())
            c.username = "Player";
        if (c.username.length() > 16)
            c.username = c.username.substring(0, 16);
        return c;
    }

    public void save(Path file) {
        Properties p = new Properties();
        p.setProperty("username", username == null ? "Player" : username);
        p.setProperty("memoryMb", String.valueOf(memoryMb));
        p.setProperty("gameDir", gameDir == null ? "" : gameDir);
        p.setProperty("javaPath", javaPath == null ? "" : javaPath);
        p.setProperty("width", String.valueOf(Math.max(0, width)));
        p.setProperty("height", String.valueOf(Math.max(0, height)));
        p.setProperty("fullscreen", String.valueOf(fullscreen));
        p.setProperty("source", source == null ? "AUTO" : source);
        p.setProperty("lastVersion", lastVersion == null ? "" : lastVersion);
        p.setProperty("jvmArgs", jvmArgs == null ? "" : jvmArgs);
        p.setProperty("accentColor", accentColor == null ? "#2F6BFF" : accentColor);
        p.setProperty("backgroundColor", backgroundColor == null ? "#F5F8FF" : backgroundColor);
        p.setProperty("backgroundImage", backgroundImage == null ? "" : backgroundImage);
        p.setProperty("themeMode", themeMode == null ? "light" : themeMode);
        p.setProperty("backgroundOpacity", String.valueOf(backgroundOpacity));
        p.setProperty("accountType", accountType == null ? "offline" : accountType);
        p.setProperty("msRefreshToken", msRefreshToken == null ? "" : msRefreshToken);
        p.setProperty("msAccessToken", msAccessToken == null ? "" : msAccessToken);
        p.setProperty("msName", msName == null ? "" : msName);
        p.setProperty("msUuid", msUuid == null ? "" : msUuid);
        p.setProperty("msXuid", msXuid == null ? "" : msXuid);
        p.setProperty("msSkin", msSkin == null ? "" : msSkin);
        p.setProperty("msExpiresAt", String.valueOf(msExpiresAt));
        p.setProperty("curseForgeKey", curseForgeKey == null ? "" : curseForgeKey);
        p.setProperty("currentInstanceId", currentInstanceId == null ? "" : currentInstanceId);
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null)
                Files.createDirectories(parent);
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                p.store(w, "SFish Launcher configuration");
            }
        } catch (IOException ignored) {
        }
    }

    public Config copy() {
        Config c = new Config();
        c.username = username;
        c.memoryMb = memoryMb;
        c.gameDir = gameDir;
        c.javaPath = javaPath;
        c.width = width;
        c.height = height;
        c.fullscreen = fullscreen;
        c.source = source;
        c.lastVersion = lastVersion;
        c.jvmArgs = jvmArgs;
        c.accentColor = accentColor;
        c.backgroundColor = backgroundColor;
        c.backgroundImage = backgroundImage;
        c.themeMode = themeMode;
        c.backgroundOpacity = backgroundOpacity;
        c.accountType = accountType;
        c.msRefreshToken = msRefreshToken;
        c.msAccessToken = msAccessToken;
        c.msName = msName;
        c.msUuid = msUuid;
        c.msXuid = msXuid;
        c.msSkin = msSkin;
        c.msExpiresAt = msExpiresAt;
        c.curseForgeKey = curseForgeKey;
        c.currentInstanceId = currentInstanceId;
        return c;
    }

    private static double parseDouble(String s, double def) {
        if (s == null || s.isBlank())
            return def;
        try {
            return Math.max(0.1, Math.min(1.0, Double.parseDouble(s.trim())));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long parseLong(String s, long def) {        if (s == null || s.isBlank())
            return def;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int parseInt(String s, int def) {
        if (s == null || s.isBlank())
            return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
