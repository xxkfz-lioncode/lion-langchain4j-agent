package com.lion.agent.mcp.patrol;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MCP 服务健康巡检配置(lion.mcp.patrol.*)。
 * <p>
 * 总开关关闭时 {@link McpHealthPatrolService} 整体不装配,
 * 服务状态仅由手动连通测试驱动, 行为完全回退到巡检功能之前。
 */
@Data
@Component
@ConfigurationProperties(prefix = "lion.mcp.patrol")
public class McpPatrolProperties {

    /** 总开关 */
    private boolean enabled = true;

    /** 快巡检间隔(秒): 对已建立的缓存连接发 MCP ping, 发现僵尸连接并自愈 */
    private long fastIntervalSeconds = 60;

    /** 慢巡检间隔(秒): 全量启用服务临时握手, 校验服务端可达性(含从未被连接过的服务) */
    private long slowIntervalSeconds = 300;

    /** 单轮探测并发(stdio 会拉起子进程, 不宜过大) */
    private int concurrency = 3;

    /** 连续失败 N 次 → persistent-down(持续异常) */
    private int failureThreshold = 3;

    /** 探测超时上限(秒): 健康检查的语义是快速判定, 不随业务超时放大 */
    private int probeTimeoutCapSeconds = 15;
}
