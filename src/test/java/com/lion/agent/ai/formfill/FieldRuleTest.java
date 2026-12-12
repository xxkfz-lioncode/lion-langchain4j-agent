package com.lion.agent.ai.formfill;

import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import com.lion.agent.formfill.support.FormFillJsonSupport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 字段约束规则的纯内存测试: 不启动 Spring, 只验证归一化与跨字段校验的行为边界。
 */
class FieldRuleTest {

    private static FormFieldDef field(String key, String type) {
        FormFieldDef f = new FormFieldDef();
        f.setKey(key);
        f.setLabel(key);
        f.setType(type);
        return f;
    }

    private static FieldRule rule(String kind) {
        FieldRule r = new FieldRule();
        r.setKind(kind);
        return r;
    }

    @Test
    void lengthRuleShouldMarkNeedConfirmWhenTooLong() {
        FormFieldDef f = field("company", "string");
        FieldRule r = rule(FieldRule.K_LENGTH);
        r.setMinLength(2);
        r.setMaxLength(4);
        f.setRules(List.of(r));

        FieldNormalizer.Normalized ok = FieldNormalizer.normalize(f, "阿里巴巴");
        assertTrue(ok.ok());
        assertFalse(ok.needConfirm());

        FieldNormalizer.Normalized tooLong = FieldNormalizer.normalize(f, "阿里巴巴集团控股");
        assertTrue(tooLong.needConfirm());
        assertTrue(tooLong.message().contains("长度超过"));
    }

    @Test
    void rangeRuleShouldCompareNumbers() {
        FormFieldDef f = field("amount", "decimal");
        FieldRule r = rule(FieldRule.K_RANGE);
        r.setMin("0");
        r.setMax("10000");
        f.setRules(List.of(r));

        assertFalse(FieldNormalizer.normalize(f, "9999.99").needConfirm());
        assertTrue(FieldNormalizer.normalize(f, "10000.01").needConfirm());
    }

    @Test
    void rangeRuleShouldCompareDates() {
        FormFieldDef f = field("sign_date", "date");
        FieldRule r = rule(FieldRule.K_RANGE);
        r.setMin("2026-01-01");
        r.setMax("2026-12-31");
        f.setRules(List.of(r));

        assertFalse(FieldNormalizer.normalize(f, "2026-06-01").needConfirm());
        FieldNormalizer.Normalized out = FieldNormalizer.normalize(f, "2027-01-01");
        assertTrue(out.needConfirm());
        assertTrue(out.message().contains("不能晚于"));
    }

    @Test
    void patternRuleShouldFallBackToConfirm() {
        FormFieldDef f = field("batch", "string");
        FieldRule r = rule(FieldRule.K_PATTERN);
        r.setPattern("^[A-Z]{2}\\d{8}$");
        f.setRules(List.of(r));

        assertFalse(FieldNormalizer.normalize(f, "AB12345678").needConfirm());
        assertTrue(FieldNormalizer.normalize(f, "ab123").needConfirm());
    }

    @Test
    void crossFieldShouldRejectStartAfterEnd() {
        FormFieldDef start = field("start_date", "date");
        FormFieldDef end = field("end_date", "date");
        FieldRule r = rule(FieldRule.K_CROSS);
        r.setField("end_date");
        r.setOp("lte");
        start.setRules(List.of(r));

        List<FormFieldDef> fields = List.of(start, end);
        assertTrue(FormRuleValidator.validateCrossFields(fields,
                Map.of("start_date", "2026-01-01", "end_date", "2026-06-01")).isEmpty());

        Map<String, String> errors = FormRuleValidator.validateCrossFields(fields,
                Map.of("start_date", "2026-07-01", "end_date", "2026-06-01"));
        assertEquals(1, errors.size());
        assertTrue(errors.containsKey("start_date"));
    }

    @Test
    void crossFieldShouldSkipWhenCounterpartMissing() {
        FormFieldDef start = field("start_date", "date");
        FormFieldDef end = field("end_date", "date");
        FieldRule r = rule(FieldRule.K_CROSS);
        r.setField("end_date");
        r.setOp("lte");
        start.setRules(List.of(r));

        // 对方没抽到值: 交给必填校验, 这里不应误报
        assertTrue(FormRuleValidator.validateCrossFields(List.of(start, end),
                Map.of("start_date", "2026-07-01")).isEmpty());
    }

    @Test
    void cycleShouldBeDetected() {
        FormFieldDef a = field("a", "date");
        FormFieldDef b = field("b", "date");
        FieldRule ra = rule(FieldRule.K_CROSS);
        ra.setField("b");
        ra.setOp("lte");
        a.setRules(List.of(ra));
        FieldRule rb = rule(FieldRule.K_CROSS);
        rb.setField("a");
        rb.setOp("lte");
        b.setRules(List.of(rb));

        assertTrue(FormRuleValidator.hasCycle(List.of(a, b)));
        assertFalse(FormRuleValidator.hasCycle(List.of(a)));
    }

    @Test
    void unsafePatternShouldBeRejected() {
        assertNull(FormRuleValidator.patternProblem("^\\d{4}$"));
        assertNotNull(FormRuleValidator.patternProblem("(.+)+"));
        assertNotNull(FormRuleValidator.patternProblem("^(abc$"));
    }

    @Test
    void legacyPatternShouldMigrateIntoRules() {
        FormFieldDef f = field("code", "string");
        f.setPattern("^A\\d+$");

        String json = FormFillJsonSupport.write(List.of(f));
        List<FormFieldDef> parsed = FormFillJsonSupport.readFields(json);

        assertEquals(1, parsed.get(0).rulesOf().size());
        assertEquals(FieldRule.K_PATTERN, parsed.get(0).rulesOf().get(0).kindOf());
        assertEquals("^A\\d+$", parsed.get(0).rulesOf().get(0).getPattern());
    }

    @Test
    void rulesShouldSurviveJsonRoundTrip() {
        FormFieldDef f = field("amount", "decimal");
        FieldRule r = rule(FieldRule.K_RANGE);
        r.setMin("0");
        r.setMax("100");
        f.setRules(List.of(r));

        List<FormFieldDef> parsed = FormFillJsonSupport.readFields(FormFillJsonSupport.write(List.of(f)));
        FieldRule back = parsed.get(0).rulesOf().get(0);
        assertEquals(FieldRule.K_RANGE, back.kindOf());
        assertEquals("0", back.getMin());
        assertEquals("100", back.getMax());
        // 不应把内部判定方法序列化成多余属性
        assertFalse(FormFillJsonSupport.write(List.of(f)).contains("configured"));
    }

    @Test
    void globalConstraintsShouldUseLabels() {
        FormFieldDef start = field("start_date", "date");
        start.setLabel("开始日期");
        FormFieldDef end = field("end_date", "date");
        end.setLabel("结束日期");
        FieldRule r = rule(FieldRule.K_CROSS);
        r.setField("end_date");
        r.setOp("lte");
        start.setRules(List.of(r));

        String text = FormRuleValidator.globalConstraints(List.of(start, end));
        assertTrue(text.contains("开始日期"));
        assertTrue(text.contains("结束日期"));
        assertTrue(text.contains("小于或等于"));
    }
}
