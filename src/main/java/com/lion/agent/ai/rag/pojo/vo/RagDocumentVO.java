package com.lion.agent.ai.rag.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG 知识库文档列表项(前端文件列表展示用)
 */
@Data
public class RagDocumentVO {

    /** 文档id(删除接口用) */
    private Long id;

    /** 文件名(带扩展名) */
    private String fileName;

    /** 文件大小(字节) */
    private Long fileSize;

    /** 文件类型(扩展名小写, 如 pdf/txt/md) */
    private String fileType;

    /** 上传文件保存路径(相对运行目录, 如 upload/1_demo.pdf) */
    private String filePath;

    /** 入库片段数(向量条数; 待解析文档为 0) */
    private Integer segmentCount;

    /** 解析状态: 0 待解析 / 1 已解析 / 2 解析中 / 3 解析失败 */
    private Integer status;

    /** 解析进度(0-100, 仅解析中有意义) */
    private Integer progress;

    /** 最近一次解析失败的错误原因(成功时为空) */
    private String errorMsg;

    /** 累计解析触发次数(含失败) */
    private Integer retryCount;

    /** 最近一次解析完成时间 */
    private LocalDateTime parseTime;

    /** 最近一次解析耗时(毫秒) */
    private Long parseDurationMs;

    /** 上传人(登录昵称) */
    private String uploadBy;

    /** 最近操作人(上传 / 触发解析) */
    private String updateBy;

    /** 最近更新时间(数据库自动维护) */
    private LocalDateTime updateTime;

    /** 存储方式: local / minio */
    private String storageType;

    /** 内容 SHA-256 摘要(前端详情展示短码即可) */
    private String fileHash;

    /** 当前版本号(首次上传=1, 同名覆盖更新递增) */
    private Integer versionNo;

    /** 所属知识库 id(0 = 默认知识库虚拟库) */
    private Long collectionId;

    /** 所属知识库名(列表填充; 0 → null 前端显示「默认知识库」) */
    private String collectionName;

    /** 仅上传接口返回: 本次是否为同名覆盖更新 */
    private Boolean overwritten;

    /** 仅上传接口返回: 覆盖时刚归档的旧版本号 */
    private Integer archivedVersionNo;

    /** 切分方式编码(见 SplitterType, 如 recursive/paragraph/regex) */
    private String splitterType;

    /** 切分块大小(字符) */
    private Integer segmentSize;

    /** 相邻块重叠(字符) */
    private Integer overlapSize;

    /** 正则切分使用的正则(仅 regex 方式有值) */
    private String splitterPattern;

    /** 上传时间 */
    private LocalDateTime createTime;
}
