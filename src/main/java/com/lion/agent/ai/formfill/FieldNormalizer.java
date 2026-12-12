package com.lion.agent.ai.formfill;

import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 字段值标准化与校验(纯代码, 不调用模型)。
 * <p>
 * 设计原则: <b>模型只负责「看懂语义」, 不负责「算准格式」</b>。
 * 模型可能输出 {@code 138-0013-8000}、{@code ¥1,280.00 元}、{@code 2026年10月25日}
 * 这类千奇百怪的形态, 全部在这里收敛成统一格式; 收敛不了就降级为「待确认」,
 * 而不是把一个看起来合法但实际错误的值直接写进业务表。
 * <p>
 * 处理顺序分三层: 先按 {@code type} 收敛值形态(数字/日期/真假/枚举), 再按 {@code format}
 * 校验格式(手机号/邮箱/网址等), 最后用 {@code pattern} 兜业务规则。
 */
public final class FieldNormalizer {

    private FieldNormalizer() {
    }

    /** 标准化结论: 值 + 是否通过 + 是否需要人工确认 + 说明 */
    public record Normalized(String value, boolean ok, boolean needConfirm, String message) {

        static Normalized of(String value) {
            return new Normalized(value, true, false, null);
        }

        static Normalized confirm(String value, String message) {
            return new Normalized(value, true, true, message);
        }

