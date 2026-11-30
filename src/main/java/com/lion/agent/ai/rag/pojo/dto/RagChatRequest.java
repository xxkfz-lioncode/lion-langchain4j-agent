package com.lion.agent.ai.rag.pojo.dto;


import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * RAG 知识库问答请求
 */
@Data
public class RagChatRequest {

    @NotBlank(message = "问题内容不能为空")
    private String question;

    /** 检索范围限定库(0/null = 全部库; 指定库时仅在该库文档的片段中检索) */
    private Long collectionId;
}
