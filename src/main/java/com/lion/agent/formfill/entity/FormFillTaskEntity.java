package com.lion.agent.formfill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 智能填表-抽取任务(t_form_fill_task)。
 * <p>
 * 一次「投喂素材 → 抽取」对应一条任务:
 * <ul>
 *   <li>{@code inputText} 是真正送进模型的文本(图片素材为 VL 转录结果);</li>
 *   <li>{@code fieldJson} 是字段级明细(值/置信度/来源/状态), 保留 AI 侧事实;</li>
 *   <li>{@code resultJson} 是人工确认后的最终值, 两者分开存便于回溯「AI 原来抽成什么、人改成了什么」。</li>
 * </ul>
 */
@Data
@TableName("t_form_fill_task")
public class FormFillTaskEntity {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属用户 id(任务隔离与权限校验依据) */
    private Long userId;

    /** 模板主键: 使用内联字段定义时为空 */
    private Long templateId;

    /** 模板编码快照: 模板后续被改被删也不影响历史可读 */
    private String templateCode;

    /** 模板名称快照(内联字段定义时为「内联字段定义」) */
    private String templateName;

    /** 素材类型: TEXT / IMAGE */
    private String inputType;

    /** 送入模型的文本(图片为 VL 转录结果, 文本超长时已截断) */
    private String inputText;

    /** 任务状态: PENDING / EXTRACTED / CONFIRMED / CANCELLED / FAILED */
    private String status;

    /** 字段明细 JSON: [{key,label,type,value,confidence,source,status,message}] */
    private String fieldJson;

    /** 确认后的最终值 JSON: {fieldKey: value} */
    private String resultJson;

    /** 实际生效的结构化输出策略: JSON_SCHEMA / JSON_MODE / PROMPT_ONLY */
    private String strategy;

    /** 抽取耗时(毫秒) */
    private Integer costMs;

    /** Token 消耗: 同步链路拿不到最终值, 默认 0, 需精确成本请查 llm_call_log */
    private Integer tokenUsed;

    /** 失败原因: 仅 status=FAILED 时有值, 超长截断 */
    private String errorMsg;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间(状态流转时刷新) */
    private LocalDateTime updateTime;
}
