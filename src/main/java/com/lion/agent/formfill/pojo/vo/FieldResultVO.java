package com.lion.agent.formfill.pojo.vo;

import lombok.Data;

import java.util.List;

/**
 * 字段级抽取结果(前端逐字段渲染、标色、溯源的依据)。
 * <p>
 * status 语义:
 * <ul>
 *   <li>AUTO: 有原文依据且格式校验通过, 可直接采信;</li>
 *   <li>NEED_CONFIRM: 抽到了但置信度不足(枚举模糊/格式被纠正), 需人工确认;</li>
 *   <li>EMPTY: 未抽取到;</li>
 *   <li>DROPPED: 抽到了但原文找不到依据(疑似幻觉), 已丢弃, 仅作可解释性展示;</li>
 *   <li>MODIFIED: 人工确认时被改过。</li>
 * </ul>
 */
@Data
public class FieldResultVO {

    /** 字段标识(英文/下划线), 与模板定义的 key 一致 */
    private String key;

    /** 字段展示名 */
    private String label;

    /** 基础类型: string / text / number / decimal / date / boolean / enum */
    private String type;

    /** 格式约束(phone/email/url/idcard/creditcode), 与 type 正交, 供前端展示与校验说明 */
    private String format;

    /** 是否必填(前端据此标红与提交前拦截) */
    private Boolean required;

    /** 枚举可选值(type=enum 时有值) */
    private List<String> options;

    /** 最终建议值(EMPTY/DROPPED 为空) */
    private String value;

    /** 置信度 0~1 */
    private Double confidence;

    /** 原文依据片段 */
    private String source;

    /** AUTO / NEED_CONFIRM / EMPTY / DROPPED / MODIFIED */
    private String status;

    /** 判定说明(为什么低置信度 / 为什么被丢弃), 前端 tooltip 展示 */
    private String message;
}
