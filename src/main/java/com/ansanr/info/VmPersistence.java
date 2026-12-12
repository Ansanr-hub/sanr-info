package com.ansanr.info;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 /sanrvm set 改过的 manageable 参数持久化到磁盘，
 * 每次 mod 加载（服务端启动 / 休眠唤醒后重启）自动重新应用。
 *
 * 场景：外星仔一键开服是云服务器，24 小时无人会休眠重启，
 * 运行时设置会丢。持久化后即可跨重启保持。
 */
public final class VmPersistence {

    private static final Path FILE = Paths.get(System.getProperty("user.dir", "."),
            "config", "sanr-info", "vm-options.properties");

    private VmPersistence() {
    }

    /** mod 启动时调用：读取并重新应用已保存的参数。 */
    public static void applySaved() {
        Map<String, String> saved = read();
        if (saved.isEmpty()) {
            return;
        }
        int ok = 0;
        int fail = 0;
        for (Map.Entry<String, String> e : saved.entrySet()) {
            try {
                if (setQuiet(e.getKey(), e.getValue())) {
                    ok++;
                } else {
                    fail++;
                }
            } catch (Exception ex) {
                fail++;
            }
        }
        System.out.println("[sanr-info] 已恢复 " + ok + " 项 VM 参数"
                + (fail > 0 ? "，" + fail + " 项失效已跳过" : ""));
    }

    /** 设置并持久化。已存在的同名参数会被覆盖。 */
    public static String setAndSave(String name, String value) {
        String msg = VmOptions.set(name, value);
        if (msg.startsWith("§a")) {
            Map<String, String> saved = read();
            saved.put(name, value);
            if (write(saved)) {
                return msg + " §7(已保存，重启自动恢复)";
            }
            return msg + " §c(但保存失败，重启会丢)";
        }
        return msg;
    }

    /** 取消某参数的持久化（不影响当前运行值）。 */
    public static String unsave(String name) {
        Map<String, String> saved = read();
        if (saved.remove(name) == null) {
            return "§c未持久化该参数: " + name;
        }
        return write(saved) ? "§a已取消持久化: " + name : "§c写入失败";
    }

    /** 列出已持久化的参数。 */
    public static List<String> listSaved() {
        List<String> out = new ArrayList<>();
        Map<String, String> saved = read();
        if (saved.isEmpty()) {
            out.add("§7(未持久化任何参数)");
            return out;
        }
        out.add("§6已持久化(重启自动恢复):");
        for (Map.Entry<String, String> e : saved.entrySet()) {
            out.add("  §e" + e.getKey() + "§f = " + e.getValue());
        }
        return out;
    }

    /** 静默设置，供启动恢复调用。 */
    private static boolean setQuiet(String name, String value) {
        HotSpotDiagnosticMXBean bean =
                ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        if (bean == null) {
            return false;
        }
        VMOption opt = bean.getVMOption(name);
        if (opt == null || !opt.isWriteable()) {
            return false;
        }
        bean.setVMOption(name, value);
        return true;
    }

    private static Map<String, String> read() {
        Map<String, String> m = new LinkedHashMap<>();
        if (!Files.exists(FILE)) {
            return m;
        }
        try {
            for (String line : Files.readAllLines(FILE, StandardCharsets.UTF_8)) {
                String s = line.trim();
                if (s.isEmpty() || s.startsWith("#")) {
                    continue;
                }
                int eq = s.indexOf('=');
                if (eq > 0) {
                    m.put(s.substring(0, eq).trim(), s.substring(eq + 1).trim());
                }
            }
        } catch (Exception ignored) {
        }
        return m;
    }

    private static boolean write(Map<String, String> m) {
        try {
            Path parent = FILE.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            List<String> lines = new ArrayList<>();
            lines.add("# sanr-info 持久化的 VM 参数，重启自动应用");
            lines.add("# 用 /sanrvm saved 查看，/sanrvm unsave <名> 取消");
            for (Map.Entry<String, String> e : m.entrySet()) {
                lines.add(e.getKey() + "=" + e.getValue());
            }
            Files.write(FILE, lines, StandardCharsets.UTF_8);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
