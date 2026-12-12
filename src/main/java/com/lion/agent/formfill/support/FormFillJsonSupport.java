package com.lion.agent.formfill.support;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import com.lion.agent.formfill.pojo.vo.FieldResultVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能填表 JSON 转换工具。
 * <p>
 * 字段定义为运行时数据, Entity 里存的是 JSON 文本, 而 VO/DTO 里需要的是对象列表;
 * 这类「文本 <-> 对象」的无状态转换集中在此, 供 Converter(MapStruct 的 expression/default 方法)
 * 与 Service 共用, 避免同一段反序列化逻辑散落多处。
 */
@Slf4j
public final class FormFillJsonSupport {

    private FormFillJsonSupport() {
    }

    /**
     * 解析字段定义(异常向上抛, 由调用方转为业务异常)。
     * <p>
     * 两处兼容旧结构: {@code type=phone/email} 迁移为 string+format;
     * 旧版单条 {@code pattern} 迁移到统一的 {@code rules} 数组。
     * 迁移是幂等的, 重新保存时会以新结构写回。
     */
    public static List<FormFieldDef> readFields(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        List<FormFieldDef> fields = JSONUtil.toList(json, FormFieldDef.class);
        for (FormFieldDef field : fields) {
            field.migrateLegacyType();
            field.normalizeRules();
        }
        return fields;
    }

    /** 解析字段定义(异常吞掉返回空列表, 用于展示场景: 脏数据不应让整个列表接口 500) */
    public static List<FormFieldDef> readFieldsQuietly(String json) {
        try {
            return readFields(json);
        } catch (Exception e) {
            log.warn("[智能填表] 字段定义解析失败, 已降级为空: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 解析字段明细(值/置信度/来源/状态; 旧任务的 type=phone/email 在此迁移为 string+format) */
    public static List<FieldResultVO> readResults(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        List<FieldResultVO> results = JSONUtil.toList(json, FieldResultVO.class);
        for (FieldResultVO r : results) {
            String t = r.getType() == null ? "" : r.getType().toLowerCase();
            if ("phone".equals(t) || "email".equals(t)) {
                if (r.getFormat() == null) {
                    r.setFormat(t);
                }
                r.setType("string");
            }
        }
        return results;
    }

    /** 序列化任意对象(字段定义、字段明细、最终值) */
    public static String write(Object value) {
        return value == null ? null : JSONUtil.toJsonStr(value);
    }

    /**
     * 解析确认后的最终值(result_json)。
     * <p>
     * 保持 JSON 中的键顺序, 前端表格列顺序才能与模板字段顺序一致。
     */
    public static Map<String, String> readValues(String json) {
        Map<String, String> values = new LinkedHashMap<>();
        if (!StringUtils.hasText(json)) {
            return values;
        }
        JSONObject obj = JSONUtil.parseObj(json);
        obj.forEach((key, value) -> values.put(key, value == null ? "" : String.valueOf(value)));
        return values;
    }

    /** 未识别的必填字段 key(供前端提示与提交校验) */
    public static List<String> missingKeys(List<FieldResultVO> results) {
        if (results == null || results.isEmpty()) {
            return new ArrayList<>();
        }
        return results.stream()
                .filter(r -> Boolean.TRUE.equals(r.getRequired()))
                .filter(r -> !StringUtils.hasText(r.getValue()))
                .map(FieldResultVO::getKey)
                .toList();
    }
}
