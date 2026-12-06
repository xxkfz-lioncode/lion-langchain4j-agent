package com.lion.agent.mcp.patrol;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lion.agent.mcp.entity.McpServiceEntity;
import com.lion.agent.mcp.mapper.McpServiceMapper;
import com.lion.agent.mcp.registry.McpClientRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * MCP 服务健康巡检: 双定时器 + 状态机 + 自动重连自愈。
 * <p>
 * 两级巡检策略(成本与覆盖面分层):
 * <ul>
 *   <li>快巡检 —— 对「已缓存」的客户端发 MCP 协议 ping(一条 JSON-RPC, 零 token 零工具调用),
 *       及时发现外部服务重启后的僵尸连接并原地重建自愈; 无缓存连接的服务直接跳过,
 *       不为没人用过的服务养连接;</li>
 *   <li>慢巡检 —— 对全部启用服务(含无缓存的)做临时握手 + listTools, 短超时、不进缓存,
 *       校验服务端真实可达性与工具数变化。</li>
 * </ul>
 * 状态机: ok →(失败) down →(连续 N 次失败) persistent-down →(巡检成功) ok。
 * 单服务故障绝不联动停用其他服务, 与对话聚合「单点失败不拖垮对话」原则一致。
 * <p>
 * 线程模型: {@code @Scheduled(fixedDelay)} 保证上一轮结束才开下一轮, 不会轮次堆积;
 * 探测跑在固定大小线程池上(并发可配)。状态落库只 UPDATE 健康列, 不碰配置列,
 * 与用户的编辑/启停操作天然无冲突。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "lion.mcp.patrol", name = "enabled", havingValue = "true", matchIfMissing = true)
public class McpHealthPatrolService {

    private final McpServiceMapper mapper;
    private final McpClientRegistry registry;
    private final McpPatrolProperties props;

    private ExecutorService probePool;

    @PostConstruct
    void initPool() {
        probePool = Executors.newFixedThreadPool(Math.max(1, props.getConcurrency()), r -> {
            Thread t = new Thread(r, "mcp-patrol");
            t.setDaemon(true);
            return t;
        });
        log.info("[MCP巡检] 已启动: 快巡检={}s, 慢巡检={}s, 并发={}, 失败阈值={}",
                props.getFastIntervalSeconds(), props.getSlowIntervalSeconds(),
                props.getConcurrency(), props.getFailureThreshold());
    }

    @PreDestroy
    void shutdownPool() {
        if (probePool != null) {
            probePool.shutdownNow();
        }
    }

    // ==================== 调度入口 ====================

    /** 快巡检: ping 已建立的缓存连接 */
    @Scheduled(fixedDelayString = "${lion.mcp.patrol.fast-interval-seconds:60}", timeUnit = TimeUnit.SECONDS)
    public void fastRound() {
        runRound(false);
    }

    /** 慢巡检: 全量启用服务临时握手 */
    @Scheduled(fixedDelayString = "${lion.mcp.patrol.slow-interval-seconds:300}", timeUnit = TimeUnit.SECONDS)
    public void slowRound() {
        runRound(true);
    }

