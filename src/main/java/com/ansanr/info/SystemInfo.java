package com.ansanr.info;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 收集 JVM / 系统信息。
 *
 * 在单机 / 开局域网时，客户端与集成服务端是同一个 JVM，
 * 这里读到的就是服务端实际运行时参数。
 */
public final class SystemInfo {

    private SystemInfo() {
    }

    /** 返回全部行，供命令逐行输出。 */
    public static List<String> collect() {
        List<String> lines = new ArrayList<>();

        Runtime runtime = Runtime.getRuntime();
        RuntimeMXBean bean = ManagementFactory.getRuntimeMXBean();

        // ---- Java / JVM ----
        lines.add("§6===== Java / JVM =====");
        lines.add("Java 版本: " + System.getProperty("java.version", "?"));
        lines.add("JVM: " + System.getProperty("java.vm.name", "?")
                + " " + System.getProperty("java.vm.version", "?"));
        lines.add("供应商: " + System.getProperty("java.vm.vendor", "?"));
        lines.add("进程: " + bean.getName());

        // ---- 内存 ----
        lines.add("");
        lines.add("§6===== 内存 =====");
        long max = runtime.maxMemory();
        long total = runtime.totalMemory();
        long free = runtime.freeMemory();
        lines.add("Xmx (上限): " + mib(max) + " MiB");
        lines.add("当前堆: " + mib(total) + " MiB / 已用 " + mib(total - free) + " MiB");
        lines.add("可用堆: " + mib(free) + " MiB");

        // ---- GC ----
        lines.add("");
        lines.add("§6===== GC =====");
        List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
        if (gcBeans.isEmpty()) {
            lines.add("(无)");
        } else {
            for (GarbageCollectorMXBean gc : gcBeans) {
                lines.add("  " + gc.getName() + "  收集 " + gc.getCollectionCount()
                        + " 次 / " + (gc.getCollectionTime() / 1000.0) + " 秒");
            }
        }

        // ---- CPU ----
        lines.add("");
        lines.add("§6===== CPU =====");
        lines.add("逻辑核心: " + runtime.availableProcessors());
        lines.add("型号: " + detectCpu());
        lines.add("系统: " + System.getProperty("os.name", "?")
                + " " + System.getProperty("os.version", "?")
                + " (" + System.getProperty("os.arch", "?") + ")");

        // ---- JVM 启动参数 ----
        lines.add("");
        lines.add("§6===== JVM 启动参数 =====");
        List<String> args = bean.getInputArguments();
        if (args.isEmpty()) {
            lines.add("(无显式参数)");
        } else {
            for (String arg : args) {
                lines.add("  " + arg);
            }
        }

        // ---- 显卡 ----
        lines.add("");
        lines.add("§6===== 显卡 =====");
        for (String gpu : detectGpus()) {
            lines.add("  " + gpu);
        }

        // ---- 关键系统属性 ----
        lines.add("");
        lines.add("§6===== 关键属性 =====");
        addProp(lines, "user.dir");
        addProp(lines, "java.io.tmpdir");
        addProp(lines, "file.encoding");
        addProp(lines, "sun.jnu.encoding");
        addProp(lines, "jdk.internal.vm.ci.enabled");

        return lines;
    }

    /** Linux: 读 /proc/cpuinfo 的 model name；Windows: 读 PROCESSOR_IDENTIFIER。 */
    private static String detectCpu() {
        String cpu = System.getenv("PROCESSOR_IDENTIFIER");
        if (cpu != null && !cpu.isEmpty()) {
            return cpu;
        }

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) {
            String info = readFile("/proc/cpuinfo");
            if (info != null) {
                for (String line : info.split("\\R")) {
                    if (line.toLowerCase(Locale.ROOT).startsWith("model name")) {
                        int colon = line.indexOf(':');
                        if (colon >= 0) {
                            String name = line.substring(colon + 1).trim();
                            if (!name.isEmpty()) {
                                return name;
                            }
                        }
                    }
                }
            }
        }

        return System.getProperty("os.arch", "?") + " (未读到型号)";
    }

    /**
     * 探测显卡型号。
     *
     * 专用服务端没有 OpenGL 上下文，不能用 GL_RENDERER，走操作系统接口：
     * - Windows: PowerShell CIM 的 Win32_VideoController.Name
     * - Linux: 先试 lspci -nn；不可用则读 /sys/class/drm/cardN/device/uevent 的驱动名
     */
    private static List<String> detectGpus() {
        List<String> result = new ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

        if (os.contains("win")) {
            String[] command = {
                    "powershell", "-NoProfile", "-NonInteractive",
                    "-Command",
                    "(Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name }) -join '\\n'"
            };
            addCommandLines(result, command);
        } else if (os.contains("linux")) {
            // 优先用 lspci，能给出型号名（如 NVIDIA GA104 / AMD Navi 31）
            addCommandLines(result, new String[]{"lspci", "-nn"});

            // lspci 不可用时退回 sysfs 的驱动名
            if (result.isEmpty()) {
                java.io.File drm = new java.io.File("/sys/class/drm");
                java.io.File[] entries = drm.listFiles();
                if (entries != null) {
                    java.util.Set<String> seen = new java.util.LinkedHashSet<>();
                    for (java.io.File entry : entries) {
                        String name = entry.getName();
                        if (!name.startsWith("card") || name.length() > 5) {
                            continue;
                        }
                        String uevent = readFile(new java.io.File(entry, "device/uevent").getPath());
                        if (uevent == null) {
                            continue;
                        }
                        for (String line : uevent.split("\\R")) {
                            if (line.startsWith("DRIVER=")) {
                                String driver = line.substring(7).trim();
                                if (!driver.isEmpty() && seen.add(driver)) {
                                    result.add("驱动: " + driver + " (" + name + ")");
                                }
                                break;
                            }
                        }
                    }
                }
            }
        }

        if (result.isEmpty()) {
            result.add("(专用服务器通常无显卡)");
        }
        return result;
    }

    /** 取 lspci / CIM 输出里带 VGA / 3D / Display 的行，避免把一堆无关 PCI 设备刷屏。 */
    private static void addCommandLines(List<String> result, String[] command) {
        String out = runCommand(command, 5);
        if (out == null || out.isBlank()) {
            return;
        }
        for (String line : out.split("\\R")) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("vga") || lower.contains("3d controller")
                    || lower.contains("display controller")) {
                String name = line.trim();
                if (!name.isEmpty()) {
                    result.add(name);
                }
            }
        }
    }

    private static String readFile(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** 执行外部命令并返回 stdout；失败或超时返回 null。 */
    private static String runCommand(String[] command, int timeoutSeconds) {
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (!process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            return process.exitValue() == 0 ? output : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void addProp(List<String> lines, String key) {
        lines.add("  " + key + " = " + System.getProperty(key, "(未设置)"));
    }

    private static String mib(long bytes) {
        return String.format(Locale.ROOT, "%.0f", bytes / 1048576.0);
    }
}
