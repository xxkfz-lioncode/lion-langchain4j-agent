package com.lion.agent.formfill.pojo.dto;

import lombok.Data;

import java.util.Map;

/**
 * 人工确认入参: 用户逐字段修改后的最终值。
 * <p>
 * 只提交值, 不提交置信度/来源 —— 那些属于 AI 侧事实, 由服务端保留,
 * 人工修改只覆盖 confirmedValue。
 */
@Data
public class FormFillConfirmRequest {

    /** key = 字段标识, value = 用户确认后的值 */
    private Map<String, String> values;
}
