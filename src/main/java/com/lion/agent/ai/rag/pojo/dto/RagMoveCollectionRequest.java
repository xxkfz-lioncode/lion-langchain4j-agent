package com.lion.agent.ai.rag.pojo.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量移动文档到指定知识库请求(collectionId = 0 表示移回默认知识库)
 */
@Data
public class RagMoveCollectionRequest {

    @NotEmpty(message = "文档 id 列表不能为空")
    @Size(max = 100, message = "单次最多移动 100 个文档")
    private List<Long> ids;

    /** 目标库 id(0 = 默认知识库) */
    @NotNull(message = "目标库不能为空")
    private Long collectionId;
}
