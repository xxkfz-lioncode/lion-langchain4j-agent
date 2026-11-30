package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识库集合列表项(左侧库面板数据源): 含实时统计, 不落库冗余
 */
@Data
public class RagCollectionVO {

    /** 库 id */
    private Long id;

    /** 库名 */
    private String name;

    /** 库描述 */
    private String description;

    /** 面板展示排序 */
    private Integer sortOrder;

    /** 库级默认切分方式(解析弹窗预填, 可空 = 用全局默认) */
    private String splitterType;

    /** 库级默认片段大小(字符) */
    private Integer segmentSize;

    /** 库级默认相邻片段重叠(字符) */
    private Integer overlapSize;

    /** 库级默认正则(仅 REGEX 方式) */
    private String splitterPattern;

    /** 创建人 */
    private String owner;

    /** 库内文档数(实时 count(rag_document.collection_id)) */
    private Long documentCount;

    /** 库内片段总数(实时 count(rag_segment join rag_document)) */
    private Long segmentCount;

    /** 创建时间 */
    private LocalDateTime createTime;
}
