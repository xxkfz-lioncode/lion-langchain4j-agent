package com.lion.agent.ai.rag.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文档历史版本(同名文档改了内容后重新上传时, 被替换的旧版本归档)。
 * <p>
 * 只归档「原文副本 + 当时的元数据/切分参数」, 不保留旧向量 —— 向量库始终以主记录
 * 最新一次解析为准; 归档文件使用独立对象Key(带 vN 前缀), 避免新文件覆写同一 Key。
 */
@Data
@TableName("rag_document_version")
public class RagDocumentVersionEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属文档 id(rag_document.id, 覆盖更新沿用同一 id 保证引用/向量元数据稳定) */
    private Long docId;

    /** 版本号(被替换时的 rag_document.version_no, 从 1 起) */
    private Integer versionNo;

    /** 原始文件名 */
    private String fileName;

    /** 文件大小(字节) */
    private Long fileSize;

    /** 文件内容 SHA-256(hex) */
    private String fileHash;

    /** 归档副本对象Key */
    private String filePath;

    /** 归档副本存储方式: local / minio */
    private String storageType;

    /** 该版本解析出的片段数 */
    private Integer segmentCount;

    /** 该版本使用的切分方案(自动重新解析时沿用) */
    private String splitterType;
    private Integer segmentSize;
    private Integer overlapSize;
    private String splitterPattern;

    /** 该版本最近一次解析完成时间 */
    private LocalDateTime parseTime;

    /** 该版本上传人 */
    private String uploadBy;

    /** 归档操作人(触发覆盖更新的登录昵称) */
    private String archivedBy;

    /** 归档时间(= 覆盖更新时间) */
    private LocalDateTime archivedTime;

    /** 该版本原始上传时间(= 旧文档 create_time) */
    private LocalDateTime createTime;
}
