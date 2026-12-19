package com.lion.agent.ops.tools;

import com.lion.agent.ops.config.OpsProperties;
import com.lion.agent.ops.service.OpsCommandService;
import com.lion.agent.ops.service.OpsHealthService;
import com.lion.agent.ops.service.OpsLogService;
import com.lion.agent.ops.service.OpsMetricsService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 运维助手工具集(只读, 真实数据)。
 * <p>
 * 方案 C: 服务状态来自真实 HTTP 健康探测, 指标来自 OSHI 采集本机真实值,
 * 告警基于真实指标阈值动态生成, 日志读取真实落地文件。所有数据均有真实来源,
 * 不再有写死的演示数据。升级到 Prometheus/ELK 时只需替换 service 层实现。
 */
@Component
public class OpsTools {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OpsProperties properties;
    private final OpsHealthService healthService;
    private final OpsMetricsService metricsService;
    private final OpsLogService logService;
    private final OpsCommandService commandService;

    public OpsTools(OpsProperties properties, OpsHealthService healthService,
                    OpsMetricsService metricsService, OpsLogService logService,
                    OpsCommandService commandService) {
        this.properties = properties;
        this.healthService = healthService;
        this.metricsService = metricsService;
        this.logService = logService;
        this.commandService = commandService;
    }

    @Tool("列出当前所有服务及其运行状态(运行中/异常/不可达)、所属系统和版本。当用户问'有哪些服务'、'服务状态'时调用")
    public String listServices() {
        List<OpsProperties.ServiceDef> services = properties.getServices();
        StringBuilder sb = new StringBuilder("当前服务清单(共 " + services.size() + " 个):\n");
        for (OpsProperties.ServiceDef svc : services) {
            Map<String, Object> h = healthService.probe(svc);
            sb.append("- ").append(svc.getName())
              .append(" [").append(svc.getSystem()).append("]")
              .append(" 状态:").append(h.get("status"))
              .append(" 版本:").append(svc.getVersion())
              .append(" (" + h.get("detail") + ")\n");
        }
        sb.append("探测时间: ").append(LocalDateTime.now().format(FMT));
        return sb.toString();
    }

    @Tool("查询本机真实性能指标(CPU、系统内存、JVM堆内存、线程、主机信息)。当用户问'指标怎么样'、'慢不慢'、'资源占用'、'健康吗'时调用")
    public String getServiceMetrics(@P("用户关心或服务名称, 如 lion-agent, 可为空") String serviceName) {
        Map<String, Object> m = metricsService.collect();
        StringBuilder sb = new StringBuilder("本机实时性能指标(采集自 ").append(m.get("host")).append("):\n");
        sb.append("- CPU使用率: ").append(m.get("cpuUsage")).append("% (").append(m.get("cpuCores")).append(" 核)\n");
        sb.append("- 系统内存: 已用 ").append(m.get("memUsedMB")).append("MB / 共 ").append(m.get("memTotalMB"))
          .append("MB (").append(m.get("memUsage")).append("%)\n");
        sb.append("- JVM堆内存: 已用 ").append(m.get("jvmHeapUsedMB")).append("MB / 最大 ").append(m.get("jvmHeapMaxMB"))
          .append("MB (").append(m.get("jvmHeapUsage")).append("%)\n");
        sb.append("- JVM线程数: ").append(m.get("jvmThreads")).append("\n");
        if (m.get("processName") != null) {
            sb.append("- 进程: ").append(m.get("processName")).append(" (PID ").append(m.get("pid")).append(")\n");
        }
        sb.append("- 操作系统: ").append(m.get("os")).append("\n");
        if (serviceName != null && !serviceName.isBlank()) {
            sb.append("注: 当前为方案C, 指标取自本机真实数据。查询的服务: ").append(serviceName).append("\n");
        }
        sb.append("采集时间: ").append(LocalDateTime.now().format(FMT));
        return sb.toString();
    }

    @Tool("读取应用真实日志文件最后若干行。当用户问'看看日志'、'有什么报错'、'最近日志'时调用")
    public String getServiceLogs() {
        return logService.tail(30);
    }

    @Tool("基于真实指标阈值与服务健康探测生成当前活跃告警(如CPU>80%、内存>85%、堆内存>90%、服务不可达)。当用户问'有哪些告警'、'现在有什么问题'时调用")
    public String getActiveAlerts() {
        StringBuilder sb = new StringBuilder();
        int count = 0;

        // 基于真实指标阈值
        Map<String, Object> m = metricsService.collect();
        double cpu = ((Number) m.get("cpuUsage")).doubleValue();
        double mem = ((Number) m.get("memUsage")).doubleValue();
        double heap = ((Number) m.get("jvmHeapUsage")).doubleValue();
        String now = LocalDateTime.now().format(FMT);

        if (cpu > 80) { sb.append("- [P2] CPU使用率 ").append(cpu).append("% 超过 80% 阈值 (").append(now).append(")\n"); count++; }
        if (mem > 85) { sb.append("- [P2] 系统内存使用率 ").append(mem).append("% 超过 85% 阈值 (").append(now).append(")\n"); count++; }
        if (heap > 90) { sb.append("- [P1] JVM堆内存使用率 ").append(heap).append("% 超过 90% 阈值 (").append(now).append(")\n"); count++; }

        // 基于真实健康探测
        for (OpsProperties.ServiceDef svc : properties.getServices()) {
            Map<String, Object> h = healthService.probe(svc);
            String status = String.valueOf(h.get("status"));
            if ("异常".equals(status) || "不可达".equals(status)) {
                sb.append("- [P1] 服务 ").append(svc.getName()).append(" 状态 ").append(status)
                  .append(": ").append(h.get("detail")).append(" (").append(now).append(")\n");
                count++;
            }
        }

        if (count == 0) {
            return "当前无活跃告警。所有监控项均低于阈值, 服务健康探测正常。\n检查时间: " + now;
        }
        return "当前活跃告警(共 " + count + " 条):\n" + sb;
    }

    @Tool("在用户本机执行一条【只读运维命令】并真实返回结果, 自动适配 Windows 和 Linux。"
            + "当用户要求'查端口/进程/网络/磁盘/系统信息'、'看容器/镜像/日志'、'查 K8s pod/节点'时调用。"
            + "系统命令: ipconfig, netstat -ano, tasklist, systeminfo, uname -a, df -h, free -m, ps aux, ss -lntp, ip addr, journalctl 等; "
            + "Docker: docker ps/images/logs/inspect/stats/top/port/network ls/volume ls/system df; "
            + "K8s: kubectl get/describe/logs/top/explain; Helm: helm list/status/history/show。"
            + "仅允许只读命令, 禁止 exec/rm/stop/run/delete/apply 等写操作, 不支持管道与重定向, 危险命令会被拒绝。"
            + "参数 command 是要执行的完整命令字符串。")
    public String executeCommand(@P("要执行的只读诊断命令, 如 'ipconfig /all'、'netstat -ano'、'df -h'、'ps aux'") String command) {
        return commandService.execute(command);
    }
}
