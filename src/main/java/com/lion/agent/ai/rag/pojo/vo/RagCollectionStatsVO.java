package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

/**
 * 库面板汇总统计(实时 count, 不受当前选中库/当前筛选条件影响)
 * <p>
 * 「全部文档」「默认知识库」两个固定行的 Badge 数据源: 之前前端用列表分页的 total 推算,
 * 切到某个库后 total 变成该库的分页总数, 导致全部文档/默认库计数失真(显示 0)。
 */
@Data
public class RagCollectionStatsVO {

    /** 全部文档数(所有库 + 默认知识库) */
    private Long allDocumentCount;

    /** 全部片段数(所有库 + 默认知识库) */
    private Long allSegmentCount;

    /** 默认知识库(collection_id = 0)文档数 */
    private Long defaultDocumentCount;

    /** 默认知识库片段数 */
    private Long defaultSegmentCount;
}
