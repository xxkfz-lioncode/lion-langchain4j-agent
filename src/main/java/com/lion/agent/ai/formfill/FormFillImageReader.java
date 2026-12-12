package com.lion.agent.ai.formfill;

import com.lion.agent.ai.observability.ObservedChatModelFactory;
import com.lion.agent.common.exception.BusinessException;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * 图片素材 → 文本(填表链路的第一跳)。
 * <p>
 * 复用 RAG 模块的 VLM 配置({@code lion.rag.vlm.*}, 千问 VL), 经 {@link ObservedChatModelFactory}
 * 构建以保证调用落 {@code llm_call_log}; 与「看图说话」的区别只在提示词:
 * 这里要的是<b>完整、忠实的原文转录</b>, 而不是概括性描述 —— 抽取的准确性完全取决于转录是否完整。
 * <p>
 * 边界: 未配置 api-key 时本组件不可用, 由调用方给出明确提示(而不是静默返回空文本导致全字段丢失)。
 */
@Slf4j
@Component
public class FormFillImageReader {

    /** 单图上限: 8MB 原始字节(base64 后约 11MB, 已接近多数网关的请求上限) */
    private static final long MAX_BYTES = 8L * 1024 * 1024;

    /** 转录提示词: 要求逐字转录 + 保留版面顺序, 不做概括 */
    private static final String TRANSCRIBE_PROMPT = """
            请把图片中的所有文字完整、逐字地转录出来, 保留原有的行顺序与字段对应关系(如"字段名: 值")。
            要求:
            1. 不要总结、不要翻译、不要解释、不要添加图片中没有的内容;
            2. 模糊无法辨认的字用 □ 代替, 不要猜测;
            3. 表格按"列1 | 列2 | 列3"的格式逐行输出。
            """;

    private final ChatModel vlm;
    private final String unavailableReason;

    public FormFillImageReader(ObservedChatModelFactory factory,
                               @Value("${lion.rag.vlm.enabled:true}") boolean enabled,
                               @Value("${lion.rag.vlm.model:qwen3-vl-plus}") String model,
                               @Value("${lion.rag.vlm.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}") String baseUrl,
                               @Value("${lion.rag.vlm.api-key:}") String apiKey,
                               @Value("${lion.rag.vlm.timeout-seconds:60}") int timeoutSeconds) {
        if (enabled && apiKey != null && !apiKey.isBlank()) {
            this.vlm = factory.create(new ObservedChatModelFactory.ModelSpec(
                    baseUrl, apiKey, model, Duration.ofSeconds(timeoutSeconds), 1, false, false));
            this.unavailableReason = null;
            log.info("[智能填表] 图片识别已就绪, 模型: {}", model);
        } else {
            this.vlm = null;
            this.unavailableReason = "未配置视觉模型(lion.rag.vlm.api-key / QWEN_API_KEY), 暂不支持图片素材";
            log.info("[智能填表] {}", unavailableReason);
        }
    }

    public boolean available() {
        return vlm != null;
    }

    /**
     * 图片转文本。
     *
     * @param base64 不含 data: 前缀的 base64
     * @param mime   MIME 类型
     * @param bizId  审计用业务标识
     */
    public String read(String base64, String mime, String bizId, Long userId) {
        if (vlm == null) {
            throw new BusinessException(unavailableReason);
        }
        if (base64 == null || base64.isBlank()) {
            throw new BusinessException("图片内容为空");
        }
        byte[] data;
        try {
            data = Base64.getDecoder().decode(base64.replaceAll("^data:[^;]+;base64,", ""));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("图片 base64 解析失败, 请重新上传");
        }
        if (data.length > MAX_BYTES) {
            throw new BusinessException("图片过大(超过 8MB), 请压缩后重试");
        }
        String b64 = Base64.getEncoder().encodeToString(data);
        String text = ObservedChatModelFactory.callAudited(bizId, userId, () -> vlm.chat(
                        ChatRequest.builder()
                                .messages(List.of(UserMessage.from(
                                        TextContent.from(TRANSCRIBE_PROMPT),
                                        ImageContent.from(b64, mime == null || mime.isBlank() ? "image/png" : mime))))
                                .build())
                .aiMessage().text());
        if (text == null || text.isBlank()) {
            throw new BusinessException("图片中未识别到文字, 请换一张更清晰的图片或改用文本输入");
        }
        log.info("[智能填表] 图片转录完成, 字符数: {}", text.length());
        return text.trim();
    }
}
