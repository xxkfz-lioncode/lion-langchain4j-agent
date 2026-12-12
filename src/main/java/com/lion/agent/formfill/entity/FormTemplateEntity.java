package com.lion.agent.formfill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 智能填表-表单模板(t_form_template)。
 * <p>
 * {@code fieldsJson} 存 {@link com.lion.agent.formfill.pojo.dto.FormFieldDef} 数组的 JSON 文本,
 * 模板即「一份字段定义」, 抽取引擎据此动态生成 JSON Schema, 因此新增表单无需改代码。
 */
@Data
@TableName("t_form_template")
public class FormTemplateEntity {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 模板编码: 唯一, 调用方据此选择表单(小写字母/数字/下划线/中划线) */
    private String code;

    /** 模板名称: 页面展示与卡片标题 */
    private String name;

    /** 用途说明: 描述这份表单从什么素材里抽什么信息 */
    private String description;

    /** 分类: 售后 / 财务 / 人事 / 通用 */
    private String category;

    /** 字段定义 JSON 数组: [{key,label,type,required,hint,options,pattern}] */
    private String fieldsJson;

    /** 启用标记: 1 启用 / 0 停用(停用后不可用于抽取) */
    private Integer enabled;

    /** 创建人 id(迁移前预置的数据可能为空, 不影响任何操作权限) */
    private Long createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间(修改模板时刷新) */
    private LocalDateTime updateTime;
}
