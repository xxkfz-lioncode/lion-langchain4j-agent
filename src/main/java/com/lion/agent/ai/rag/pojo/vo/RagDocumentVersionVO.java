package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文档历史版本列表项(版本历史抽屉用)
 */
@Data
public class RagDocumentVersionVO {

    private Long id;

    private Long docId;

    /** 版本号(从 1 起) */
    private Integer versionNo;

    private String fileName;

    private Long fileSize;

    /** 内容 SHA-256(前端展示短码, 完整值作 title) */
    private String fileHash;

    private Integer segmentCount;

    private String splitterType;
    private Integer segmentSize;
    private Integer overlapSize;
    private String splitterPattern;

    /** 该版本解析完成时间 */
    private LocalDateTime parseTime;

    /** 该版本上传人 */
    private String uploadBy;

    /** 归档操作人 */
    private String archivedBy;

    /** 归档时间(= 被替换时间) */
    private LocalDateTime archivedTime;

    /** 该版本原始上传时间 */
    private LocalDateTime createTime;
}