        static Normalized fail(String value, String message) {
            return new Normalized(value, false, true, message);
        }
    }

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Pattern DATE_CN = Pattern.compile("(\\d{4})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})");
    private static final Pattern DATE_COMPACT = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})$");
    private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$");
    private static final Pattern URL = Pattern.compile("^https?://[\\w.-]+(?::\\d+)?(?:/\\S*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ID_CARD = Pattern.compile("^\\d{17}[\\dXx]$");
    /** 统一社会信用代码: 18 位, 字符集排除 I/O/S/V/Z */
    private static final Pattern CREDIT_CODE = Pattern.compile("^[0-9A-HJ-NPQRTUWXY]{18}$");

    public static Normalized normalize(FormFieldDef def, String raw) {
        if (raw == null || raw.isBlank()) {
            return new Normalized("", false, false, null);
        }
        String v = raw.trim();
        String type = def.typeOf();
        // 第一步: 按基础类型收敛值形态(长度/数字/日期/真假/枚举)
        Normalized result = switch (type) {
            case "text" -> Normalized.of(v.length() > 2000 ? v.substring(0, 2000) : v);
            case "number", "decimal" -> normalizeNumber(v, "decimal".equals(type));
            case "date" -> normalizeDate(v);
            case "boolean" -> normalizeBoolean(v);
            case "enum" -> normalizeEnum(def.getOptions(), v);
            default -> Normalized.of(v.length() > 500 ? v.substring(0, 500) : v);
        };
        // 第二步: 按格式约束校验(手机号/邮箱/网址等, 与类型正交)
        if (result.ok() && !result.value().isEmpty()) {
            Normalized formatted = applyFormat(def.formatOf(), result.value());
            if (formatted != null) {
                result = formatted;
            }
        }
        // 第三步: 结构化规则(长度 / 区间 / 正则), 任一不通过即降级为待确认
        if (result.ok() && !result.value().isEmpty()) {
            String ruleError = checkRules(def, result.value());
            if (ruleError != null) {
                return Normalized.confirm(result.value(), ruleError);
            }
        }
        return result;
    }

    /** 逐条校验单字段规则: 返回首个不通过的说明, 全部通过返回 null */
    private static String checkRules(FormFieldDef def, String value) {
        for (FieldRule rule : def.rulesOf()) {
            String error = checkRule(rule, value);
            if (error != null) {
                return error;
            }
        }
        return null;
    }

    private static String checkRule(FieldRule rule, String value) {
        return switch (rule.kindOf()) {
            case FieldRule.K_LENGTH -> checkLength(rule, value);
            case FieldRule.K_RANGE -> checkRange(rule, value);
            case FieldRule.K_PATTERN -> checkPattern(rule, value);
            // 跨字段规则依赖其他字段, 由 FormRuleValidator 在全部字段判完后统一处理
            default -> null;
        };
    }

    private static String checkLength(FieldRule rule, String value) {
        int len = value.length();
        Integer min = rule.getMinLength();
        Integer max = rule.getMaxLength();
        if (min != null && len < min) {
            return "长度不足 " + min + " 字(当前 " + len + " 字)";
        }
        if (max != null && len > max) {
            return "长度超过 " + max + " 字(当前 " + len + " 字)";
        }
        return null;
    }

    /** 区间校验: 能解析成日期按日期比, 否则按数值比; 都解析不了就跳过(交由类型层处理) */
    private static String checkRange(FieldRule rule, String value) {
        LocalDate date = parseIsoDate(value);
        if (date != null) {
            LocalDate minDate = parseIsoDate(rule.getMin());
            LocalDate maxDate = parseIsoDate(rule.getMax());
            if (minDate != null && date.isBefore(minDate)) {
                return "日期不能早于 " + rule.getMin().trim();
            }
            if (maxDate != null && date.isAfter(maxDate)) {
                return "日期不能晚于 " + rule.getMax().trim();
            }
            return null;
        }
        BigDecimal number = parseDecimal(value);
        if (number == null) {
            return null;
        }
        BigDecimal minNumber = parseDecimal(rule.getMin());
        BigDecimal maxNumber = parseDecimal(rule.getMax());
        if (minNumber != null && number.compareTo(minNumber) < 0) {
            return "取值不能小于 " + rule.getMin().trim();
        }
        if (maxNumber != null && number.compareTo(maxNumber) > 0) {
            return "取值不能大于 " + rule.getMax().trim();
        }
        return null;
    }

    private static String checkPattern(FieldRule rule, String value) {
        String p = rule.getPattern() == null ? "" : rule.getPattern().trim();
        if (p.isEmpty()) {
            return null;
        }
        try {
            if (Pattern.compile(p).matcher(value).matches()) {
                return null;
            }
        } catch (Exception e) {
            // 非法正则不应阻塞抽取链路, 由保存阶段的校验负责拦截
            return null;
        }
        String custom = rule.getMessage();
        return custom != null && !custom.isBlank() ? custom.trim() : "不满足格式要求(正则 " + p + ")";
    }

    private static LocalDate parseIsoDate(String v) {
        if (v == null) {
            return null;
        }
        String s = v.trim();
        if (s.length() != 10) {
            return null;
        }
        try {
            return LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (Exception e) {
            return null;
        }
    }

    private static BigDecimal parseDecimal(String v) {
        if (v == null) {
            return null;
        }
        String s = v.trim().replace(",", "");
        if (s.isEmpty() || !s.matches("-?\\d+(?:\\.\\d+)?")) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 格式约束校验: 未配置返回 null(表示不改动原结果)。
     * <p>
     * 与 type 分开的好处是同一个 string 字段可以自由叠加格式, 不需要为「手机号」再造一个类型,
     * 也不会出现 {@code phone} 与 {@code string} 互斥、无法同时表达的情况。
     */
    private static Normalized applyFormat(String format, String value) {
        if (format == null) {
            return null;
        }
        return switch (format) {
            case "phone" -> normalizePhone(value);
            case "email" -> normalizeEmail(value);
            case "url" -> normalizeUrl(value);
            case "idcard" -> normalizeIdCard(value);
            case "creditcode" -> normalizeCreditCode(value);
            default -> null;
        };
    }

    private static Normalized normalizeNumber(String v, boolean decimal) {
        Matcher m = NUMBER.matcher(v.replace(",", "").replace("，", ""));
        if (!m.find()) {
            return Normalized.confirm(v, "未识别出数字");
        }
        String num = m.group();
        if (decimal && num.contains(".")) {
            return Normalized.of(String.format("%.2f", Double.parseDouble(num)));
        }
        return Normalized.of(num);
    }

    private static Normalized normalizeDate(String v) {
        Matcher m = DATE_CN.matcher(v);
        if (!m.find()) {
            Matcher c = DATE_COMPACT.matcher(v.replaceAll("\\s", ""));
            if (!c.matches()) {
                return Normalized.confirm(v, "日期格式无法识别");
            }
            m = c;
        }
        try {
            LocalDate d = LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)));
            return Normalized.of(d.format(DateTimeFormatter.ISO_LOCAL_DATE));
        } catch (Exception e) {
            return Normalized.confirm(v, "日期不合法");
        }
    }

    private static Normalized normalizePhone(String v) {
        String digits = v.replaceAll("[^0-9]", "");
        if (digits.startsWith("86") && digits.length() == 13) {
            digits = digits.substring(2);
        }
        if (PHONE.matcher(digits).matches()) {
            return Normalized.of(digits);
        }
        return Normalized.confirm(digits.isBlank() ? v : digits, "手机号格式不合法");
    }

    private static Normalized normalizeEmail(String v) {
        String email = v.replaceAll("[\\s,，;；]+$", "");
        return EMAIL.matcher(email).matches()
                ? Normalized.of(email)
                : Normalized.confirm(email, "邮箱格式不合法");
    }

    private static Normalized normalizeUrl(String v) {
        String url = v.replaceAll("[\\s,，。;；)）】]+$", "");
        return URL.matcher(url).matches()
                ? Normalized.of(url)
                : Normalized.confirm(url, "网址格式不合法");
    }

    private static Normalized normalizeIdCard(String v) {
        String id = v.replaceAll("\\s", "").toUpperCase();
        return ID_CARD.matcher(id).matches()
                ? Normalized.of(id)
                : Normalized.confirm(id.isBlank() ? v : id, "身份证号格式不合法");
    }

    private static Normalized normalizeCreditCode(String v) {
        String code = v.replaceAll("[\\s-]", "").toUpperCase();
        return CREDIT_CODE.matcher(code).matches()
                ? Normalized.of(code)
                : Normalized.confirm(code.isBlank() ? v : code, "统一社会信用代码格式不合法");
    }

    private static Normalized normalizeBoolean(String v) {
        String s = v.toLowerCase();
        if (List.of("true", "是", "有", "yes", "y", "1", "已").contains(s)) {
            return Normalized.of("true");
        }
        if (List.of("false", "否", "无", "no", "n", "0", "未").contains(s)) {
            return Normalized.of("false");
        }
        return Normalized.confirm(v, "无法判定真假");
    }

    /** 枚举: 精确命中 → 通过; 双向包含 → 通过但需确认; 都不中 → 保留原值待确认 */
    private static Normalized normalizeEnum(List<String> options, String v) {
        if (options == null || options.isEmpty()) {
            return Normalized.of(v);
        }
        for (String o : options) {
            if (o.equalsIgnoreCase(v)) {
                return Normalized.of(o);
            }
        }
        for (String o : options) {
            if (v.contains(o) || o.contains(v)) {
                return Normalized.confirm(o, "枚举值模糊匹配: " + v + " → " + o);
            }
        }
        return Normalized.fail(v, "不在可选范围内: " + String.join("/", options));
    }
}
