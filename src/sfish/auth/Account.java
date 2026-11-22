package sfish.auth;

/** 启动游戏时使用的账号快照（离线或微软正版）。 */
public record Account(String name, String uuid, String accessToken, String userType,
                      String xuid, String clientId, String userProperties, boolean microsoft) {

    public static Account offline(String username) {
        String name = OfflineAuth.sanitize(username);
        return new Account(name, OfflineAuth.offlineUuid(name), "0", "legacy", "", "", "{}", false);
    }

    public String session() {
        return accessToken;
    }

    public String roleLabel() {
        return microsoft ? "正版账号" : "离线账号";
    }
}
