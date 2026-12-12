package com.lion.agent.formfill.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 任务列表项(不含 inputText / fieldJson 等大字段, 避免列表接口过重)。
 */
@Data
public class FormFillTaskVO {

    /** 任务主键(详情/确认/取消据此定位) */
    private Long id;

    /** 模板名称快照(列表展示) */
    private String templateName;

    /** 模板编码快照(列表展示) */
    private String templateCode;

    /** 素材类型: TEXT / IMAGE */
    private String inputType;

    /** 任务状态: PENDING / EXTRACTED / CONFIRMED / CANCELLED / FAILED */
    private String status;

    /** 素材内容预览(截取前若干字, 列表展示用) */
    private String inputPreview;

    /** 已填字段数 */
    private Integer filled;

    /** 字段总数 */
    private Integer total;

    /** 实际生效的结构化输出策略(JSON Schema / JSON Mode / 纯提示词) */
    private String strategy;

    /** 抽取耗时(毫秒) */
    private Integer costMs;

    /** 创建时间 */
    private LocalDateTime createTime;
}
