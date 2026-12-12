package com.lion.agent.formfill.pojo.vo;

import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 模板展示对象(前端直接据此渲染模板卡片与字段表单)。
 */
@Data
public class FormTemplateVO {

    /** 模板主键 */
    private Long id;

    /** 模板编码: 全局唯一, 前端据此选择表单 */
    private String code;

    /** 模板名称: 下拉框与卡片标题展示 */
    private String name;

    /** 用途说明: 描述从什么素材抽什么信息 */
    private String description;

    /** 分类: 售后 / 财务 / 人事 / 通用 */
    private String category;

    /** 字段定义列表(前端据 type/format/options 渲染控件) */
    private List<FormFieldDef> fields;

    /** 字段数量(由 converter 从 fields 派生) */
    private Integer fieldCount;

    /** 已确认记录条数(按当前用户权限统计, 仅数据归档页下拉展示用) */
    private Integer recordCount;

    /** 启用标记: 1 启用 / 0 停用, 停用后不可用于抽取 */
    private Integer enabled;

    /** 更新时间(修改模板时刷新) */
    private LocalDateTime updateTime;
}
