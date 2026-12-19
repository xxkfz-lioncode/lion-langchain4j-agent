package com.lion.agent.ops.assistant;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 运维助手(独立 AiService, 与企业通用助手隔离)。
 * <p>
 * 使用运维专用系统提示词(prompts/ops/system.txt)和运维工具集(opsTools),
 * 复用同一模型 Bean 和按用户隔离的会话记忆。
 * memoryId 约定为 "ops:{userId}", 与通用助手的 "chat:..." 隔离, 互不污染上下文。
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",
        streamingChatModel = "openAiStreamingChatModel",
        chatMemoryProvider = "userChatMemoryProvider",
        tools = {"opsTools"}
)
public interface OpsAssistant {

    /** 阻塞式运维问答 */
    @SystemMessage(fromResource = "prompts/ops/system.txt")
    String chat(@MemoryId String memoryId, @UserMessage("{{message}}") String message);

    /** 流式运维问答(SSE 逐 token) */
    @SystemMessage(fromResource = "prompts/ops/system.txt")
    TokenStream chatStream(@MemoryId String memoryId, @UserMessage("{{message}}") String message);
}
