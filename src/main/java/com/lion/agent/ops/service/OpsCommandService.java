package com.lion.agent.ops.service;

import com.lion.agent.ops.config.OpsProperties;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 跨平台只读运维命令执行服务(Windows + Linux/macOS)。
 * <p>
 * 安全设计(运维只读场景, 宁可保守):
 * 1. 主命令白名单: 按 OS 区分, 覆盖系统诊断 + Docker/K8s 运维常用命令;
 * 2. 子命令白名单: docker/kubectl 这类多子命令工具, 只放行只读子命令
 *    (如 docker ps/logs/inspect, 拒绝 exec/rm/stop/run 等写操作);
 * 3. 危险拦截: 拒绝 shell 元字符(& | ; ` $ > < 等)与危险动词, 防注入与破坏;
 * 4. 超时强制终止 / 输出限长 / 中文编码适配(Windows GBK, Linux UTF-8)。
 */
@Service
public class OpsCommandService {

    private final OpsProperties.CommandConfig config;

    /** Windows 只读运维命令白名单 */
    private static final Set<String> WIN_ALLOWED = Set.of(
            "ipconfig", "ping", "tracert", "pathping", "netstat", "tasklist", "systeminfo",
            "hostname", "whoami", "ver", "date", "time", "echo", "where",
            "find", "findstr", "dir", "type", "chkdsk", "driverquery", "query",
            "quser", "qwinsta", "wmic",
            "docker", "kubectl", "docker-compose", "helm"
    );

    /** Linux/macOS 只读运维命令白名单 */
    private static final Set<String> UNIX_ALLOWED = Set.of(
            "uname", "hostname", "whoami", "id", "uptime", "date", "echo",
            "df", "du", "free", "top", "ps", "netstat", "ss", "ip", "ifconfig",
            "ping", "traceroute", "lsof", "vmstat", "iostat", "mpstat", "sar",
            "ls", "cat", "head", "tail", "grep", "wc", "which", "whereis",
            "systemctl", "service", "journalctl", "dmesg", "getent", "nproc",
            "docker", "kubectl", "docker-compose", "helm", "crictl", "ctr"
    );

    /**
     * 多子命令工具的只读子命令白名单。
     * 主命令在白名单还不够 —— 必须校验子命令, 否则 docker exec/rm/stop 会被误放行。
     */
    private static final Map<String, Set<String>> SUBCOMMAND_ALLOWED = Map.of(
            "docker", Set.of("ps", "images", "inspect", "logs", "stats", "top", "port", "info",
                    "version", "network", "volume", "system", "image", "container", "events",
                    "search", "context", "node", "plugin", "trust", "compose"),
            "kubectl", Set.of("get", "describe", "logs", "top", "explain", "api-resources",
                    "api-versions", "cluster-info", "config", "version", "auth", "diff", "wait"),
            "docker-compose", Set.of("ps", "logs", "top", "images", "config", "version"),
            "helm", Set.of("list", "status", "history", "show", "version", "env"),
            "crictl", Set.of("ps", "images", "inspect", "logs", "info", "version", "stats", "pods", "containers"),
            "ctr", Set.of("containers", "images", "tasks", "namespaces", "version", "info")
    );

    /** 这些子命令是"命名空间", 需要再校验下一级动词(如 docker container ls / rm) */
    private static final Set<String> NAMESPACE_SUBS = Set.of(
            "image", "container", "network", "volume", "system", "node", "plugin", "context", "config", "auth"
    );

    /** 命名空间下允许的只读二级动词 */
    private static final Set<String> NAMESPACE_READONLY = Set.of(
            "ls", "list", "inspect", "df", "show", "ps", "top", "port", "logs", "history",
            "format", "status", "view", "get-contexts", "current-context", "get-clusters", "get-users", "info"
    );

    /** 危险 shell 元字符(命令链接/重定向/替换/后台), 一律拒绝 */
    private static final String DANGEROUS_META = "[&|;`$<>\\n\\r]";

    /** 危险动词(破坏性/提权/进程终止/容器写操作), 出现在命令任意位置都拒绝 */
    private static final Set<String> DANGEROUS_WORDS = Set.of(
            "rm", "rmdir", "del", "erase", "format", "mkfs", "dd", "shutdown",
            "reboot", "halt", "poweroff", "kill", "killall", "taskkill", "pkill",
            "chmod", "chown", "chgrp", "passwd", "su", "sudo", "reg", "sc",
            "net", "move", "copy", "xcopy", "robocopy", "ren", "rename", "attrib",
            "diskpart", "bcdedit", "icacls", "takeown", "curl", "wget", "ssh", "ftp",
            "start", "stop", "restart", "enable", "disable", "mask", "unmask", "reset",
            "run", "exec", "build", "pull", "push", "commit", "attach", "prune",
            "apply", "delete", "create", "patch", "cp", "down", "up", "scale",
            "pause", "unpause", "export", "import", "save", "load", "login", "logout", "tag"
    );

    public OpsCommandService(OpsProperties properties) {
        this.config = properties.getCommand();
    }

    /** 执行只读运维命令, 返回格式化结果(含错误信息, 不抛异常给模型) */
    public String execute(String rawCommand) {
        String command = rawCommand == null ? "" : rawCommand.trim();
        if (command.isEmpty()) {
            return "命令为空, 未提供要执行的命令。";
        }

        // 1) 危险元字符检查
        if (command.matches("(?s).*" + DANGEROUS_META + ".*")) {
            return "出于安全考虑, 命令包含不允许的字符(& | ; ` $ > < 换行等), 已拒绝执行。\n"
                    + "本工具仅支持单条只读命令, 不支持管道、重定向或命令链接。";
        }

        // 2) 解析主命令名与参数
        String[] parts = command.split("\\s+");
        String main = mainCommand(parts[0]).toLowerCase(Locale.ROOT);
        if (main.isEmpty()) {
            return "无法解析命令名。";
        }
        if (DANGEROUS_WORDS.contains(main)) {
            return "命令 '" + main + "' 属于危险/写操作, 已拒绝。本工具仅允许只读诊断命令。";
        }

        // 3) 白名单检查
        boolean windows = isWindows();
        Set<String> allowed = new HashSet<>(windows ? WIN_ALLOWED : UNIX_ALLOWED);
        allowed.addAll(config.getExtraAllowedCommands().stream()
                .map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet()));
        if (!allowed.contains(main)) {
            return "命令 '" + main + "' 不在只读白名单中, 已拒绝。\n"
                    + "允许的命令示例: " + sampleAllowed(windows)
                    + "。如需新增, 请在 application.yml 的 ops.command.extra-allowed-commands 配置。";
        }

        // 4) 子命令校验(多子命令工具必须校验, 否则 docker exec/rm 会被放行)
        Set<String> subAllowed = SUBCOMMAND_ALLOWED.get(main);
        if (subAllowed != null) {
            if (parts.length < 2) {
                return "命令 '" + main + "' 需要指定子命令, 例如: " + subExample(main);
            }
            String sub = parts[1].toLowerCase(Locale.ROOT);
            if (!subAllowed.contains(sub)) {
                return "子命令 '" + main + " " + sub + "' 不属于只读操作, 已拒绝。\n"
                        + "允许的子命令: " + String.join(", ", subAllowed);
            }
            // 命名空间二级动词校验(如 docker container ls 允许, docker container rm 拒绝)
            if (NAMESPACE_SUBS.contains(sub)) {
                if (parts.length < 3) {
                    return "命令 '" + main + " " + sub + "' 需要指定操作, 例如: " + main + " " + sub + " ls";
                }
                String verb = parts[2].toLowerCase(Locale.ROOT);
                if (!NAMESPACE_READONLY.contains(verb)) {
                    return "操作 '" + main + " " + sub + " " + verb + "' 不属于只读操作, 已拒绝。";
                }
            }
        } else {
            // 普通命令: 全文危险动词兜底检查
            if (containsDangerousWord(command)) {
                return "命令中包含危险动词(删除/终止/提权/容器写操作等), 已拒绝执行。";
            }
        }

        // 5) 执行
        try {
            ProcessBuilder pb = windows
                    ? new ProcessBuilder("cmd.exe", "/c", command)
                    : new ProcessBuilder("sh", "-c", command);
            pb.redirectErrorStream(true);
            Process process = pb.start();

            Charset charset = windows ? Charset.forName("GBK") : StandardCharsets.UTF_8;
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), charset))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (out.length() < config.getMaxOutputChars()) {
                        out.append(line).append('\n');
                    } else {
                        out.append("\n...输出已截断(超过 ").append(config.getMaxOutputChars()).append(" 字符限制)");
                        break;
                    }
                }
            }

            boolean finished = process.waitFor(config.getTimeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "命令执行超时(超过 " + config.getTimeoutSeconds() + " 秒), 已强制终止。";
            }

            String result = out.toString().trim();
            int exit = process.exitValue();
            String header = "在 " + (windows ? "Windows" : "Linux/Unix") + " 执行命令: " + command + "\n"
                    + "退出码: " + exit + "\n---- 输出 ----\n";
            if (result.isEmpty()) {
                return header + "(无输出)";
            }
            return header + result;
        } catch (Exception e) {
            return "命令执行失败: " + e.getMessage();
        }
    }

    /** 提取主命令名(处理引号、路径前缀, 如 C:\Windows\System32\ping.exe -> ping) */
    private static String mainCommand(String token) {
        String s = token.trim();
        if (s.startsWith("\"") || s.startsWith("'")) {
            int q = s.charAt(0);
            int end = s.indexOf(q, 1);
            if (end > 0) s = s.substring(1, end);
        }
        s = s.replace('\\', '/');
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        int dot = s.lastIndexOf('.');
        if (dot > 0) s = s.substring(0, dot);
        return s.trim();
    }

    /** 按非字母数字切词, 检查是否含危险动词(精确匹配) */
    private static boolean containsDangerousWord(String command) {
        String[] tokens = command.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        return Arrays.stream(tokens).anyMatch(DANGEROUS_WORDS::contains);
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win");
    }

    private static String subExample(String main) {
        return switch (main) {
            case "docker" -> "docker ps -a, docker logs --tail 100 <容器>, docker inspect <容器>, docker stats --no-stream";
            case "kubectl" -> "kubectl get pods -A, kubectl describe pod <名称>, kubectl logs <pod>, kubectl top nodes";
            case "helm" -> "helm list -A, helm status <release>";
            default -> main + " <子命令>";
        };
    }

    private static String sampleAllowed(boolean windows) {
        String base = windows
                ? "ipconfig /all, netstat -ano, tasklist, systeminfo, wmic, findstr"
                : "uname -a, df -h, free -m, ps aux, ss -lntp, ip addr, journalctl -n 50";
        return base + " | docker ps/images/logs/inspect/stats, kubectl get/describe/logs/top";
    }
}
