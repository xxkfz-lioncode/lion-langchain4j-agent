package com.lion.agent.common.util;

/**
 * 对话记忆 id 工具。
 * <p>
 * langchain4j 按 memoryId 隔离会话上下文, 统一在此拼装格式, 避免对话相关接口各写一份。
 */
public final class ChatUtils {

    private ChatUtils() {
    }

    /** 拼装 langchain4j 会话记忆 id: chat:{userId}:{conversationId} */
    public static String memoryId(Long userId, Long conversationId) {
        return "chat:" + userId + ":" + conversationId;
    }
}
