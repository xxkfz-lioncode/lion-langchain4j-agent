package com.lion.agent.ops.service;

import com.lion.agent.ops.config.OpsProperties;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 读取本机真实日志文件。
 * <p>
 * 1. {@link #tail(int)}: 给运维助手工具(getServiceLogs)用的纯文本尾部;
 * 2. {@link #query(String, String, int)}: 给「日志查看」页面用的结构化查询,
 *    支持关键字 / 级别 / 行数过滤, 并返回总行数、匹配数等元信息。
 * <p>
 * 若未配置日志文件落地, 如实告知, 不编造日志内容。
 */
@Service
public class OpsLogService {

    /** 日志行首日期: 兼容 "2026-12-16 10:15:30" 与 "2026-12-16T10:15:30" 两种格式 */
    private static final Pattern LEADING_DATE = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})[T ]");

    private final OpsProperties properties;

    public OpsLogService(OpsProperties properties) {
        this.properties = properties;
    }

    /** 读取日志最后 N 行(供 @Tool 使用, 返回纯文本) */
    public String tail(int lines) {
        String logFile = properties.getLogFile();
        Path path = Path.of(logFile);
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            return "未找到日志文件: " + logFile
                    + "。当前应用日志可能仅输出到控制台, 未落地到文件。"
                    + "可在 application.yml 配置 logging.file.name 开启日志文件落地。";
        }
        try {
            List<String> all = Files.readAllLines(path, StandardCharsets.UTF_8);
            int from = Math.max(0, all.size() - lines);
            List<String> tail = all.subList(from, all.size());
            StringBuilder sb = new StringBuilder("日志文件 ").append(logFile)
                    .append(" 最后 ").append(tail.size()).append(" 行:\n");
            for (String line : tail) sb.append(line).append("\n");
            return sb.toString();
        } catch (IOException e) {
            return "读取日志文件失败: " + e.getMessage();
        }
    }

    /**
     * 结构化日志查询(供「日志查看」页面使用)。
     *
     * @param keyword  关键字(大小写不敏感, 空=不过滤)
     * @param level    日志级别 ERROR/WARN/INFO/DEBUG(空=不过滤)
     * @param lines    返回最近多少行匹配结果(1~5000)
     * @param startDate 起始日期 yyyy-MM-dd(含, 空=不限)
     * @param endDate   结束日期 yyyy-MM-dd(含, 空=不限)
     * @return 含 exists / file / totalLines / matchedCount / lines / truncated 的结构
     */
    public Map<String, Object> query(String keyword, String level, int lines,
                                     String startDate, String endDate) {
        Map<String, Object> result = new LinkedHashMap<>();
        String logFile = properties.getLogFile();
        Path path = Path.of(logFile);
        result.put("file", logFile);

        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            result.put("exists", false);
            result.put("totalLines", 0);
            result.put("matchedCount", 0);
            result.put("lines", List.of());
            result.put("truncated", false);
            result.put("message", "日志文件不存在: " + logFile
                    + "。请确认已配置 logging.file.name 并重启应用。");
            return result;
        }

        int limit = Math.max(1, Math.min(lines, 5000));
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String lv = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);
        String start = startDate == null ? "" : startDate.trim();
        String end = endDate == null ? "" : endDate.trim();
        boolean dateFilter = !start.isEmpty() || !end.isEmpty();

        Deque<String> buf = new ArrayDeque<>();
        int total = 0;
        int matched = 0;
        String currentDate = ""; // 当前日志条目的日期(堆栈续行沿用上一条的日期)
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                total++;
                // 行首带时间戳则更新当前日期; 否则(堆栈续行)沿用上一条
                Matcher dm = LEADING_DATE.matcher(line);
                if (dm.find()) {
                    currentDate = dm.group(1);
                }
                if (dateFilter && !inDateRange(currentDate, start, end)) continue;
                if (!lv.isEmpty() && !hasLevel(line, lv)) continue;
                if (!kw.isEmpty() && !line.toLowerCase(Locale.ROOT).contains(kw)) continue;
                matched++;
                buf.addLast(line);
                if (buf.size() > limit) buf.removeFirst(); // 只保留最近 N 条匹配, 避免大日志全量驻留
            }
        } catch (IOException e) {
            result.put("exists", false);
            result.put("totalLines", 0);
            result.put("matchedCount", 0);
            result.put("lines", List.of());
            result.put("truncated", false);
            result.put("message", "读取日志文件失败: " + e.getMessage());
            return result;
        }

        result.put("exists", true);
        result.put("totalLines", total);
        result.put("matchedCount", matched);
        result.put("lines", new ArrayList<>(buf));
        result.put("truncated", matched > limit);
        result.put("message", "");
        return result;
    }

    /** yyyy-MM-dd 字典序即时间序; 行无日期(文件开头续行)时不过滤掉, 避免误删上下文 */
    private static boolean inDateRange(String date, String start, String end) {
        if (date.isEmpty()) return true;
        if (!start.isEmpty() && date.compareTo(start) < 0) return false;
        if (!end.isEmpty() && date.compareTo(end) > 0) return false;
        return true;
    }

    /** Spring Boot 默认日志格式中级别是独立 token: " INFO  " / "[ERROR]" / "|WARN|" */
    private static boolean hasLevel(String line, String level) {
        return line.contains(" " + level + " ")
                || line.contains("[" + level + "]")
                || line.contains("|" + level + "|");
    }
}
