package com.lion.agent.formfill.pojo.dto;

import lombok.Data;

import java.util.List;

/**
 * 模板新增/编辑入参。
 * <p>
 * fields 直接收结构化数组(而不是 JSON 字符串), 由 Jackson 负责序列化落库,
 * 前端也就不用自己拼 JSON 字符串。
 */
@Data
public class FormTemplateDTO {

    /** 模板主键: 新增时为空, 修改时必传 */
    private Long id;

    /** 模板编码: 唯一, 只允许小写字母/数字/下划线/中划线, 创建后不可修改 */
    private String code;

    /** 模板名称 */
    private String name;

    /** 用途说明: 描述从什么素材抽什么信息 */
    private String description;

    /** 分类: 售后 / 财务 / 人事 / 通用 */
    private String category;

    /** 字段定义列表(与数据库 fields_json 一一对应) */
    private List<FormFieldDef> fields;

    /** 启用标记: 1 启用 / 0 停用, 为空时默认启用 */
    private Integer enabled;
}
