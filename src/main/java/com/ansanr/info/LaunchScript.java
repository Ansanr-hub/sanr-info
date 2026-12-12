package com.ansanr.info;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 把当前进程的真实启动命令导出成可编辑脚本。
 *
 * 可靠性优先级：
 *   1) Linux:  读 /proc/self/cmdline（内核记录，NUL 分隔，绝对准确）
 *   2) Windows: 查 WMI Win32_Process.CommandLine（按自身 PID）
 *   3) 兜底:    getInputArguments + java.class.path + sun.java.command 重建
 *
 * 这样导出的命令包含完整的 -jar / -cp、主类与全部参数，
 * 用户改掉 -Xmx 等参数后填到面板启动命令即可，重启生效。
 */
public final class LaunchScript {

    private LaunchScript() {
    }

    public static List<String> generate() {
        List<String> out = new ArrayList<>();
        String cmdline = readRealCommandLine();
        String source;
        if (cmdline == null || cmdline.isBlank()) {
            cmdline = reconstruct();
            source = "兜底重建（未能读取系统命令行）";
        } else {
            source = isWindows() ? "WMI 系统命令行" : "/proc/self/cmdline 系统命令行";
        }

        try {
            String cwd = System.getProperty("user.dir", ".");
            String shPathStr = Paths.get(cwd, "sanr-start.sh").toAbsolutePath().toString();
            String batPathStr = Paths.get(cwd, "sanr-start.bat").toAbsolutePath().toString();

            Files.write(Paths.get(shPathStr),
                    (buildHeader(source) + cmdline + "\n").getBytes(StandardCharsets.UTF_8));
            Files.write(Paths.get(batPathStr),
                    (headerBat() + cmdline.replace("\n", " ") + "\r\n").getBytes(StandardCharsets.UTF_8));

            out.add("§6===== 启动命令已导出 =====");
            out.add("§7来源: " + source);
            out.add("§aLinux : §f" + shPathStr);
            out.add("§aWindows: §f" + batPathStr);
            out.add("");
            out.add("§e改脚本里的 -Xmx / -XX 参数，再把整行填到面板启动命令，");
            out.add("§e重启服务端生效。注意核对路径是服务器上的路径。");
            out.add("");
            out.addAll(keyArgs(cmdline));
        } catch (Exception e) {
            out.add("§c导出失败: " + e.getMessage());
        }
        return out;
    }

    /** Linux: /proc/self/cmdline，各参数以 NUL 分隔。 */
    private static String readRealCommandLine() {
        if (isWindows()) {
            return readWindowsCommandLine();
        }
        try {
            byte[] data = Files.readAllBytes(Paths.get("/proc/self/cmdline"));
            String raw = new String(data, StandardCharsets.UTF_8);
            String[] parts = raw.split("\0", -1);
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(shellQuote(p));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Windows: 通过 WMI 按自身 PID 取 CommandLine。 */
    private static String readWindowsCommandLine() {
        try {
            long pid = ProcessHandle.current().pid();
            String ps = "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; "
                    + "(Get-CimInstance Win32_Process -Filter 'ProcessId = " + pid + "').CommandLine";
            String[] cmd = {"powershell", "-NoProfile", "-NonInteractive", "-Command", ps};
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            return p.exitValue() == 0 && !output.isEmpty() ? output : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 兜底：用已知信息重建，正确补回 -jar 或 -cp，不再丢主类。 */
    private static String reconstruct() {
        RuntimeMXBean bean = ManagementFactory.getRuntimeMXBean();
        List<String> args = bean.getInputArguments();
        String main = System.getProperty("sun.java.command", "");
        String cp = System.getProperty("java.class.path", "");
        String javaExe = Paths.get(System.getProperty("java.home", ""), "bin",
                isWindows() ? "java.exe" : "java").toString();

        StringBuilder sb = new StringBuilder(shellQuote(javaExe));
        for (String a : args) {
            sb.append(' ').append(shellQuote(a));
        }
        String first = main.isEmpty() ? "" : main.split("\\s+")[0];
        if (first.endsWith(".jar")) {
            sb.append(" -jar ").append(main);
        } else if (!first.isEmpty()) {
            sb.append(" -cp ").append(shellQuote(cp)).append(' ').append(main);
        }
        return sb.toString();
    }

    /** 列出命令里关键的堆内存 / GC 参数，方便用户定位要改的位置。 */
    private static List<String> keyArgs(String cmdline) {
        List<String> lines = new ArrayList<>();
        lines.add("§6当前关键参数:");
        boolean any = false;
        for (String token : cmdline.split("\\s+")) {
            String t = token.replace("\"", "").replace("'", "");
            if (t.startsWith("-Xmx") || t.startsWith("-Xms") || t.startsWith("-XX:")
                    || t.startsWith("-Xss") || t.startsWith("-javaagent")) {
                lines.add("  §f" + t);
                any = true;
            }
        }
        if (!any) {
            lines.add("  §7(未发现 -Xmx/-XX 参数，命令可能不含 JVM 调优选项)");
        }
        return lines;
    }

    private static String buildHeader(String source) {
        return "#!/bin/bash\n"
                + "# ===== sanr-info 导出的启动命令 =====\n"
                + "# 来源: " + source + "\n"
                + "# 用法: 改下面的 -Xmx / -XX 参数，把整行填到面板启动命令，重启生效\n"
                + "# 提醒: 若命令中含 accessToken 等敏感信息，请勿外传\n"
                + "# ------ 下面的命令就是当前正在运行的完整启动命令 ------\n";
    }

    private static String headerBat() {
        return "@echo off\r\n"
                + "REM ===== sanr-info 导出的启动命令 =====\r\n"
                + "REM 改下面的 -Xmx / -XX 参数，把整行填到面板启动命令，重启生效\r\n"
                + "REM 提醒: 若命令中含 accessToken 等敏感信息，请勿外传\r\n";
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /** 给含空格或特殊字符的参数加引号（Linux 风格）。 */
    private static String shellQuote(String s) {
        if (s.matches("[A-Za-z0-9_=+:/.,@-]+")) {
            return s;
        }
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
