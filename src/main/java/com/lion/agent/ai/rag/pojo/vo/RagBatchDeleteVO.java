package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

import java.util.List;

/**
 * 批量删除结果: 逐个删除互不影响, 部分失败(如文档解析中)以明细返回, 不阻断其余文档
 */
@Data
public class RagBatchDeleteVO {

    /** 成功删除数 */
    private int success;

    /** 失败数 */
    private int fail;

    /** 失败明细(文档名 + 原因, 供前端逐条提示) */
    private List<Failure> failures;

    @Data
    public static class Failure {
        private Long id;
        private String fileName;
        private String message;
    }
}
