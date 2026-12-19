package com.lion.agent.common.util;

/**
 * 对话记忆 id 工具。
 * <p>
 * langchain4j 按 memoryId 隔离会话上下文, 统一在此拼装格式, 避免对话相关接口各写一份。
 */
public final class ChatUtils {

    /** 业务类型: 通用对话助手 */
    public static final String BIZ_CHAT = "chat";
    /** 业务类型: 智能运维助手 */
    public static final String BIZ_OPS = "ops";

    private ChatUtils() {
    }

    /** 拼装 langchain4j 会话记忆 id: chat:{userId}:{conversationId} */
    public static String memoryId(Long userId, Long conversationId) {
        return "chat:" + userId + ":" + conversationId;
    }

    /** 拼装运维会话记忆 id: ops:{userId}:{conversationId}(与通用对话隔离, 但仍落 chat_message) */
    public static String opsMemoryId(Long userId, Long conversationId) {
        return "ops:" + userId + ":" + conversationId;
    }
}
