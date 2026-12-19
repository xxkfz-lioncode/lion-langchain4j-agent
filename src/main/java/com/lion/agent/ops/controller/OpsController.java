package com.lion.agent.ops.controller;

import com.lion.agent.ai.memory.UserChatMemoryProvider;
import com.lion.agent.ai.observability.LlmCallContext;
import com.lion.agent.common.R;
import com.lion.agent.common.util.ChatUtils;
import com.lion.agent.common.util.SseUtils;
import com.lion.agent.common.util.UserContextUtils;
import com.lion.agent.ops.assistant.OpsAssistant;
import com.lion.agent.ops.config.OpsProperties;
import com.lion.agent.ops.service.OpsHealthService;
import com.lion.agent.ops.service.OpsLogService;
import com.lion.agent.ops.service.OpsMetricsService;
import com.lion.agent.pojo.vo.ConversationVO;
import com.lion.agent.pojo.vo.MessageVO;
import com.lion.agent.service.ChatService;
import com.lion.agent.service.ConversationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 运维助手接口(需登录): 独立的运维对话, 与通用对话助手上下文隔离。
 * <p>
 * 会话模型(与通用对话一致, 用 biz_type=ops 隔离): 一个用户可建多个运维会话,
 * 每个会话对应 memoryId "ops:{userId}:{conversationId}", 消息落 chat_message 表,
 * 服务重启后历史可回放。旧版单会话 "ops:{userId}" 仅作兼容保留在 legacyMemoryId()。
 */
