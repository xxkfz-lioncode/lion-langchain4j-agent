package com.lion.agent.formfill.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 已确认数据行(填表数据查询页的一行)。
 * <p>
 * 列由模板字段动态决定, 因此值放在 {@code values} 里按字段 key 取值,
 * 而不是为每张表单建一个强类型 VO —— 那样通用引擎就退化成了硬编码。
 */
@Data
public class FormFillRecordVO {

    /** 任务主键(前端打开详情用) */
    private Long taskId;

    /** 模板编码: 同一模板的行才能放在同一张表里 */
    private String templateCode;

    /** 模板名称(表格标题展示) */
    private String templateName;

    /** 确认时间(取任务更新时间, admin 复盘时用于排序) */
    private LocalDateTime confirmedTime;

    /** 确认后的最终值: key = 字段 key, value = 用户确认值 */
    private Map<String, String> values;
}
