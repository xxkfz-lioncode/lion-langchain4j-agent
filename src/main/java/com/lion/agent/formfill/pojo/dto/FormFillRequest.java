package com.lion.agent.formfill.pojo.dto;

import lombok.Data;

import java.util.List;

/**
 * 抽取请求。
 * <p>
 * 表单来源二选一:
 * <ul>
 *   <li>templateCode / templateId: 使用已注册模板(页面常规用法);</li>
 *   <li>fields: 内联字段定义(外部系统临时调用, 不必先注册模板)。</li>
 * </ul>
 * 素材二选一: TEXT 用 content; IMAGE 用 imageBase64(前端压缩后的 base64, 不含 data: 前缀)。
 */
@Data
public class FormFillRequest {

    /** 模板主键(与 templateCode 二选一, 页面常规用法) */
    private Long templateId;

    /** 模板编码(与 templateId 二选一) */
    private String templateCode;

    /** 内联字段定义(与模板二选一, 优先内联) */
    private List<FormFieldDef> fields;

    /** TEXT / IMAGE */
    private String inputType;

    /** 文本素材 */
    private String content;

    /** 图片 base64(不含 data:image/...;base64, 前缀) */
    private String imageBase64;

    /** 图片 MIME(默认 image/png) */
    private String imageMime;

    /** 图片原始文件名(仅用于提示展示) */
    private String imageName;
}
