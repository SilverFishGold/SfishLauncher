package sfish.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Mojang 启动参数解析：rules 评估（OS / features）+ ${占位符} 替换。
 * 对应 HMCL 的 CompatibilityRule + Arguments.parseArguments。
 */
public final class Args {

    private Args() {
    }

    public static String currentOsName() {
        String n = System.getProperty("os.name", "").toLowerCase();
        if (n.contains("win"))
            return "windows";
        if (n.contains("mac") || n.contains("darwin"))
            return "osx";
        return "linux";
    }

    /** 展开一条 argument（字符串或 {rules,value}），做占位符替换。 */
    public static List<String> expand(Object arg, Map<String, String> config,
                                      Map<String, Boolean> features) {
        List<String> out = new ArrayList<>();
        if (arg instanceof String s) {
            out.add(replace(s, config));
        } else if (arg instanceof Map<?, ?> m) {
            @SuppressWarnings("unchecked")
            List<Object> rules = (List<Object>) m.get("rules");
            if (enabled(rules, features, currentOsName())) {
                Object value = m.get("value");
                if (value instanceof String s) {
                    out.add(replace(s, config));
                } else if (value instanceof List<?> list) {
                    for (Object v : list)
                        if (v != null)
                            out.add(replace(v.toString(), config));
                }
            }
        }
        return out;
    }

    /**
     * rules 评估：初始 DISALLOW，最后一条匹配当前环境的规则决定结果；无 rules 时允许。
     */
    public static boolean enabled(List<Object> rules, Map<String, Boolean> features, String currentOs) {
        if (rules == null || rules.isEmpty())
            return true;
        boolean allow = false;
        for (Object ro : rules) {
            if (!(ro instanceof Map<?, ?>))
                continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> rule = (Map<String, Object>) ro;
            String action = MiniJson.str(rule, "action");
            boolean ruleAllows = "allow".equalsIgnoreCase(action);

            Map<String, Object> os = MiniJson.map(rule, "os");
            String ruleOs = MiniJson.str(os, "name");
            boolean osOk = ruleOs == null || ruleOs.equals(currentOs);

            String ruleArch = MiniJson.str(os, "arch");
            boolean archOk = ruleArch == null || archMatches(ruleArch);

            Map<String, Object> feat = MiniJson.map(rule, "features");
            boolean featOk = true;
            for (Map.Entry<String, Object> e : feat.entrySet()) {
                if (!Objects.equals(features.get(e.getKey()), e.getValue())) {
                    featOk = false;
                    break;
                }
            }
            if (osOk && archOk && featOk)
                allow = ruleAllows;
        }
        return allow;
    }

    private static boolean archMatches(String ruleArch) {
        String a = System.getProperty("os.arch", "").toLowerCase();
        boolean arm64 = a.contains("aarch64") || a.contains("arm64");
        boolean is64 = arm64 || a.contains("64");
        return switch (ruleArch) {
            case "arm64" -> arm64;
            case "x86" -> !is64;
            case "x86_64", "amd64" -> is64 && !arm64;
            default -> true;
        };
    }

    /** 把 ${xxx} 用 config 替换；未知占位符保留原样。 */
    public static String replace(String s, Map<String, String> config) {
        if (s == null || s.indexOf("${") < 0)
            return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            int start = s.indexOf("${", i);
            if (start < 0) {
                sb.append(s, i, s.length());
                break;
            }
            int end = s.indexOf('}', start);
            if (end < 0) {
                sb.append(s, i, s.length());
                break;
            }
            sb.append(s, i, start);
            String key = s.substring(start, end + 1);
            String val = config.get(key);
            sb.append(val != null ? val : key);
            i = end + 1;
        }
        return sb.toString();
    }
}
