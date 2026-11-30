package com.lion.agent.ai.rag.controller;

import com.lion.agent.ai.rag.pojo.dto.RagChatRequest;
import com.lion.agent.common.R;
import com.lion.agent.ai.rag.service.RagService;
import com.lion.agent.ai.rag.pojo.vo.RagAnswerVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 问答接口: 知识问答(知识问答页数据源, 登录后可用)
 * <p>
 * 端点清单:
 * <ol>
 *   <li>知识库问答: POST /api/rag-chat body={"question":"你的问题"}</li>
 * </ol>
 */
@Tag(name = "RAG 问答", description = "向量检索 + LLM 生成, 返回回答与引用来源(需登录)")
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/rag-chat")
public class RagChatController {

    private final RagService ragService;

    /**
     * 知识库问答(阻塞式, 整段返回 AI 回答 + 引用来源)
     */
    @Operation(summary = "知识库问答", description = "阻塞式, 先向量检索相关知识片段再由千问生成回答; "
            + "collectionId 指定库时仅在该库文档中检索(0/null = 全部库); "
            + "返回回答文本与引用来源列表(检索层注入, 含文档名/所属库名/匹配度/片段原文)")
    @PostMapping
    public R<RagAnswerVO> chat(@RequestBody @Valid RagChatRequest request) {
        return R.ok(ragService.answer(request.getQuestion(), request.getCollectionId()));
    }
}