    /** 手动「立即巡检」: 单服务同步探测, 与慢巡检同语义(全路径), 结果已落库 */
    public Map<String, Object> probeNow(McpServiceEntity e) {
        Outcome o = probe(e, true);
        if (o == null) { // 全路径探测不会跳过, 此分支仅作防御
            o = new Outcome("ok", 0, "");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", o.status());
        result.put("consecutiveFailures", o.failures());
        result.put("error", o.error() == null ? "" : o.error());
        result.put("lastPatrolTime", LocalDateTime.now());
        return result;
    }

    // ==================== 轮次与单服务探测 ====================

    private void runRound(boolean fullHandshake) {
        List<McpServiceEntity> targets = mapper.selectList(new LambdaQueryWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getEnabled, 1)
                .eq(McpServiceEntity::getPatrolEnabled, 1));
        if (targets.isEmpty()) {
            return;
        }
        log.info("[MCP巡检] {}开始: {} 个服务", fullHandshake ? "慢巡检" : "快巡检", targets.size());
        List<Callable<Outcome>> tasks = targets.stream()
                .map(e -> (Callable<Outcome>) () -> probe(e, fullHandshake))
                .toList();
        // 整体预算: 按并发折算 + 缓冲; 超时的任务被取消, 状态留给下一轮
        long budgetSec = Math.max(60, (long) targets.size() * props.getProbeTimeoutCapSeconds()
                / Math.max(1, props.getConcurrency()) + 30);
        try {
            probePool.invokeAll(tasks, budgetSec, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 单服务探测: ping 缓存连接 → 失败则重建自愈 → 仍失败落异常状态;
     * 无缓存且全量模式 → 临时握手补测。
     *
     * @return 探测结论; 快巡检遇到无缓存服务时返回 null(跳过)
     */
    private Outcome probe(McpServiceEntity e, boolean fullHandshake) {
        try {
            McpClientRegistry.PingResult r = registry.pingCached(e.getId());
            switch (r.status()) {
                case OK:
                    return markOk(e, null);
                case NO_HANDLE:
                    // fullHandshake: true 慢巡检  false 快巡检
                    if (!fullHandshake) {
                        return null; // 快巡检: 没人用过的服务不养连接
                    }
                    return tempProbe(e);
                default:
                    // 连接疑似死亡: 重建一次再 ping, 瞬断场景原地自愈
                    // (rebuild 返回的共享缓存客户端归注册表所有, 此处不接收不关闭)
                    log.warn("[MCP巡检] 服务 {}({}) 连接异常, 尝试重连: {}", e.getName(), e.getCode(), r.error());
                    registry.rebuild(e);
                    McpClientRegistry.PingResult r2 = registry.pingCached(e.getId());
                    if (r2.status() == McpClientRegistry.PingResult.Status.OK) {
                        log.info("[MCP巡检] 服务 {}({}) 重连自愈成功", e.getName(), e.getCode());
                        return markOk(e, null);
                    }
                    return markFail(e, r2.error());
            }
        } catch (Exception ex) {
            return markFail(e, rootMessage(ex));
        }
    }

    /** 无缓存连接的服务: 临时握手 + listTools, 短超时, 不触碰缓存(临时连接自关) */
    private Outcome tempProbe(McpServiceEntity e) {
        int businessTimeout = e.getTimeoutSeconds() == null || e.getTimeoutSeconds() <= 0
                ? 60 : e.getTimeoutSeconds();
        int timeout = Math.min(businessTimeout, props.getProbeTimeoutCapSeconds());
        try {
            McpClientRegistry.TestResult t = registry.test(e, timeout);
            log.info("[MCP巡检] 服务 {}({}) 慢巡检通过: {} 个工具, {}ms",
                    e.getName(), e.getCode(), t.toolCount(), t.durationMs());
            return markOk(e, t.toolCount());
        } catch (Exception ex) {
            log.warn("[MCP巡检] 服务 {}({}) 慢巡检失败: {}", e.getName(), e.getCode(), ex.getMessage());
            return markFail(e, rootMessage(ex));
        }
    }

    // ==================== 状态落库(只写健康列) ====================

    /** 落「正常」: 清失败计数; 此前是异常态时记录恢复事件 */
    private Outcome markOk(McpServiceEntity e, Integer toolCount) {
        String prev = e.getStatus();
        int tools = toolCount != null ? toolCount
                : (e.getToolCount() == null ? 0 : e.getToolCount());
        mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getId, e.getId())
                .set(McpServiceEntity::getStatus, "ok")
                .set(McpServiceEntity::getLastError, null)
                .set(McpServiceEntity::getToolCount, tools)
                .set(McpServiceEntity::getConsecutiveFailures, 0)
                .set(McpServiceEntity::getLastPatrolTime, LocalDateTime.now()));
        if (prev != null && !"ok".equals(prev)) {
            log.info("[MCP巡检] 服务 {}({}) 状态恢复正常(此前: {})", e.getName(), e.getCode(), prev);
        }
        return new Outcome("ok", 0, "");
    }

    /** 落「异常」: 计数累加, 达阈值升级为持续异常; 根因截 500 字符落库 */
    private Outcome markFail(McpServiceEntity e, String error) {
        int failures = (e.getConsecutiveFailures() == null ? 0 : e.getConsecutiveFailures()) + 1;
        boolean persistent = failures >= props.getFailureThreshold();
        String status = persistent ? "persistent-down" : "down";
        String msg = error == null ? "未知错误" : (error.length() > 500 ? error.substring(0, 500) : error);
        mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getId, e.getId())
                .set(McpServiceEntity::getStatus, status)
                .set(McpServiceEntity::getLastError, msg)
                .set(McpServiceEntity::getConsecutiveFailures, failures)
                .set(McpServiceEntity::getLastPatrolTime, LocalDateTime.now()));
        if (persistent) {
            log.error("[MCP巡检] 服务 {}({}) 连续失败 {} 次, 标记持续异常: {}",
                    e.getName(), e.getCode(), failures, msg);
        } else {
            log.warn("[MCP巡检] 服务 {}({}) 探测失败({}/{}): {}",
                    e.getName(), e.getCode(), failures, props.getFailureThreshold(), msg);
        }
        return new Outcome(status, failures, msg);
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }

    /** 单服务探测结论 */
    record Outcome(String status, int failures, String error) {
    }
}
