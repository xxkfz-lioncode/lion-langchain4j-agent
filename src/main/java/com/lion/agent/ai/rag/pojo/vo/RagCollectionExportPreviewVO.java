package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

/**
 * 知识库导出预览(前端导出确认框数据源): 库名 + 文档/片段/版本统计 + 原文总体积。
 * 同时承担导出前的校验入口(库不存在/空库在此报错, 避免响应流提交后才发现问题)。
 */
@Data
public class RagCollectionExportPreviewVO {

    /** 库名(0 = 默认知识库) */
    private String libName;

    /** 该库文档数 */
    private Long documentCount;

    /** 该库片段总数(各文档 segmentCount 之和) */
    private Long segmentCount;

    /** 归档历史版本数(rag_document_version) */
    private Long versionCount;

    /** 当前版本原文总体积(字节) */
    private Long totalBytes;
}
