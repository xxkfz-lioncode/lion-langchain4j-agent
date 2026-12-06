package com.lion.agent.mcp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

/** MCP 服务注册/编辑请求: command/headers/env 用结构化对象, 由 Service 序列化落库 */
@Data
public class McpServiceDTO {

    @NotBlank(message = "服务名称不能为空")
    @Size(max = 64, message = "服务名称最长 64 字")
    private String name;

    @NotBlank(message = "服务编码不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9_-]{1,31}$", message = "编码需小写字母开头, 仅含小写字母/数字/_- 且长度 2~32")
    private String code;

    @NotBlank(message = "分类不能为空")
    private String category;

    private String provider;

    @Size(max = 500, message = "简介最长 500 字")
    private String description;

    private String icon;

    private String iconColor;

    /** http / stdio / websocket */
    @NotBlank(message = "传输方式不能为空")
    @Pattern(regexp = "http|stdio|websocket", message = "传输方式仅支持 http/stdio/websocket")
    private String transport;

    /** http/websocket 必填 */
    private String url;

    /** stdio 必填: 子进程命令(如 ["npx.cmd","-y","@modelcontextprotocol/server-filesystem","/path"]) */
    private List<String> command;

    /** 自定义请求头(可含 Authorization 等敏感值; 值以 **** 开头表示未修改, 保留原值) */
    private Map<String, String> headers;

    /** stdio 子进程环境变量 */
    private Map<String, String> env;

    private String protocolVersion;

    private Integer timeoutSeconds;

    private Integer enabled;

    /** 健康巡检开关(默认开) */
    private Integer patrolEnabled;

    @Size(max = 255, message = "备注最长 255 字")
    private String remark;
}