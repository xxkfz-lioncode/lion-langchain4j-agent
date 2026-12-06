package com.lion.agent.mcp.registry;

import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONException;
import cn.hutool.json.JSONUtil;
import com.lion.agent.mcp.entity.McpServiceEntity;
import com.lion.agent.model.ModelKeyCipher;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;
import dev.langchain4j.mcp.client.transport.websocket.WebSocketMcpTransport;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * MCP 客户端注册表: 把「DB 里的一条服务配置」变成「一个活着的 McpClient」, 支持运行时增删。
 * <p>
 * 与旧 {@code McpClientConfig}(yml 单例、启动时握手、换服务要重启)互补:
 * <ul>
 *   <li>懒加载 —— 首次测试/查工具/对话需要时才握手, 启动不被外部服务拖慢;</li>
 *   <li>按 id 缓存 —— 编辑/停用/删除时 {@link #invalidate} 关闭旧连接, 下次按新配置重建;</li>
 *   <li>多传输 —— http(Streamable HTTP, 兼容 SSE 通道) / stdio / websocket;</li>
 *   <li>敏感头 —— headers 以 AES 密文落库, 构建客户端时才解密, 明文不出现在 VO/日志。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class McpClientRegistry {

    private final ModelKeyCipher cipher;

    /** serviceId -> 活的客户端句柄; 句柄内含 transport, 关闭时一并释放 */
    private final Map<Long, Handle> handles = new ConcurrentHashMap<>();

    private record Handle(McpClient client, McpTransport transport) {
    }

    /**
     * 取(或懒构建)某服务的客户端。调用方拿到的是共享实例, 不要自行 close。
     */
    public McpClient getOrCreate(McpServiceEntity e) {
        Handle h = handles.get(e.getId());
        if (h != null) {
            return h.client();
        }
        synchronized (handles) {
            h = handles.get(e.getId());
            if (h != null) {
                return h.client();
            }
            McpTransport transport = buildTransport(e);
            McpClient client = buildClient(e, transport);
            handles.put(e.getId(), new Handle(client, transport));
            log.info("[MCP注册表] 已连接服务: {}({}), transport={}", e.getName(), e.getCode(), e.getTransport());
            return client;
        }
    }

    /** 配置变更/停用/删除后关闭并移除, 下次自动按新配置重连 */
    public void invalidate(Long id) {
        Handle h = handles.remove(id);
        if (h != null) {
            closeQuietly(h);
            log.info("[MCP注册表] 已断开服务 id={}", id);
        }
    }

    /** 临时握手测试: 不进缓存, 用完即关; 返回工具列表与耗时, 异常向上抛由 Service 落状态 */
    public TestResult test(McpServiceEntity e) {
        return test(e, null);
    }

    /** 临时握手测试(可指定超时覆盖, 巡检探测用短超时): 不进缓存, 用完即关 */
    public TestResult test(McpServiceEntity e, Integer timeoutOverride) {
        long start = System.currentTimeMillis();
        McpTransport transport = buildTransport(e, timeoutOverride);
        McpClient client = null;
        try {
            client = buildClient(e, transport);
            List<Map<String, Object>> tools = describe(client.listTools());
            return new TestResult(tools.size(), tools, System.currentTimeMillis() - start);
        } finally {
            if (client != null) {
                closeQuietly(new Handle(client, transport));
            }
        }
    }

    // ==================== 健康巡检探测 ====================

    /** 巡检探测结果 */
    public record PingResult(Status status, String error) {
        public enum Status { OK, FAIL, NO_HANDLE }
    }

    /**
     * 对「已缓存」的客户端发 MCP 协议 ping(checkHealth), 不建新连接。
     * 无缓存连接返回 NO_HANDLE —— 该服务还没被使用过, 可达性由慢巡检的临时握手兜底。
     */
    public PingResult pingCached(Long id) {
        Handle h = handles.get(id);
        if (h == null) {
            return new PingResult(PingResult.Status.NO_HANDLE, null);
        }
        try {
            h.client().checkHealth();
            return new PingResult(PingResult.Status.OK, null);
        } catch (Exception ex) {
            return new PingResult(PingResult.Status.FAIL, rootMessage(ex));
        }
    }

    /** 巡检自愈: 断开疑似死亡的连接并按当前配置重建 */
    public McpClient rebuild(McpServiceEntity e) {
        invalidate(e.getId());
        return getOrCreate(e);
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }

    /** 已缓存客户端的工具列表(未连接则先连接) */
    public List<Map<String, Object>> listTools(McpServiceEntity e) {
        return describe(getOrCreate(e).listTools());
    }

    /** 直调某工具(详情抽屉「调试」用): arguments 为 JSON 字符串 */
    public String callTool(McpServiceEntity e, String toolName, String argumentsJson) {
        var request = dev.langchain4j.agent.tool.ToolExecutionRequest.builder()
                .id("mcp-debug-" + System.currentTimeMillis())
                .name(toolName)
                .arguments(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson)
                .build();
        return getOrCreate(e).executeTool(request).resultText();
    }

    /**
     * 当前全部「启用」服务的客户端, 供 {@link com.lion.agent.mcp.registry.DynamicMcpToolProvider} 每次对话动态聚合。
     * 单个服务连接失败只记 warn 并跳过, 绝不拖垮对话(生产可用性优先)。
     */
    public List<McpClient> enabledClients(List<McpServiceEntity> enabledServices) {
        List<McpClient> clients = new ArrayList<>();
        for (McpServiceEntity e : enabledServices) {
            try {
                clients.add(getOrCreate(e));
            } catch (Exception ex) {
                log.warn("[MCP注册表] 服务 {} 连接失败, 本次对话跳过: {}", e.getCode(), ex.getMessage());
            }
        }
        return clients;
    }

    @PreDestroy
    public void closeAll() {
        handles.values().forEach(this::closeQuietly);
        handles.clear();
        log.info("[MCP注册表] 已关闭全部 MCP 客户端");
    }

    // ==================== 构建 ====================

    private McpClient buildClient(McpServiceEntity e, McpTransport transport) {
        var builder = DefaultMcpClient.builder()
                .key(e.getCode())
                .transport(transport);
        if (StringUtils.hasText(e.getProtocolVersion())) {
            builder.protocolVersion(e.getProtocolVersion());
        }
        return builder.build();
    }

    private McpTransport buildTransport(McpServiceEntity e) {
        return buildTransport(e, null);
    }

    private McpTransport buildTransport(McpServiceEntity e, Integer timeoutOverride) {
        int timeout = timeoutOverride != null && timeoutOverride > 0
                ? timeoutOverride
                : (e.getTimeoutSeconds() == null || e.getTimeoutSeconds() <= 0
                        ? 60 : e.getTimeoutSeconds());
        Map<String, String> headers = decryptHeaders(e.getHeadersCipher());
        switch (e.getTransport() == null ? "" : e.getTransport()) {
            case "http" -> {
                requireUrl(e);
                return StreamableHttpMcpTransport.builder()
                        .url(e.getUrl())
                        .customHeaders(headers)
                        .timeout(Duration.ofSeconds(timeout))
                        .logRequests(false)
                        .logResponses(false)
                        .build();
            }
            case "websocket" -> {
                requireUrl(e);
                Supplier<Map<String, String>> supplier = () -> headers;
                return WebSocketMcpTransport.builder()
                        .url(e.getUrl())
                        .headersSupplier(supplier)
                        .timeout(Duration.ofSeconds(timeout))
                        .logRequests(false)
                        .logResponses(false)
                        .build();
            }
            case "stdio" -> {
                List<String> command = parseList(e.getCommand());
                if (command.isEmpty()) {
                    throw new IllegalArgumentException("stdio 传输必须配置启动命令(command)");
                }
                return new StdioMcpTransport.Builder()
                        .command(command)
                        .environment(parseMap(e.getEnvJson()))
                        .logEvents(false)
                        .build();
            }
            default -> throw new IllegalArgumentException("不支持的 MCP 传输方式: " + e.getTransport());
        }
    }

    private void requireUrl(McpServiceEntity e) {
        if (!StringUtils.hasText(e.getUrl())) {
            throw new IllegalArgumentException("http/websocket 传输必须配置服务地址(url)");
        }
    }

    // ==================== JSON / 加解密 ====================

    /** headers 明文(仅内部构建客户端使用, 不进 VO) */
    public Map<String, String> decryptHeaders(String cipherText) {
        if (!StringUtils.hasText(cipherText)) {
            return Map.of();
        }
        try {
            return JSONUtil.toBean(cipher.decrypt(cipherText),
                    new TypeReference<Map<String, String>>() {
                    }, false);
        } catch (Exception ex) {
            log.warn("[MCP注册表] 请求头解密失败(可能更换了密钥): {}", ex.getMessage());
            return Map.of();
        }
    }

    public String encryptHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        try {
            return cipher.encrypt(JSONUtil.toJsonStr(headers));
        } catch (Exception ex) {
            throw new IllegalStateException("MCP 请求头加密失败: " + ex.getMessage(), ex);
        }
    }

    public List<String> parseList(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return JSONUtil.toList(json, String.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("command 不是合法的 JSON 数组", ex);
        }
    }

    public Map<String, String> parseMap(String json) {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        try {
            return JSONUtil.toBean(json, new TypeReference<Map<String, String>>() {
            }, false);
        } catch (Exception ex) {
            throw new IllegalArgumentException("env 不是合法的 JSON 对象", ex);
        }
    }

    public String toJson(Object obj) {
        try {
            return JSONUtil.toJsonStr(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("MCP 配置序列化失败", ex);
        }
    }

    /** ToolSpecification -> 前端可展示的 Map(parameters 保留完整 JSON Schema) */
    private List<Map<String, Object>> describe(List<ToolSpecification> specs) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ToolSpecification spec : specs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", spec.name());
            m.put("description", spec.description());
            try {
                m.put("parameters", JSONUtil.parseObj(spec.toJson()).get("parameters"));
            } catch (JSONException ex) {
                m.put("parameters", spec.parameters().toString());
            }
            result.add(m);
        }
        return result;
    }

    private void closeQuietly(Handle h) {
        try {
            h.client().close();
        } catch (Exception ex) {
            log.warn("[MCP注册表] 关闭客户端异常: {}", ex.getMessage());
        }
    }

    /** 连通测试结果 */
    public record TestResult(int toolCount, List<Map<String, Object>> tools, long durationMs) {
    }
}
