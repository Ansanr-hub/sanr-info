package com.ansanr.info;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;

/**
 * 运行时动态修改 HotSpot 的 manageable -XX 参数。
 *
 * 注意：JVM 启动参数（-Xmx、GC 类型等）在启动后不可变，
 * 这里只能改 HotSpot 标记为 writeable 的诊断/调优选项，
 * 例如 MinHeapFreeRatio / MaxHeapFreeRatio / G1PeriodicGCInterval / SoftMaxHeapSize。
 */
public final class VmOptions {

    private static final HotSpotDiagnosticMXBean BEAN =
            ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);

    private VmOptions() {
    }

    public static boolean available() {
        return BEAN != null;
    }

    /** 列出所有运行时可改的选项。 */
    public static List<String> list() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (BEAN == null) {
            lines.add("§c当前 JVM 不支持 HotSpotDiagnosticMXBean");
            return lines;
        }
        List<VMOption> options = BEAN.getDiagnosticOptions();
        int writable = 0;
        for (VMOption option : options) {
            if (!option.isWriteable()) {
                continue;
            }
            writable++;
            lines.add("§e" + option.getName() + "§f = " + option.getValue());
        }
        lines.add("");
        lines.add("可修改 " + writable + " 项 / 共 " + options.size() + " 项");
        lines.add("修改命令: §b/sanrvm set <名称> <值>");
        return lines;
    }

    /** 修改一个选项，返回给玩家的提示。 */
    public static String set(String name, String value) {
        if (BEAN == null) {
            return "§c当前 JVM 不支持动态 VM 选项";
        }
        try {
            VMOption before = BEAN.getVMOption(name);
            if (before == null) {
                return "§c选项不存在: " + name + "（用 /sanrvm list 查看）";
            }
            if (!before.isWriteable()) {
                return "§c该选项不可在运行时修改: " + name;
            }
            BEAN.setVMOption(name, value);
            VMOption after = BEAN.getVMOption(name);
            return "§a已修改 " + name + " : " + before.getValue() + " → "
                    + (after == null ? value : after.getValue());
        } catch (Exception e) {
            return "§c修改失败: " + e.getMessage();
        }
    }

    /** 输出常用优化建议。 */
    public static List<String> advise() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("§6===== 可安全调整的参数 =====");
        lines.add("MinHeapFreeRatio / MaxHeapFreeRatio");
        lines.add("  GC 后堆空闲比例阈值。默认 40/70，可调 20/40 减少内存占用");
        lines.add("G1PeriodicGCInterval");
        lines.add("  G1 定期触发 GC 的间隔（毫秒）。默认 0（关闭），可设 60000");
        lines.add("G1UncommitDelayMillis");
        lines.add("  空闲堆归还 OS 的延迟。默认 300000，可调小加快释放");
        lines.add("SoftMaxHeapSize");
        lines.add("  软性内存上限（字节），可临时压低堆占用而不触碰 Xmx");
        lines.add("");
        lines.add("§7注意 -Xmx 与 GC 类型启动后不可改，需重启服务端");
        lines.add("§b/sanrvm set§f 的设置已自动保存，服务器重启/休眠唤醒后自动恢复");
        lines.add("§b/sanrvm saved§f 查看已保存项，§b/sanrvm unsave <名>§f 取消保存");
        return lines;
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
