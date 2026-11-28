package com.lion.agent.ai.rag.pojo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文档预览 VO(知识库管理页「预览」弹窗数据源)。
 * <p>
 * 按格式分三种渲染模式, 前端按 mode 选择渲染组件, 无需为每种格式各写一套:
 * native = 原文预览(PDF 浏览器原生 / PPTX pptx-preview / XLS·XLSX SheetJS)
 * / markdown = md 原文 / text = txt 纯文本原文。
 */
@Data
public class RagDocPreviewVO {

    @Schema(description = "文档名")
    private String fileName;

    @Schema(description = "文件类型编码(pdf/docx/xlsx/xls/pptx/md/txt)")
    private String fileType;

    @Schema(description = "预览模式: native(PDF 原文) / markdown(Markdown 渲染) / text(等宽纯文本)")
    private String mode;

    @Schema(description = "预览内容(markdown/text 有值; native 时为空, 前端改用下载接口取原文)")
    private String content;

    @Schema(description = "内容是否因过长被截断(上限 20 万字符)")
    private Boolean truncated;

    @Schema(description = "文档已提取的内嵌图片数(提示前往图片资源页查看)")
    private Integer imageCount;
}
