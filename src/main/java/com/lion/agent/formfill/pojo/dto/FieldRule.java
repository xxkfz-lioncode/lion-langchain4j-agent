package com.lion.agent.formfill.pojo.dto;

import lombok.Data;

import java.util.List;

/**
 * 字段级约束规则(模板 fields_json 中字段定义的一部分)。
 * <p>
 * 为什么要单独建规则对象, 而不是继续往 {@link FormFieldDef} 上加 min/max/pattern 等字段:
 * <ul>
 *   <li>约束会持续增加(长度、区间、正则、跨字段、表达式……), 平铺字段会让定义膨胀成十几个可选属性;</li>
 *   <li>同一种约束可以被多个字段复用, 数组结构天然支持多规则叠加;</li>
 *   <li>校验、提示词生成、前端渲染都只需遍历数组, 新增规则类型不用改表结构。</li>
 * </ul>
 * 单字段规则(长度/区间/正则)在归一化阶段生效; 跨字段规则必须等所有字段抽完再统一校验,
 * 由 {@code FormRuleValidator} 负责第二阶段。
 */
@Data
public class FieldRule {

    /** 正则匹配 */
    public static final String K_PATTERN = "pattern";
    /** 字符长度区间(文本类) */
    public static final String K_LENGTH = "length";
    /** 数值 / 日期区间 */
    public static final String K_RANGE = "range";
    /** 跨字段比较(如 开始日期 ≤ 结束日期) */
    public static final String K_CROSS = "cross";

    /** 支持的规则类型(顺序即前端下拉展示顺序) */
    public static final List<String> KINDS = List.of(K_PATTERN, K_LENGTH, K_RANGE, K_CROSS);

    /** 跨字段比较符 */
    public static final List<String> OPS = List.of("lt", "lte", "gt", "gte", "eq", "ne");

    /** 规则类型: pattern / length / range / cross */
    private String kind;

    /** kind=pattern: 正则表达式 */
    private String pattern;

    /** kind=length: 最少字符数(可空表示不限) */
    private Integer minLength;

    /** kind=length: 最多字符数(可空表示不限) */
    private Integer maxLength;

    /** kind=range: 下界(数值或日期字符串, 可空表示不限) */
    private String min;

    /** kind=range: 上界(可空表示不限) */
    private String max;

    /** kind=cross: 比较的目标字段 key */
    private String field;

    /** kind=cross: 比较符, 语义为「本字段 op 目标字段」 */
    private String op;

    /** 自定义提示语(留空则自动生成) */
    private String message;

    /** 归一化类型(空值返回空串, 便于 switch 分支判断) */
    public String kindOf() {
        return kind == null ? "" : kind.trim().toLowerCase();
    }

    /** 跨字段比较符的中文符号, 用于提示词与前端 tag */
    public static String opSymbol(String op) {
        if (op == null) {
            return "=";
        }
        return switch (op.trim().toLowerCase()) {
            case "lt" -> "<";
            case "lte" -> "≤";
            case "gt" -> ">";
            case "gte" -> "≥";
            case "ne" -> "≠";
            default -> "=";
        };
    }

    /** 比较符的中文描述, 用于错误提示 */
    public static String opLabel(String op) {
        if (op == null) {
            return "等于";
        }
        return switch (op.trim().toLowerCase()) {
            case "lt" -> "小于";
            case "lte" -> "小于或等于";
            case "gt" -> "大于";
            case "gte" -> "大于或等于";
            case "ne" -> "不等于";
            default -> "等于";
        };
    }

    /**
     * 规则的中文摘要, 用于提示词字段描述与前端标签。
     * <p>
     * 跨字段规则这里的 {@code field} 是 key, 展示层可自行替换为 label。
     */
    public String summary() {
        String effective = message != null && !message.isBlank() ? message.trim() : null;
        return switch (kindOf()) {
            case K_LENGTH -> {
                Integer minV = minLength;
                Integer maxV = maxLength;
                if (minV != null && maxV != null) {
                    yield "长度 " + minV + "~" + maxV + " 字";
                }
                if (minV != null) {
                    yield "长度不少于 " + minV + " 字";
                }
                if (maxV != null) {
                    yield "长度不超过 " + maxV + " 字";
                }
                yield "";
            }
            case K_RANGE -> {
                String minV = min == null ? "" : min.trim();
                String maxV = max == null ? "" : max.trim();
                if (!minV.isEmpty() && !maxV.isEmpty()) {
                    yield "取值 " + minV + "~" + maxV;
                }
                if (!minV.isEmpty()) {
                    yield "取值不小于 " + minV;
                }
                if (!maxV.isEmpty()) {
                    yield "取值不大于 " + maxV;
                }
                yield "";
            }
            case K_PATTERN -> {
                String p = pattern == null ? "" : pattern.trim();
                if (p.isEmpty()) {
                    yield "";
                }
                String shortP = p.length() > 24 ? p.substring(0, 24) + "…" : p;
                yield effective != null ? effective : "需匹配正则 " + shortP;
            }
            case K_CROSS -> {
                String target = field == null ? "" : field.trim();
                if (target.isEmpty()) {
                    yield "";
                }
                yield effective != null ? effective : "必须 " + opSymbol(op) + " " + target;
            }
            default -> "";
        };
    }

    /**
     * 该规则是否配置完整(空规则在保存前应被丢弃)。
     * <p>
     * 刻意不用 {@code isXxx} 命名: Jackson / Hutool 会把 {@code isXxx()} 当成 bean 属性序列化,
     * 多余字段会污染模板 JSON。
     */
    public boolean configured() {
        return switch (kindOf()) {
            case K_LENGTH -> minLength != null || maxLength != null;
            case K_RANGE -> (min != null && !min.isBlank()) || (max != null && !max.isBlank());
            case K_PATTERN -> pattern != null && !pattern.isBlank();
            case K_CROSS -> field != null && !field.isBlank();
            default -> false;
        };
    }
}
