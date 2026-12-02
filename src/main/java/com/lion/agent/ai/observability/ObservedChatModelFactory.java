package com.lion.agent.ai.observability;

import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * 可观测 ChatModel 工厂: 统一解决「手工构建的模型不在 Spring starter 装配链路里,
 * {@link ChatModelListener} Bean 不会自动挂载, 调用不落 llm_call_log」的盲区。
 * <p>
 * 背景: langchain4j-open-ai-spring-boot-starter 只对<b>自动装配</b>的
 * {@code openAiChatModel} 自动收集容器中的 ChatModelListener Bean;
 * 业务代码自建 {@code OpenAiChatModel.builder()...build()}(如 VLM 看图说话、
 * 将来的 rerank/连通性测试)不会走这套机制 —— 调用无审计。
 * <p>
 * 本工厂把「构建即挂监听器」收敛为唯一入口, 使用模式两步:
 * <ol>
 *   <li><b>构建</b>: {@link #create(ModelSpec)} —— 自动挂全部 ChatModelListener Bean,
 *       请求/响应/错误 + Token 用量 + 耗时自动落 llm_call_log(与对话链路同一套观测);</li>
 *   <li><b>调用</b>: {@link #callAudited(String, Long, Supplier)} —— 业务包装器,
 *       自动登记/清理 {@link LlmCallContext}(userId/bizId), 日志可按 bizId 追踪归因;
 *       未包装的裸调用也能落日志, 仅 userId/bizId 为空(与结构化输出等无上下文链路一致)。</li>
 * </ol>
 * bizId 约定: 系统任务链路用「前缀:标识」格式(如 {@code vlm-caption:doc-12:9f3a}),
 * 前缀区分链路类型, 与对话链路的 16 位随机串并存于同一张表。
 */
@Component
public class ObservedChatModelFactory {

    /** 容器中全部模型监听器(与 starter 的收集语义一致: 有多少挂多少) */
    private final List<ChatModelListener> listeners;

    public ObservedChatModelFactory(ObjectProvider<ChatModelListener> listeners) {
        this.listeners = listeners.orderedStream().toList();
    }

    /**
     * 模型构建参数(OpenAi 兼容协议的最小集, 覆盖现有手工构建场景的全部字段)。
     */
    public record ModelSpec(String baseUrl, String apiKey, String modelName,
                            Duration timeout, int maxRetries,
                            boolean logRequests, boolean logResponses) {
    }

    /**
     * 构建带可观测性的 OpenAI 兼容模型: 监听器在 build 前挂入,
     * 每次调用(含工具循环的多轮)都会被 {@link LoggingChatModelListener} 记录并异步落库。
     */
    public OpenAiChatModel create(ModelSpec spec) {
        return OpenAiChatModel.builder()
                .baseUrl(spec.baseUrl())
                .apiKey(spec.apiKey())
                .modelName(spec.modelName())
                .timeout(spec.timeout())
                .maxRetries(spec.maxRetries())
                .logRequests(spec.logRequests())
                .logResponses(spec.logResponses())
                .listeners(listeners)
                .build();
    }

    /**
     * 带审计上下文的调用包装器: 调用前登记 userId/bizId(监听器 onRequest 取走),
     * 结束后清理 ThreadLocal(解析任务等无 HTTP 请求的线程必须自清, 无拦截器兜底)。
     *
     * @param bizId  业务追踪id(「前缀:标识」格式, 自定义)
     * @param userId 触发用户(系统任务可空)
     * @param action 模型调用本体(可含多轮调用, 共享同一上下文)
     */
    public static <T> T callAudited(String bizId, Long userId, Supplier<T> action) {
        LlmCallContext.beginSystem(bizId, userId);
        try {
            return action.get();
        } finally {
            LlmCallContext.clear();
        }
    }
}
