package com.lion.agent.ops.service;

import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.ThreadMXBean;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 本机真实指标采集(OSHI + JDK ManagementFactory, 零外部组件)。
 * <p>
 * 方案 C: 直接读取运行本应用的这台机器的真实系统指标与 JVM 进程指标。
 * 后续若要升级到 Prometheus, 只需把本类的方法内部改为查询时序库, 对外结构不变。
 */
@Service
public class OpsMetricsService {

    private final SystemInfo systemInfo = new SystemInfo();
    private final HardwareAbstractionLayer hal = systemInfo.getHardware();
    private final OperatingSystem os = systemInfo.getOperatingSystem();
    private final MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
    private final ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();

    /** 采集本机真实指标, 返回结构化数据(供工具层与接口层共用) */
    public Map<String, Object> collect() {
        Map<String, Object> m = new LinkedHashMap<>();

        // ---- CPU ----
        CentralProcessor processor = hal.getProcessor();
        double cpuLoad = processor.getSystemCpuLoad(500);
        if (cpuLoad < 0) cpuLoad = 0; // 首次调用可能返回 -1
        m.put("cpuUsage", pct(cpuLoad));
        m.put("cpuCores", processor.getLogicalProcessorCount());

        // ---- 系统内存 ----
        GlobalMemory memory = hal.getMemory();
        long memTotal = memory.getTotal();
        long memAvail = memory.getAvailable();
        m.put("memTotalMB", mb(memTotal));
        m.put("memUsedMB", mb(memTotal - memAvail));
        m.put("memUsage", pct(memTotal > 0 ? (double) (memTotal - memAvail) / memTotal : 0));

        // ---- JVM 进程内存(真实堆使用) ----
        long heapUsed = memoryBean.getHeapMemoryUsage().getUsed();
        long heapMax = memoryBean.getHeapMemoryUsage().getMax();
        m.put("jvmHeapUsedMB", mb(heapUsed));
        m.put("jvmHeapMaxMB", mb(heapMax));
        m.put("jvmHeapUsage", pct(heapMax > 0 ? (double) heapUsed / heapMax : 0));

        // ---- 线程 / 进程 ----
        m.put("jvmThreads", threadBean.getThreadCount());
        int pid = Math.toIntExact(ProcessHandle.current().pid());
        m.put("pid", pid);
        OSProcess process = os.getProcess(pid);
        if (process != null) {
            m.put("processName", process.getName());
            m.put("processUpTimeMin", process.getUpTime() / 1000 / 60);
        }

        // ---- 主机信息 ----
        m.put("host", os.getNetworkParams().getHostName());
        m.put("os", os.toString());
        return m;
    }

    private static long mb(long bytes) { return bytes / 1024 / 1024; }

    private static double pct(double ratio) {
        if (ratio < 0) ratio = 0;
        return Math.round(ratio * 1000) / 10.0; // 保留 1 位小数
    }
}
