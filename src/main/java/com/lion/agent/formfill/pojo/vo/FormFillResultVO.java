package com.lion.agent.formfill.pojo.vo;

import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import lombok.Data;

import java.util.List;

/**
 * 抽取结果整体返回。
 * <p>
 * 一个对象承载「模板定义 + 字段明细 + 降级信息」, 前端打开详情页时一次拿全,
 * 不需要再单独请求模板。
 */
@Data
public class FormFillResultVO {

    /** 任务主键 */
    private Long taskId;

    /** 模板编码(使用内联字段定义时为空) */
    private String templateCode;

    /** 模板名称(使用内联字段定义时为「内联字段定义」) */
    private String templateName;

    /** 模板字段定义(前端据 label/type/options 渲染控件, 与 results 同序) */
    private List<FormFieldDef> fields;

    /** 字段级结果(值/置信度/原文依据/状态) */
    private List<FieldResultVO> results;

    /** 未识别到的必填字段 key(前端提交前拦截) */
    private List<String> missing;

    /** 实际生效的结构化输出策略(JSON Schema / JSON Mode / 纯提示词) */
    private String strategy;

    /** 降级过程中的失败原因(为空表示一次成功) */
    private List<String> failures;

    /** 抽取耗时(毫秒) */
    private Integer costMs;

    /** 送入模型的文本(图片素材为 VL 识别结果), 供前端对照高亮 */
    private String inputText;

    /** 素材类型: TEXT / IMAGE */
    private String inputType;

    /** 任务状态: PENDING / EXTRACTED / CONFIRMED / CANCELLED / FAILED */
    private String status;
}
