package com.lion.agent.ops.controller;

import com.lion.agent.ai.memory.UserChatMemoryProvider;
import com.lion.agent.common.R;
import com.lion.agent.common.util.SseUtils;
import com.lion.agent.common.util.UserContextUtils;
import com.lion.agent.ops.assistant.OpsAssistant;
import com.lion.agent.ops.config.OpsProperties;
import com.lion.agent.ops.service.OpsHealthService;
import com.lion.agent.ops.service.OpsLogService;
import com.lion.agent.ops.service.OpsMetricsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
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
 * memoryId 使用 "ops:{userId}", 与通用助手 "chat:{userId}:{convId}" 隔离,
 * 复用同一套按 memoryId 持久化的会话记忆与 LLM 调用日志链路。
 */
@Tag(name = "运维助手", description = "运维场景对话 / 真实服务状态 / 流式问答 / 清空上下文(需登录)")
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private static final String STREAM_DONE = "[DONE]";

    private final OpsAssistant opsAssistant;
    private final UserChatMemoryProvider memoryProvider;
    private final OpsProperties properties;
    private final OpsHealthService healthService;
    private final OpsMetricsService metricsService;
    private final OpsLogService logService;

    public OpsController(OpsAssistant opsAssistant, UserChatMemoryProvider memoryProvider,
                         OpsProperties properties, OpsHealthService healthService,
                         OpsMetricsService metricsService, OpsLogService logService) {
        this.opsAssistant = opsAssistant;
        this.memoryProvider = memoryProvider;
        this.properties = properties;
        this.healthService = healthService;
        this.metricsService = metricsService;
        this.logService = logService;
    }

    /** 运维会话 memoryId(按用户隔离, 与通用助手前缀不同) */
    private String memoryId() {
        return "ops:" + UserContextUtils.currentUserId();
    }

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

    /** 非流式运维问答(兼容保留) */
    @Operation(summary = "运维问答(阻塞式)")
    @GetMapping("/ask")
    public R<String> ask(@RequestParam @NotBlank String message) {
        return R.ok(opsAssistant.chat(memoryId(), message.trim()));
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
    public SseEmitter stream(@RequestParam @NotBlank String message) {
        String mid = memoryId();
        String text = message.trim();
        SseEmitter emitter = new SseEmitter(180_000L);
        CompletableFuture.runAsync(() -> {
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

    /** 清空运维会话上下文 */
    @Operation(summary = "清空运维会话上下文")
    @PostMapping("/clear")
    public R<Void> clear() {
        memoryProvider.clear(memoryId());
        return R.ok();
    }
}
