package com.lion.agent.formfill.constant;

/**
 * 智能填表常量。
 * <p>
 * 状态与素材类型会同时出现在数据库、接口返回和前端判断中, 必须收敛到一处,
 * 避免各层手写字符串导致「前端写 EXTRACTED、后端判 extracted」这类低级错误。
 */
public final class FormFillConst {

    private FormFillConst() {
    }

    // ====================== 素材类型 ======================

    /** 文本素材 */
    public static final String INPUT_TEXT = "TEXT";

    /** 图片素材(先经 VL 转录为文本再抽取) */
    public static final String INPUT_IMAGE = "IMAGE";

    // ====================== 任务状态 ======================

    /** 已创建, 模型调用进行中 */
    public static final String STATUS_PENDING = "PENDING";

    /** 抽取完成, 待人工确认 */
    public static final String STATUS_EXTRACTED = "EXTRACTED";

    /** 人工已确认, 结果已定稿 */
    public static final String STATUS_CONFIRMED = "CONFIRMED";

    /** 用户主动取消 */
    public static final String STATUS_CANCELLED = "CANCELLED";

    /** 抽取失败(模型异常/素材非法), 原因见 error_msg */
    public static final String STATUS_FAILED = "FAILED";

    // ====================== 字段级状态 ======================

    /** 有原文依据且格式校验通过, 可直接采信 */
    public static final String FIELD_AUTO = "AUTO";

    /** 抽到了但依据/格式/枚举存疑, 需人工确认 */
    public static final String FIELD_NEED_CONFIRM = "NEED_CONFIRM";

    /** 素材中未识别到该字段 */
    public static final String FIELD_EMPTY = "EMPTY";

    /** 抽到了但原文查无实据, 已丢弃(防幻觉) */
    public static final String FIELD_DROPPED = "DROPPED";

    /** 人工确认时被修改 */
    public static final String FIELD_MODIFIED = "MODIFIED";

    // ====================== 阈值 ======================

    /** 单次送入模型的最大字符数 */
    public static final int MAX_INPUT_CHARS = 8000;

    /** 单表单最大字段数 */
    public static final int MAX_TEMPLATE_FIELDS = 30;

    /** 列表页素材预览长度 */
    public static final int PREVIEW_CHARS = 80;

    /** 置信度: 有据可查且校验通过 */
    public static final double CONFIDENCE_AUTO = 0.95;

    /** 置信度: 枚举精确命中(枚举本身存在同义归一风险, 略低于普通字段) */
    public static final double CONFIDENCE_ENUM = 0.92;

    /** 置信度: 格式被纠正或依据缺失, 待人工确认 */
    public static final double CONFIDENCE_CONFIRM = 0.60;

    /** 置信度: 无依据(降级链路) */
    public static final double CONFIDENCE_NO_EVIDENCE = 0.55;

    /** 置信度: 人工确认后 */
    public static final double CONFIDENCE_MANUAL = 1.0;
}
