package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

import java.util.List;

/**
 * 批量上传结果: 逐个文件处理互不影响, 部分失败(格式不支持/内容重复等)以明细返回
 */
@Data
public class RagBatchUploadVO {

    /** 成功数 */
    private int success;

    /** 失败数 */
    private int fail;

    /** 成功明细(供前端区分"新增/覆盖更新") */
    private List<Item> items;

    /** 失败明细(文件名 + 原因) */
    private List<Failure> failures;

    @Data
    public static class Item {
        private Long id;
        private String fileName;
        /** 是否同名覆盖更新 */
        private Boolean overwritten;
        /** 覆盖时刚归档的旧版本号 */
        private Integer archivedVersionNo;
    }

    @Data
    public static class Failure {
        private String fileName;
        private String message;
    }
}
