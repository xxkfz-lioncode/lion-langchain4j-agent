package com.lion.agent.ai.rag.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 知识库集合新建/编辑请求
 */
@Data
public class RagCollectionRequest {

    /** 库名(唯一) */
    @NotBlank(message = "库名不能为空")
    @Size(max = 64, message = "库名最长 64 字符")
    private String name;

    /** 库描述(可空) */
    @Size(max = 255, message = "描述最长 255 字符")
    private String description;

    /** 面板展示排序(可空 = 0) */
    private Integer sortOrder;

    /** 库级默认切分方式(可空 = 用全局默认) */
    private String splitterType;

    /** 库级默认片段大小(字符) */
    private Integer segmentSize;

    /** 库级默认相邻片段重叠(字符) */
    private Integer overlapSize;

    /** 库级默认正则(仅 REGEX 方式) */
    private String splitterPattern;
}
