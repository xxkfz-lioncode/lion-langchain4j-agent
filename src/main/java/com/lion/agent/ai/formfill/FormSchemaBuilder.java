package com.lion.agent.ai.formfill;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lion.agent.ai.structured.StructuredTarget;
import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把「运行时字段定义」翻译成模型可用的抽取契约。
 * <p>
 * 这是通用填表能成立的关键: 字段来自数据库而不是 Java 类, 所以 JSON Schema 必须动态构建。
 * <p>
 * 输出结构(全部为字符串, 类型转换交给 {@link FieldNormalizer}):
 * <pre>
 * {
 *   "customer_name": "张伟",
 *   "phone": "138-0013-8000",
 *   "_evidence": "customer_name=我是张伟; phone=电话 138-0013-8000"
 * }
 * </pre>
 * 单独用 {@code _evidence} 承载原文依据, 而不是把每个字段包成对象 —— 结构越扁平,
 * 模型越不容易漏字段, 解析也越简单。依据在服务端逐字回查原文, 查不到即丢弃(防幻觉)。
 */
@Slf4j
public final class FormSchemaBuilder {

    /** 依据字段的固定 key(以 _ 开头, 不会与业务字段冲突) */
    public static final String EVIDENCE_KEY = "_evidence";

    private FormSchemaBuilder() {
    }

    /**
     * 构建一次抽取所需的全部输入。
     *
     * @param fields 字段定义
     * @param text   素材文本
     */
    public static Prepared prepare(List<FormFieldDef> fields, String text) {
        JsonObjectSchema.Builder root = JsonObjectSchema.builder();
        List<String> required = new ArrayList<>();
        for (FormFieldDef f : fields) {
            root.addStringProperty(f.getKey(), propertyDesc(f));
            required.add(f.getKey());
        }
        root.addStringProperty(EVIDENCE_KEY, "仅对有值的字段给出原文依据, 格式 key=原文片段;key=原文片段, 片段逐字摘抄且不超过30字, 空值字段不要写进这里");
        required.add(EVIDENCE_KEY);

        JsonSchema schema = JsonSchema.builder()
                .name("FormFillResult")
                .rootElement(root.required(required.toArray(new String[0])).build())
                .build();

        String guide = fieldGuide(fields);
        StructuredTarget<Map> target = StructuredTarget.of(Map.class, schema, guide);
        return new Prepared(target, buildPrompt(fields, text), guide);
    }

    /** 目标 + 用户消息(字段说明 + 素材) + 字段说明(降级到纯提示词时复用) */
    public record Prepared(StructuredTarget<Map> target, String prompt, String fieldGuide) {
    }

    private static String propertyDesc(FormFieldDef f) {
        StringBuilder sb = new StringBuilder(f.getLabel() == null ? f.getKey() : f.getLabel());
        sb.append(", 类型 ").append(f.typeOf());
        // 格式约束单独说明, 让模型知道「必须长成手机号的样子」, 而不是只有类型信息
        if (f.formatOf() != null) {
            sb.append(", 格式 ").append(FormFieldDef.formatLabel(f.formatOf()));
        }
        // 自定义约束(长度/区间/正则/跨字段)逐条拼进描述, 模型才知道边界在哪
        for (FieldRule rule : f.rulesOf()) {
            String summary = rule.summary();
            if (!summary.isEmpty()) {
                sb.append(", ").append(summary);
            }
        }
        if (f.isRequired()) {
            sb.append(", 必填");
        }
        if (f.getOptions() != null && !f.getOptions().isEmpty()) {
            sb.append(", 只能取 ").append(String.join(" / ", f.getOptions()));
        }
        if (f.getHint() != null && !f.getHint().isBlank()) {
            sb.append("; ").append(f.getHint());
        }
        sb.append("; 未找到填空字符串");
        return sb.toString();
    }

