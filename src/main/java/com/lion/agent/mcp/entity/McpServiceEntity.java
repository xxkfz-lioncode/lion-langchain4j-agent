package com.lion.agent.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * MCP 服务注册(页面化维护任意外部 MCP, 运行时动态生效)。
 * 敏感字段: headers_cipher 为 AES 加密后的 JSON, 明文永不落库。
 */
@Data
@TableName("t_mcp_service")
public class McpServiceEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 展示名(唯一) */
    private String name;

    /** 服务编码(唯一, 小写字母/数字/_-; 同时作为 MCP 客户端 key, 用于多服务工具名消歧) */
    private String code;

    /** 分类(信息检索/内容生成/金融服务/开发工具/...) */
    private String category;

    /** 服务提供方(云市场/自建/第三方) */
    private String provider;

    /** 简介 */
    private String description;

    /** 图标(emoji 或图片 URL; 为空时前端取名称首字生成色块) */
    private String icon;

    /** 图标底色(如 #4f7cff) */
    private String iconColor;

    /** 传输方式: http(Streamable HTTP, 兼容 SSE) / stdio / websocket */
    private String transport;

    /** http/websocket 的服务地址 */
    private String url;

    /** stdio 子进程命令(JSON 数组文本) */
    private String command;

    /** 自定义请求头(JSON, AES 加密后落库) */
    private String headersCipher;

    /** stdio 子进程环境变量(JSON 文本) */
    private String envJson;

    /** MCP 协议版本(为空用客户端默认) */
    private String protocolVersion;

    /** 连接/调用超时(秒) */
    private Integer timeoutSeconds;

    /** 1 启用 / 0 停用(停用即刻从对话工具集摘除) */
    private Integer enabled;

    /** 最近连通结果: untested / ok / fail(手动测试失败) / down(巡检失败) / persistent-down(连续失败≥阈值) */
    private String status;

    /** 最近失败原因 */
    private String lastError;

    /** 最近一次发现的工具数 */
    private Integer toolCount;

    /** 最近测试时间(手动) */
    private LocalDateTime lastTestTime;

    /** 健康巡检开关: 1 开 / 0 关(stdio 子进程型服务可关闭) */
    private Integer patrolEnabled;

    /** 巡检连续失败次数(巡检成功即清零) */
    private Integer consecutiveFailures;

    /** 最近巡检时间(系统定时, 与手动测试分轨) */
    private LocalDateTime lastPatrolTime;

    private String remark;

    private Long createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}