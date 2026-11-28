package com.lion.agent.ai.rag.pojo.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量删除文档请求(一次请求删多个, 避免前端循环逐个调单个删除接口)
 */
@Data
public class RagBatchDeleteRequest {

    @NotEmpty(message = "文档 id 列表不能为空")
    @Size(max = 100, message = "单次最多删除 100 个文档")
    private List<Long> ids;
}