    /** 纯提示词方式(JSON_MODE / PROMPT_ONLY)用的字段说明 */
    private static String fieldGuide(List<FormFieldDef> fields) {
        StringBuilder sb = new StringBuilder();
        for (FormFieldDef f : fields) {
            sb.append("- ").append(f.getKey()).append(" (").append(propertyDesc(f)).append(")\n");
        }
        return sb.toString();
    }

    private static String buildPrompt(List<FormFieldDef> fields, String text) {
        // 跨字段约束单独成段: 写进单字段描述里模型容易顾此失彼
        String global = FormRuleValidator.globalConstraints(fields);
        String globalBlock = global.isEmpty() ? ""
                : "\n【全局约束】(字段之间的关系, 必须同时满足)\n" + global;
        return """
                你是信息抽取器。请从【素材】中抽取【字段】要求的全部信息。
                只输出 JSON 对象, 不要解释, 不要 markdown 围栏。

                【字段】
                %s%s
                【规则】
                1. JSON 的键必须是上面列出的字段 key, 值一律为字符串; 素材中没有的字段填空字符串 "";
                2. 额外输出 "_evidence": 只记录【有值字段】的原文依据, 格式为 key=原文片段;key=原文片段,
                   片段必须逐字摘抄素材原文且不超过30字, 不得改写或概括; 空值字段不要写进 _evidence;
                3. 严禁编造、推算素材中不存在的信息; 没有依据的字段必须留空;
                4. 不要输出字段定义以外的任何键。

                【素材】
                %s
                """.formatted(fieldGuide(fields), globalBlock, text);
    }

    /** 模型输出统一成 Map(兼容不同反序列化实现) */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        JSONObject obj = JSONUtil.parseObj(value);
        Map<String, Object> out = new LinkedHashMap<>();
        obj.forEach((k, v) -> out.put(k, v));
        return out;
    }

    /** 解析 "a=片段; b=片段" 形式的依据串(也兼容模型直接输出对象的情况) */
    public static Map<String, String> parseEvidence(Object raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null) {
            return map;
        }
        if (raw instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                if (v != null && !String.valueOf(v).isBlank()) {
                    map.put(String.valueOf(k).trim(), String.valueOf(v).trim());
                }
            });
            return map;
        }
        String s = String.valueOf(raw);
        for (String part : s.split("[;；\\n]")) {
            int idx = part.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            String k = part.substring(0, idx).trim();
            String v = part.substring(idx + 1).trim();
            if (!k.isEmpty() && !v.isEmpty()) {
                // 模型偶尔会把整段原文塞进依据, 截断成前缀仍是原文片段, 不影响逐字回查
                map.put(k, v.length() > 60 ? v.substring(0, 60) : v);
            }
        }
        return map;
    }

    /** 取字段的字符串值(空 → 空串) */
    public static String valueOf(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 依据是否能在原文中找到(去空白后做包含判断, 容忍空格/换行差异) */
    public static boolean evidenceInText(String evidence, String text) {
        if (evidence == null || evidence.isBlank() || text == null || text.isBlank()) {
            return false;
        }
        String e = evidence.replaceAll("\\s+", "");
        String t = text.replaceAll("\\s+", "");
        if (e.length() < 2) {
            return false;
        }
        return t.contains(e);
    }

    /**
     * 抽取值本身是否出现在素材中(去空白与常见标点后比较)。
     * <p>
     * 依据串的格式由模型自由发挥, 可能带标签、用中文 key、或摘取的片段与原文有标点差异;
     * 直接丢弃会把大量有出处的值清掉。这里放宽到「值本身在素材里出现过」, 作为防幻觉兜底:
     * 值都没有出处才判定为编造。
     */
    public static boolean valueInText(String value, String text) {
        if (value == null || value.isBlank() || text == null || text.isBlank()) {
            return false;
        }
        String v = canonical(value);
        String t = canonical(text);
        // 单字/单数字太容易碰巧命中, 不作为依据
        return v.length() >= 2 && t.contains(v);
    }

    private static String canonical(String s) {
        return s.replaceAll("[\\s\\-—－_,，。.、:：;；'\"()（）【】\\[\\]]", "");
    }
}
