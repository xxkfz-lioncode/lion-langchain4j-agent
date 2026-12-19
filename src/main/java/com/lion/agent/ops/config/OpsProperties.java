package com.lion.agent.ops.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 运维助手配置: 监控的服务清单。
 * <p>
 * 服务不再写死在代码里, 改由 application.yml 的 ops.services 配置,
 * 生产环境可替换为注册中心(Nacos)/CMDB 拉取后注入同样的数据结构。
 */
@Component
@ConfigurationProperties(prefix = "ops")
public class OpsProperties {

    /** 被监控的服务列表 */
    private List<ServiceDef> services = new ArrayList<>();

    /** 本机日志文件路径(用于 getServiceLogs 读取真实日志), 为空则读取默认 logs 目录 */
    private String logFile = "logs/lion-agent.log";

    /** 命令执行工具配置(只读白名单) */
    private CommandConfig command = new CommandConfig();

    /** 命令工具配置: 只允许只读诊断命令, 防止执行危险操作 */
    public static class CommandConfig {
        /** 命令超时秒数 */
        private int timeoutSeconds = 10;
        /** 输出最大字符数(防止刷屏) */
        private int maxOutputChars = 12000;
        /** 额外允许的命令(在此追加自定义只读命令, 与内置白名单合并) */
        private java.util.Set<String> extraAllowedCommands = new java.util.HashSet<>();

        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public int getMaxOutputChars() { return maxOutputChars; }
        public void setMaxOutputChars(int maxOutputChars) { this.maxOutputChars = maxOutputChars; }
        public java.util.Set<String> getExtraAllowedCommands() { return extraAllowedCommands; }
        public void setExtraAllowedCommands(java.util.Set<String> extraAllowedCommands) { this.extraAllowedCommands = extraAllowedCommands; }
    }

    public static class ServiceDef {
        /** 服务名(唯一标识) */
        private String name;
        /** 所属系统描述 */
        private String system;
        /** 健康检查地址, 如 http://127.0.0.1:8080/actuator/health */
        private String healthUrl;
        /** 版本 */
        private String version;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getSystem() { return system; }
        public void setSystem(String system) { this.system = system; }
        public String getHealthUrl() { return healthUrl; }
        public void setHealthUrl(String healthUrl) { this.healthUrl = healthUrl; }
        public String getVersion() { return version; }
        public void setVersion(String version) { this.version = version; }
    }

    public List<ServiceDef> getServices() { return services; }
    public void setServices(List<ServiceDef> services) { this.services = services; }
    public String getLogFile() { return logFile; }
    public void setLogFile(String logFile) { this.logFile = logFile; }
    public CommandConfig getCommand() { return command; }
    public void setCommand(CommandConfig command) { this.command = command; }
}
