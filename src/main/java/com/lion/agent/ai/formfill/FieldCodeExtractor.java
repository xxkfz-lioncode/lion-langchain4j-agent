package com.lion.agent.ai.formfill;

import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 代码预提取器: 在调用模型之前, 用「标签定位 + 格式正则」从素材里直接取固定格式字段。
 * <p>
 * 目的不是取代模型, 而是把模型不擅长的机械活拿掉:
 * <ul>
 *   <li>手机号/邮箱/网址/身份证/信用代码: 格式唯一, 正则比模型准且零 token;</li>
 *   <li>日期/数值: 类型明确, 锚点(字段 label)定位后按正则取值;</li>
 *   <li>枚举/真假: 取值就在 options 或固定词表里, 不需要语义推理;</li>
 *   <li>带 pattern 规则的字段: 规则本身就是正则, 直接用它扫描素材。</li>
 * </ul>
 * 剩下的语义字段(如「乙方全称」「合同类型」)才交给模型, 输出量大幅下降。
 *
 * <p><b>安全约束</b>: 提取到的值统一经 {@link FieldNormalizer#normalize} 校验, 不通过就不用;
 * 每行只被一个字段占用(长 label 优先), 避免「联系人」抢走「联系人手机」的行。
 */
public final class FieldCodeExtractor {

    private FieldCodeExtractor() {
    }

    /** 命中结果: 已标准化的值 + 原文片段(作为依据回查用) + 提取方式(诊断用) */
    public record Hit(String value, String source, String method) {
    }

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d[\\s-]?\\d{4}[\\s-]?\\d{4}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern URL = Pattern.compile("https?://[^\\s，。；、）)】]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ID_CARD = Pattern.compile("\\d{17}[\\dXx]");
    private static final Pattern CREDIT_CODE = Pattern.compile("[0-9A-HJ-NPQRTUWXY]{18}");
    private static final Pattern DATE = Pattern.compile("\\d{4}\\s*[-/.年]\\s*\\d{1,2}\\s*[-/.月]\\s*\\d{1,2}\\s*日?");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");

    /**
     * 从素材中提取能用代码拿到的字段。
     *
     * @return key -> 命中结果; 未命中的字段不出现在 map 里, 调用方据此决定是否交给模型
     */
    public static Map<String, Hit> extract(List<FormFieldDef> fields, String text) {
        if (fields == null || fields.isEmpty() || text == null || text.isBlank()) {
            return Map.of();
        }
        String[] lines = text.split("\\r?\\n");
        Map<String, Hit> hits = new LinkedHashMap<>();
        Set<Integer> usedLines = new HashSet<>();

        // 第一轮: 按 label 锚点逐行定位。长 label 优先, 防止「联系人」吃掉「联系人手机」的行
        List<FormFieldDef> sorted = new ArrayList<>(fields);
        sorted.sort(Comparator.comparingInt((FormFieldDef f) -> anchor(f).length()).reversed());
        for (FormFieldDef f : sorted) {
            String a = anchor(f);
            if (a.isEmpty()) {
                continue;
            }
            for (int i = 0; i < lines.length; i++) {
                if (usedLines.contains(i) || !lines[i].contains(a)) {
                    continue;
                }
                String value = extractValue(f, lines[i], a);
                if (value == null) {
                    continue;
                }
                FieldNormalizer.Normalized normalized = FieldNormalizer.normalize(f, value);
                if (!normalized.ok()) {
                    continue;
                }
                hits.put(f.getKey(), new Hit(normalized.value(), lines[i].trim(), "label:" + a));
                usedLines.add(i);
                break;
            }
        }

        // 第二轮: 带 pattern 规则的字段, 用规则正则全局扫描(去掉 ^$ 以支持在素材中子串匹配)
        for (FormFieldDef f : fields) {
            if (hits.containsKey(f.getKey())) {
                continue;
            }
            String pattern = patternOf(f);
            if (pattern == null) {
                continue;
            }
            Pattern p;
            try {
                p = Pattern.compile(pattern.replaceAll("^\\^|\\$$", ""));
            } catch (Exception e) {
                continue;
            }
            Matcher m = p.matcher(text);
            if (!m.find()) {
                continue;
            }
            FieldNormalizer.Normalized normalized = FieldNormalizer.normalize(f, m.group());
            if (normalized.ok()) {
                hits.put(f.getKey(), new Hit(normalized.value(), m.group(), "pattern"));
            }
        }
        return hits;
    }

    /** 字段 label 作为锚点: 去掉括号说明与空白, 如「合同金额(元)」→「合同金额」 */
    private static String anchor(FormFieldDef f) {
        String label = f.getLabel();
        if (label == null) {
            return "";
        }
        return label.replaceAll("[（(][^）)]*[）)]", "").replaceAll("\\s+", "").trim();
    }

    /**
     * 取锚点后面紧跟的值部分。
     * <p>
     * 不依赖冒号: 素材里「(订单号 20261208001)」「合同编号：HT-...」两种写法都支持 ——
     * 先定位锚点, 跳过锚点后的冒号/空格/左括号, 再取紧邻的一段作为候选值。
     * 没有锚点(理论上调用方已校验)时退回整行。
     */
    private static String afterAnchor(String line, String anchor) {
        int pos = line.indexOf(anchor);
        if (pos < 0) {
            return line.trim();
        }
        String tail = line.substring(pos + anchor.length());
        // 跳过锚点与值之间的冒号、空格、左括号、破折号等分隔
        return tail.replaceFirst("^\\s*[:： \\-—（(\\[【]*", "").trim();
    }

    /** 按字段的 format / type 从值部分取出候选值 */
    private static String extractValue(FormFieldDef f, String line, String anchor) {
        String v = afterAnchor(line, anchor);
        String format = f.formatOf();
        if (format != null) {
            return switch (format) {
                case "phone" -> find(PHONE, v);
                case "email" -> find(EMAIL, v);
                case "url" -> find(URL, v);
                case "idcard" -> find(ID_CARD, v);
                case "creditcode" -> find(CREDIT_CODE, v);
                default -> null;
            };
        }
        return switch (f.typeOf()) {
            case "date" -> find(DATE, v);
            case "number", "decimal" -> find(NUMBER, v);
            case "boolean" -> findWord(v, "true", "是", "有", "yes", "y", "1",
                    "false", "否", "无", "no", "n", "0");
            case "enum" -> pickOption(f.getOptions(), v);
            case "string" -> takeShortToken(v);
            case "text" -> cleanText(v);
            default -> null;
        };
    }

    /**
     * 短文本取值: 只取锚点后紧邻的一个「词」——到空格或常见标点为止。
     * <p>
     * 订单号、编号、姓名这类短值通常紧跟在标签后, 用空格/标点切分即可拿到,
     * 绝不把整句话都当成字段值。
     */
    private static String takeShortToken(String v) {
        if (v == null || v.isEmpty()) {
            return null;
        }
        Matcher m = Pattern.compile("^[^\\s，。；、）)】\\]，:：]+").matcher(v);
        if (!m.find()) {
            return null;
        }
        String token = m.group();
        return token.isEmpty() ? null : token;
    }

    private static String find(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** 返回文本中出现的第一个词表项(长的优先, 避免「否」抢在「是否」前面) */
    private static String findWord(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return w;
            }
        }
        return null;
    }

    private static String pickOption(List<String> options, String text) {
        if (options == null) {
            return null;
        }
        for (String o : options) {
            if (text.contains(o)) {
                return o;
            }
        }
        return null;
    }

    /** 普通文本: 去掉尾部标点, 限长, 避免把整行注释都塞进字段值 */
    private static String cleanText(String v) {
        String s = v.replaceAll("[\\s，。；;:：]+$", "").trim();
        if (s.isEmpty()) {
            return null;
        }
        return s.length() > 500 ? s.substring(0, 500) : s;
    }

    /** 取字段的 pattern 规则(兼容旧版单条 pattern 字段) */
    private static String patternOf(FormFieldDef f) {
        for (FieldRule r : f.rulesOf()) {
            if (FieldRule.K_PATTERN.equals(r.kindOf()) && r.getPattern() != null && !r.getPattern().isBlank()) {
                return r.getPattern().trim();
            }
        }
        return f.getPattern() == null || f.getPattern().isBlank() ? null : f.getPattern().trim();
    }
}
