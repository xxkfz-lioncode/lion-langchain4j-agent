package com.lion.agent.formfill.pojo.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 表单字段定义(模板 fields_json 数组的元素)。
 * <p>
 * 这是「通用填表」的核心数据结构: 引擎不认识任何业务实体, 只认这里的字段描述,
 * 因此新增一张表单 = 新增一条模板, 无需改代码。
 * <p>
 * 类型体系刻意分两层, 避免把「数据形状」和「格式约束」混为一谈:
 * <ul>
 *   <li>{@code type} 基础类型: 决定值怎么解析与标准化(string/text/number/decimal/date/boolean/enum);</li>
 *   <li>{@code format} 格式约束: 只对文本类生效, 决定值必须长什么样(phone/email/url/idcard/creditcode);</li>
 *   <li>{@code pattern} 兜底自定义正则, 用于 format 覆盖不到的业务规则。</li>
 * </ul>
 * 例: 手机号 = type {@code string} + format {@code phone}, 而不是独立一种 type。
 */
@Data
public class FormFieldDef {

    /** 基础类型: 短文本 */
    public static final String T_STRING = "string";
    /** 基础类型: 长文本 */
    public static final String T_TEXT = "text";

    /** 支持的基础类型(顺序即前端下拉展示顺序) */
    public static final List<String> SUPPORTED_TYPES = List.of(
            "string", "text", "number", "decimal", "date", "boolean", "enum");

    /** 支持的格式约束: 仅对 string/text 生效 */
    public static final List<String> SUPPORTED_FORMATS = List.of(
            "phone", "email", "url", "idcard", "creditcode");

    /** 字段标识(英文/下划线), 同时作为模型输出的 JSON key */
    private String key;

    /** 展示名 */
    private String label;

    /** 基础类型: string / text / number / decimal / date / boolean / enum */
    private String type;

    /** 是否必填(影响提交校验与模型提示) */
    private Boolean required;

    /** 字段语义说明(直接拼进抽取提示词, 写得越清楚抽取越准) */
    private String hint;

    /** 格式约束: phone / email / url / idcard / creditcode, 仅文本类可用 */
    private String format;

    /** 枚举可选值(type=enum 时必填) */
    private List<String> options;

    /**
     * 旧版单条正则(兼容字段)。
     * <p>
     * 新结构统一写进 {@link #rules}, 读取时由 {@link #normalizeRules()} 迁移;
     * 保留该字段是为了让历史模板在未重新保存前仍能正常校验。
     */
    private String pattern;

    /**
     * 字段约束规则(长度 / 区间 / 正则 / 跨字段)。
     * <p>
     * 单字段规则在归一化阶段生效, 跨字段规则在所有字段抽完后统一校验。
     */
    private List<FieldRule> rules;

    /**
     * 便捷判定: null 视为非必填。
     * <p>
     * 单独命名避免与 Lombok 生成的 {@code getRequired()} 语义混淆(前者返回 boolean, 后者可能为 null)。
     */
    public boolean isRequired() {
        return Boolean.TRUE.equals(required);
    }

    /** 归一化类型(空值按 string 处理, 不区分大小写) */
    public String typeOf() {
        return type == null || type.isBlank() ? T_STRING : type.trim().toLowerCase();
    }

    /** 归一化格式(未配置返回 null) */
    public String formatOf() {
        return format == null || format.isBlank() ? null : format.trim().toLowerCase();
    }

    /** 是否文本类字段(只有文本类才能加格式约束) */
    public boolean isTextual() {
        String t = typeOf();
        return T_STRING.equals(t) || T_TEXT.equals(t);
    }

    /**
     * 兼容旧定义: 历史数据把 phone / email 直接当 type 用。
     * <p>
     * 读取时迁移为 {@code string + format}, 老模板无需改库即可继续工作;
     * 再次保存时会以新结构写回。
     */
    public void migrateLegacyType() {
        String t = typeOf();
        if ("phone".equals(t) || "email".equals(t)) {
            if (formatOf() == null) {
                format = t;
            }
            type = T_STRING;
        }
    }

    /** 规则列表(空安全, 直接遍历不用判 null) */
    public List<FieldRule> rulesOf() {
        return rules == null ? List.of() : rules;
    }

    /**
     * 旧版 {@code pattern} 迁移到 rules 数组, 并清理空规则。
     * <p>
     * 幂等: 重复调用不会产生重复规则; 保存前调用一次即可, 读取时由
     * {@code FormFillJsonSupport.readFields} 统一调用, 保证运行期两类数据同构。
     */
    public void normalizeRules() {
        List<FieldRule> merged = new ArrayList<>();
        boolean hasPatternRule = false;
        if (rules != null) {
            for (FieldRule r : rules) {
                if (r == null || !r.configured()) {
                    continue;
                }
                if (FieldRule.K_PATTERN.equals(r.kindOf())) {
                    hasPatternRule = true;
                }
                merged.add(r);
            }
        }
        if (!hasPatternRule && pattern != null && !pattern.isBlank()) {
            FieldRule legacy = new FieldRule();
            legacy.setKind(FieldRule.K_PATTERN);
            legacy.setPattern(pattern.trim());
            merged.add(legacy);
        }
        rules = merged;
    }

    /** 格式的中文名(拼提示词与前端展示共用) */
    public static String formatLabel(String format) {
        if (format == null) {
            return "";
        }
        return switch (format) {
            case "phone" -> "手机号(11 位, 可含空格/横线)";
            case "email" -> "邮箱地址";
            case "url" -> "网址(需带 http/https)";
            case "idcard" -> "身份证号(18 位)";
            case "creditcode" -> "统一社会信用代码(18 位)";
            default -> format;
        };
    }
}
