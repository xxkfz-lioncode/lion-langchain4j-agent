package com.lion.agent.mcp.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** MCP 服务视图: headers 只出脱敏形态, 明文/密文永不回传前端 */
@Data
public class McpServiceVO {

    private Long id;
    private String name;
    private String code;
    private String category;
    private String provider;
    private String description;
    private String icon;
    private String iconColor;
    private String transport;
    private String url;
    private List<String> command;
    /** 脱敏后的请求头(前 **** + 后 4 位) */
    private Map<String, String> headers;
    private Map<String, String> env;
    private String protocolVersion;
    private Integer timeoutSeconds;
    private Integer enabled;
    /** untested / ok / fail */
    private String status;
    private String lastError;
    private Integer toolCount;
    private LocalDateTime lastTestTime;
    private Integer patrolEnabled;
    private Integer consecutiveFailures;
    private LocalDateTime lastPatrolTime;
    private String remark;
    private Long createBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 请求头脱敏: 空值返回空串, 过短全打码 */
    public static String mask(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String v = value.trim();
        return v.length() <= 4 ? "****" : "****" + v.substring(v.length() - 4);
    }
}