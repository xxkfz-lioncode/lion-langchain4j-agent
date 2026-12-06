package com.lion.agent.mcp.registry;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lion.agent.mcp.entity.McpServiceEntity;
import com.lion.agent.mcp.mapper.McpServiceMapper;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 动态 MCP 工具提供者: 让「页面注册/启停的 MCP 服务」无需重启、无需重建 AiServices 即刻接入对话。
 * <p>
 * 原理: AiServices 在每次对话调用 ToolProvider.provideTools(request) 取工具集 —— 本实现
 * 每次都从 DB 读当前启用服务、经 {@link McpClientRegistry} 拿到活客户端, 临时组装一个
 * {@link McpToolProvider} 返回。因此在页面上新增/停用服务后, 下一条消息立即生效(真正的
 * isDynamic() = true)。多个客户端并存时按各自 key(= 服务 code)自动给工具名加前缀消歧。
 * <p>
 * 兼容: yml 静态配置的单例 {@code McpClient}(老调试台/演示服务)若存在, 一并纳入;
 * 无任何可用服务时返回空工具集, 对话链路照常工作(仅无 MCP 工具)。
 * 单个服务连接失败只跳过该服务, 不影响其它服务与整体对话。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DynamicMcpToolProvider implements ToolProvider {

    private final McpClientRegistry registry;
    private final McpServiceMapper mapper;
    /** 旧 yml 单例客户端(可不存在, 用 ObjectProvider 优雅降级) */
    private final ObjectProvider<McpClient> legacyClient;

    @Override
    public boolean isDynamic() {
        return true;
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        List<McpClient> clients = new ArrayList<>();
        McpClient legacy = legacyClient.getIfAvailable();
        if (legacy != null) {
            clients.add(legacy);
        }
        List<McpServiceEntity> enabled = mapper.selectList(
                new LambdaQueryWrapper<McpServiceEntity>().eq(McpServiceEntity::getEnabled, 1));
        clients.addAll(registry.enabledClients(enabled));

        if (clients.isEmpty()) {
            return new ToolProviderResult(Map.of());
        }
        try {
            return McpToolProvider.builder()
                    .mcpClients(clients)
                    .failIfOneServerFails(false)
                    .build()
                    .provideTools(request);
        } catch (Exception ex) {
            log.warn("[MCP动态工具] 聚合工具失败, 本次对话降级为无 MCP 工具: {}", ex.getMessage());
            return new ToolProviderResult(Map.of());
        }
    }
}
