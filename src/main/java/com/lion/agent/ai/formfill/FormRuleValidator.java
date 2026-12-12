package com.lion.agent.ai.formfill;

import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 约束规则的校验引擎: 跨字段比较 + 依赖环检测 + 正则安全检查 + 提示词全局约束。
 * <p>
 * 单字段规则(长度/区间/正则)在 {@link FieldNormalizer} 归一化阶段就已处理;
 * 跨字段规则不同 —— 它依赖其他字段的抽取结果, 必须等全部字段判完再跑一遍,
 * 否则会出现「A 判 AUTO、B 判 AUTO, 但 A > B」的自相矛盾数据。
 */
public final class FormRuleValidator {

    /** 正则长度上限: 过长既难维护也容易触发回溯爆炸 */
    public static final int MAX_PATTERN_LENGTH = 200;

    /** 常见 ReDoS 形态: 分组内已经带量词, 分组外再叠量词, 如 (.+)+ / (.*)* / (\d+)* */
    private static final Pattern NESTED_QUANTIFIER = Pattern.compile("\\([^()]*[+*][^()]*\\)\\s*[+*{]");

    private FormRuleValidator() {
    }

    // ====================== 跨字段校验 ======================

    /**
     * 跨字段规则校验。
     *
     * @param fields 字段定义(含规则)
     * @param values 字段当前值(key → 值), 空值字段不参与比较
     * @return 不通过字段 key → 提示语(仅第一个不通过的规则)
     */
    public static Map<String, String> validateCrossFields(List<FormFieldDef> fields, Map<String, String> values) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (fields == null || values == null) {
            return errors;
        }
        Map<String, FormFieldDef> byKey = indexByKey(fields);
        for (FormFieldDef f : fields) {
            String self = values.get(f.getKey());
            if (self == null || self.isBlank()) {
                continue;
            }
            for (FieldRule rule : f.rulesOf()) {
                if (!FieldRule.K_CROSS.equals(rule.kindOf())) {
                    continue;
                }
                String targetKey = rule.getField() == null ? "" : rule.getField().trim();
                if (targetKey.isEmpty() || targetKey.equals(f.getKey())) {
                    continue;
                }
                String other = values.get(targetKey);
                // 对方没值: 无法比较, 交给「必填校验」处理, 不在这里误报
                if (other == null || other.isBlank()) {
                    continue;
                }
                Integer cmp = compareValues(self, other);
                if (cmp == null || satisfies(cmp, rule.getOp())) {
                    continue;
                }
                errors.putIfAbsent(f.getKey(), crossMessage(f, rule, byKey.get(targetKey), self, other));
            }
        }
        return errors;
    }

    /** 比较符判定: 语义为「本字段 op 目标字段」 */
    private static boolean satisfies(int cmp, String op) {
        String o = op == null ? "eq" : op.trim().toLowerCase();
        return switch (o) {
            case "lt" -> cmp < 0;
            case "gt" -> cmp > 0;
            case "gte" -> cmp >= 0;
            case "ne" -> cmp != 0;
            case "lte" -> cmp <= 0;
            default -> cmp == 0;
        };
    }

    /**
     * 值比较: 优先按日期, 其次按数值, 最后按字符串。
     * <p>
     * 不依赖字段 type, 是因为跨字段比较的两端可能一个是 date 一个是 string(旧数据),
     * 按「能解析成什么就按什么比」比强行按类型更稳。
     */
    public static Integer compareValues(String a, String b) {
        LocalDate da = parseDate(a);
        LocalDate db = parseDate(b);
        if (da != null && db != null) {
            return Integer.signum(da.compareTo(db));
        }
        BigDecimal na = parseNumber(a);
        BigDecimal nb = parseNumber(b);
        if (na != null && nb != null) {
            return Integer.signum(na.compareTo(nb));
        }
        return Integer.signum(a.compareTo(b));
    }

    private static String crossMessage(FormFieldDef self, FieldRule rule, FormFieldDef target,
                                       String selfValue, String targetValue) {
        if (rule.getMessage() != null && !rule.getMessage().isBlank()) {
            return rule.getMessage().trim();
        }
        String targetLabel = target == null || target.getLabel() == null
                ? (rule.getField() == null ? "目标字段" : rule.getField()) : target.getLabel();
        return label(self) + "(" + selfValue + ") 必须" + FieldRule.opLabel(rule.getOp())
                + targetLabel + "(" + targetValue + ")";
    }

    // ====================== 依赖环 ======================

    /**
     * 跨字段规则是否构成环(A ≤ B 且 B ≤ A 这类)。
     * <p>
     * 成环不会让校验死循环, 但会让所有配置永远无法同时满足, 属于必然的配置错误,
     * 保存阶段直接拒绝比运行期才暴露更好。
     */
    public static boolean hasCycle(List<FormFieldDef> fields) {
        Map<String, List<String>> edges = new HashMap<>();
        for (FormFieldDef f : fields) {
            for (FieldRule r : f.rulesOf()) {
                if (!FieldRule.K_CROSS.equals(r.kindOf())) {
                    continue;
                }
                String target = r.getField() == null ? "" : r.getField().trim();
                if (!target.isEmpty()) {
                    edges.computeIfAbsent(f.getKey(), k -> new ArrayList<>()).add(target);
                }
            }
        }
        Set<String> visiting = new HashSet<>();
        Set<String> done = new HashSet<>();
        for (String start : edges.keySet()) {
            if (dfs(start, edges, visiting, done)) {
                return true;
            }
        }
        return false;
    }

    private static boolean dfs(String node, Map<String, List<String>> edges,
                               Set<String> visiting, Set<String> done) {
        if (done.contains(node)) {
            return false;
        }
        if (!visiting.add(node)) {
            return true;
        }
        for (String next : edges.getOrDefault(node, List.of())) {
            if (dfs(next, edges, visiting, done)) {
                return true;
            }
        }
        visiting.remove(node);
        done.add(node);
        return false;
    }

    // ====================== 正则安全 ======================

    /**
     * 检查用户填写的正则是否可用。
     *
     * @return 问题描述; null 表示可用
     */
    public static String patternProblem(String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return "正则表达式不能为空";
        }
        String p = pattern.trim();
        if (p.length() > MAX_PATTERN_LENGTH) {
            return "正则过长(最多 " + MAX_PATTERN_LENGTH + " 字符)";
        }
        if (NESTED_QUANTIFIER.matcher(p).find()) {
            return "正则包含嵌套量词(如 (.+)+), 可能导致回溯爆炸, 请改写";
        }
        try {
            Pattern.compile(p);
        } catch (Exception e) {
            return "正则语法错误: " + e.getMessage();
        }
        return null;
    }

    // ====================== 提示词全局约束 ======================

    /**
     * 生成提示词里的「全局约束」段落。
     * <p>
     * 跨字段规则不能只写在单个字段的 property 描述里 —— 模型逐字段生成时会顾此失彼,
     * 单独成段能明显提高同时满足两侧约束的比例。
     *
     * @return 每行一条约束; 没有跨字段规则时返回空串
     */
    public static String globalConstraints(List<FormFieldDef> fields) {
        if (fields == null || fields.isEmpty()) {
            return "";
        }
        Map<String, FormFieldDef> byKey = indexByKey(fields);
        StringBuilder sb = new StringBuilder();
        for (FormFieldDef f : fields) {
            for (FieldRule r : f.rulesOf()) {
                if (!FieldRule.K_CROSS.equals(r.kindOf())) {
                    continue;
                }
                String targetKey = r.getField() == null ? "" : r.getField().trim();
                if (targetKey.isEmpty()) {
                    continue;
                }
                FormFieldDef target = byKey.get(targetKey);
                sb.append("- ").append(label(f)).append(" 必须")
                        .append(FieldRule.opLabel(r.getOp())).append(" ")
                        .append(target == null ? targetKey : label(target));
                if (r.getMessage() != null && !r.getMessage().isBlank()) {
                    sb.append("（").append(r.getMessage().trim()).append("）");
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    // ====================== 工具 ======================

    /** 值能否被识别为日期或数字(用于保存阶段校验区间边界是否可比较) */
    public static boolean isParsable(String value) {
        return parseDate(value) != null || parseNumber(value) != null;
    }

    private static Map<String, FormFieldDef> indexByKey(List<FormFieldDef> fields) {
        Map<String, FormFieldDef> map = new HashMap<>();
        for (FormFieldDef f : fields) {
            if (f.getKey() != null) {
                map.putIfAbsent(f.getKey(), f);
            }
        }
        return map;
    }

    private static String label(FormFieldDef f) {
        return f.getLabel() == null || f.getLabel().isBlank() ? f.getKey() : f.getLabel();
    }

    private static final DateTimeFormatter[] DATE_FORMATS = {
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyyMMdd")
    };

    private static LocalDate parseDate(String v) {
        if (v == null) {
            return null;
        }
        String s = v.trim();
        if (s.length() < 6 || s.length() > 10) {
            return null;
        }
        for (DateTimeFormatter fmt : DATE_FORMATS) {
            try {
                return LocalDate.parse(s, fmt);
            } catch (Exception ignored) {
                // 尝试下一种格式
            }
        }
        return null;
    }

    private static BigDecimal parseNumber(String v) {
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
}