@Tag(name = "运维助手", description = "运维场景对话 / 真实服务状态 / 流式问答 / 会话历史 / 清空上下文(需登录)")
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private static final String STREAM_DONE = "[DONE]";

    private final OpsAssistant opsAssistant;
    private final OpsProperties properties;
    private final OpsHealthService healthService;
    private final OpsMetricsService metricsService;
    private final OpsLogService logService;
    private final ConversationService conversationService;
    private final ChatService chatService;

    public OpsController(OpsAssistant opsAssistant, UserChatMemoryProvider memoryProvider,
                         OpsProperties properties, OpsHealthService healthService,
                         OpsMetricsService metricsService, OpsLogService logService,
                         ConversationService conversationService, ChatService chatService) {
        this.opsAssistant = opsAssistant;
        this.properties = properties;
        this.healthService = healthService;
        this.metricsService = metricsService;
        this.logService = logService;
        this.conversationService = conversationService;
        this.chatService = chatService;
    }

    /** 运维会话 memoryId(按会话隔离, 形如 ops:{userId}:{conversationId}) */
    private String memoryId(Long userId, Long conversationId) {
        if (conversationId == null) {
            return ChatUtils.opsMemoryId(userId, 0L); // 兼容未传会话id的调用
        }
        return ChatUtils.opsMemoryId(userId, conversationId);
    }

    // ==================== 会话管理(biz_type=ops) ====================

    /** 当前用户的运维会话列表(按更新时间倒序) */
    @Operation(summary = "运维会话列表", description = "当前用户的运维会话, 按更新时间倒序")
    @GetMapping("/conversations")
    public R<List<ConversationVO>> conversations() {
        return R.ok(conversationService.list(UserContextUtils.currentUserId(), ChatUtils.BIZ_OPS));
    }

    /** 新建运维会话 */
    @Operation(summary = "新建运维会话", description = "默认标题\"新对话\"")
    @PostMapping("/conversations")
    public R<ConversationVO> createConversation() {
        return R.ok(conversationService.create(UserContextUtils.currentUserId(), ChatUtils.BIZ_OPS));
    }

    /** 删除运维会话(仅限本人、仅运维类型), 同时清理消息与记忆 */
    @Operation(summary = "删除运维会话", description = "同时清理 chat_message 记录与 LangChain4j 记忆")
    @DeleteMapping("/conversations/{id}")
    public R<Void> deleteConversation(@Parameter(description = "会话id", required = true) @PathVariable("id") Long conversationId) {
        Long userId = UserContextUtils.currentUserId();
        if (conversationService.delete(userId, conversationId, ChatUtils.BIZ_OPS)) {
            chatService.clear(ChatUtils.opsMemoryId(userId, conversationId));
        }
        return R.ok();
    }

    /** 某运维会话的历史消息(过滤系统提示, 供切换会话回放) */
    @Operation(summary = "运维会话历史消息", description = "过滤系统提示, 按先后顺序返回")
    @GetMapping("/messages")
    public R<List<MessageVO>> messages(@Parameter(description = "会话id", required = true) @RequestParam("conversationId") Long conversationId) {
        return R.ok(chatService.listMessages(ChatUtils.opsMemoryId(UserContextUtils.currentUserId(), conversationId)));
    }

    // ==================== 真实运维数据 ====================

    /** 真实服务状态列表(HTTP 探测配置的 health-url) */
    @Operation(summary = "真实服务状态列表", description = "对配置的每个服务健康地址发起真实探测")
    @GetMapping("/services")
    public R<List<Map<String, Object>>> services() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (OpsProperties.ServiceDef svc : properties.getServices()) {
            Map<String, Object> h = healthService.probe(svc);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", svc.getName());
            item.put("system", svc.getSystem());
            item.put("version", svc.getVersion());
            item.put("status", h.get("status"));
            item.put("detail", h.get("detail"));
            item.put("httpCode", h.get("httpCode"));
            list.add(item);
        }
        return R.ok(list);
    }

    /** 本机真实性能指标 */
    @Operation(summary = "本机真实性能指标", description = "OSHI + JVM 采集的真实数据")
    @GetMapping("/metrics")
    public R<Map<String, Object>> metrics() {
        return R.ok(metricsService.collect());
    }

    /** 日志查询(关键字 / 级别 / 行数 / 日期范围) */
    @Operation(summary = "日志查询", description = "按关键字、级别、日期范围过滤真实日志文件, 返回最近 N 行")
    @GetMapping("/logs")
    public R<Map<String, Object>> logs(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String level,
            @RequestParam(defaultValue = "200") int lines,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return R.ok(logService.query(keyword, level, lines, startDate, endDate));
    }

    // ==================== 问答 ====================

    /** 非流式运维问答(兼容保留) */
    @Operation(summary = "运维问答(阻塞式)")
    @GetMapping("/ask")
    public R<String> ask(
            @RequestParam @NotBlank String message,
            @RequestParam(required = false) Long conversationId) {
        Long userId = UserContextUtils.currentUserId();
        Long convId = ensureConversation(userId, conversationId);
        conversationService.renameIfDefault(convId, message);
        String mid = memoryId(userId, convId);
        // 开启 LLM 调用上下文: 让监听器拿到 bizId/userId 落 llm_call_log(追踪ID)
        LlmCallContext.begin(mid);
        try {
            return R.ok(opsAssistant.chat(mid, message.trim()));
        } finally {
            LlmCallContext.end(mid);
        }
    }

    /**
     * 运维问答(SSE 逐段推送)。
     * <p>
     * 走阻塞式 {@code opsAssistant.chat()} 而非 chatStream()。原因: 运维问答 100% 依赖
     * 工具调用(OSHI 采集/健康探测/执行命令), 而 DashScope OpenAI 兼容模式的流式接口在
     * function calling 场景下, 工具执行后的第二轮正文既不走 onPartialResponse, 也不在
     * 第一轮触发的 onCompleteResponse 里, 会导致客户端只收到"正在为您查询…"这类前导语
     * 后流就中断(卡在半句)。多种兜底方案实测均不可靠, 因此改用阻塞 chat 拿到完整回复
     * 后按段切分推送 —— 前端体验仍是逐段显示, 但内容完整、绝不卡住。
     * <p>
     * 事件格式: 每行 data: <段>, 结束 data: [DONE]。
     */
    @Operation(summary = "运维流式问答(SSE)", description = "text/event-stream, data: <段>, 结束 data: [DONE]")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestParam @NotBlank String message,
            @RequestParam(required = false) Long conversationId) {
        Long userId = UserContextUtils.currentUserId();
        Long convId = ensureConversation(userId, conversationId);
        String mid = memoryId(userId, convId);
        String text = message.trim();
        conversationService.renameIfDefault(convId, text);
        SseEmitter emitter = new SseEmitter(180_000L);
        CompletableFuture.runAsync(() -> {
            // 在异步线程内开启上下文(ThreadLocal 线程隔离): 让工具循环各轮模型调用
            // 都能拿到 bizId/userId 落 llm_call_log; 注册到活跃表供跨线程 rebind 接回
            LlmCallContext.begin(mid);
            try {
                // 阻塞等待期间前端会显示自带的 thinking-dots 动画, 无需后端推提示
                String reply = opsAssistant.chat(mid, text);
                if (reply == null || reply.isEmpty()) {
                    reply = "（未收到模型回复，请重试或检查后端日志）";
                }
                // 拿到完整回复后按段切分推送, 前端逐段追加渲染
                for (String chunk : splitForStream(reply)) {
                    SseUtils.send(emitter, chunk);
                    Thread.sleep(12); // 轻微间隔, 让前端有逐段渲染效果
                }
                SseUtils.send(emitter, STREAM_DONE);
                emitter.complete();
            } catch (Exception e) {
                try {
                    SseUtils.send(emitter, "请求失败：" + e.getMessage());
                    SseUtils.send(emitter, STREAM_DONE);
                } catch (Exception ignored) {
                    // 连接已断开
                }
                emitter.completeWithError(e);
            } finally {
                LlmCallContext.end(mid);
            }
        });
        return emitter;
    }

    /** 把完整回复切成适合流式展示的小段(按行, 长行再按长度切) */
    private java.util.List<String> splitForStream(String text) {
        java.util.List<String> chunks = new ArrayList<>();
        for (String line : text.split("(?<=\\n)")) {
            if (line.length() <= 24) {
                chunks.add(line);
            } else {
                for (int i = 0; i < line.length(); i += 24) {
                    chunks.add(line.substring(i, Math.min(i + 24, line.length())));
                }
            }
        }
        return chunks;
    }

    /** 清空指定运维会话上下文(不删除会话与历史记录) */
    @Operation(summary = "清空运维会话上下文", description = "仅清除 LangChain4j 记忆, 不删除会话与历史记录")
    @PostMapping("/clear")
    public R<Void> clear(@RequestParam(required = false) Long conversationId) {
        Long userId = UserContextUtils.currentUserId();
        chatService.clear(memoryId(userId, conversationId));
        return R.ok();
    }

    /** 会话为空时自动新建, 保证始终返回一个有效会话id */
    private Long ensureConversation(Long userId, Long conversationId) {
        if (conversationId == null) {
            return conversationService.create(userId, ChatUtils.BIZ_OPS).getId();
        }
        return conversationId;
    }
}
