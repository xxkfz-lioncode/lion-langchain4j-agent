package com.lion.agent.ai.rag.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG 知识库集合(库)实体: 文档的逻辑分组, 单层平铺不嵌套
 * <p>
 * 对应 rag_collection 表; collection_id = 0 为「默认知识库」(虚拟库, 不占本表记录),
 * 任何库都可以删除 —— 库内文档自动回落默认库, 向量/片段不受影响。
 * 库表同时携带默认切分配置: 解析弹窗预填库级策略(不同库可有不同解析习惯), 可临时覆盖。
 */
@Data
@TableName("rag_collection")
public class RagCollectionEntity {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 库名(唯一) */
    private String name;

    /** 库描述 */
    private String description;

    /** 面板展示排序(小在前) */
    private Integer sortOrder;

    /** 库级默认切分方式(解析弹窗预填, 可空 = 用全局默认) */
    private String splitterType;

    /** 库级默认片段大小(字符) */
    private Integer segmentSize;

    /** 库级默认相邻片段重叠(字符) */
    private Integer overlapSize;

    /** 库级默认正则(仅 REGEX 方式) */
    private String splitterPattern;

    /** 创建人(权限扩展预留, 先记录不鉴权) */
    private String owner;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间(数据库自动维护) */
    private LocalDateTime updateTime;
}
