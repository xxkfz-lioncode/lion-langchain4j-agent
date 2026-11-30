package com.lion.agent.ai.rag.service;

import com.lion.agent.ai.rag.pojo.dto.RagUploadItem;
import com.lion.agent.ai.rag.pojo.vo.*;
import com.lion.agent.ai.rag.splitter.SplitterConfig;

import java.io.OutputStream;
import java.util.List;

/**
 * RAG 知识库服务接口(基于 langchain4j 官方高层组件的文档问答)
 * <p>
 * 链路分两个阶段(上传与解析解耦, 上传零模型成本):
 * <ol>
 *   <li>上传: 仅保存原始文件 + 落 rag_document 元数据(status=待解析), 不调用任何模型;</li>
 *   <li>解析(用户显式触发, 异步): 校验后置"解析中"并立即返回, 由 RagParseWorker 独立线程池执行
 *       切分 → 分批(≤10 条/批, DashScope 单请求上限)向量化, 进度实时回写; 已解析文档可重新解析;</li>
 *   <li>问答: 直接检索向量库取 Top-N 相关片段(低于 minScore 过滤) → 拼入提示词 → 千问作答,
 *       片段随回答作为引用来源返回。</li>
 * </ol>
 * 实现: {@link com.lion.agent.ai.rag.service.impl.RagServiceImpl}。
 * 向量化模型 = DashScope text-embedding-v3; 向量库 = Milvus(MilvusEmbeddingStore, starter 自动装配)。
 */
public interface RagService {

    /**
     * 上传文档(仅保存, 不解析): 原始文件保存到 upload 目录(文件名加 docId 前缀防重名) →
     * 落 rag_document 元数据(status=待解析, 片段数 0, 切分方式留空)。
     * 切分方式在解析时由前端指定, 上传阶段零模型调用(不产生 embedding 费用)。
     * <p>
     * 同名文档再上传: 内容完全相同(SHA-256 一致)直接拒绝; 内容不同则走<b>覆盖更新</b> ——
     * 旧版本(原文副本 + 元数据)归档到 rag_document_version, 清空旧向量/片段/图片,
     * 新文件沿用同一 docId; 旧版已解析过则沿用其切分方案自动重新解析替换向量,
     * 未解析过则保持待解析(切分方式由用户显式选择)。
     *
     * @param fileName     原始文件名(带扩展名)
     * @param fileSize     文件大小(字节)
     * @param data         文件二进制内容
     * @param collectionId 所属库 id(0 = 默认知识库; null 按默认库处理; 库不存在时报错)
     * @return 新建的文档记录(状态=待解析)
     */
    RagDocumentVO uploadDocument(String fileName, long fileSize, byte[] data, Long collectionId);

    /**
     * 批量移动文档到指定库: 仅改归属字段, 向量/片段零改动(检索隔离走 docId 过滤, 移库即生效)。
     *
     * @param ids          文档 id 列表(去重, 单次上限 100)
     * @param collectionId 目标库 id(0 = 默认知识库)
     * @return 移动成功的文档数
     */
    int moveCollection(List<Long> ids, Long collectionId);

    /**
     * 批量上传(一次请求多文件): 逐个文件走 {@link #uploadDocument} 的完整语义
     * (查重/覆盖更新/版本归档), 串行处理 —— 同名覆盖会清旧向量并触发自动解析, 并行会产生竞争。
     * 单文件失败(格式不支持/内容重复/内容为空)不阻断其余, 以明细返回。
     */
    RagBatchUploadVO batchUploadDocuments(List<RagUploadItem> items);

    /**
     * 压缩包上传(zip 自动展开): 解压后按白名单展开为多文档, 走 {@link #batchUploadDocuments} 完整语义
     * (内容查重/同名覆盖更新)。目录/隐藏文件/__MACOSX 元数据跳过; 嵌套压缩包等非白名单格式记失败明细;
     * 单条目 ≤ 20MB, 解压累计 ≤ 100MB(zip 炸弹防护), 条目 ≤ 100。
     */
    RagBatchUploadVO uploadArchive(String fileName, byte[] data, Long collectionId);

    /**
     * 知识库导出预览(导出确认框数据源 + 前置校验): 校验库存在/非空(单库上限 200 文档),
     * 返回库名与文档/片段/版本统计、原文总体积。
     */
    RagCollectionExportPreviewVO previewExport(Long collectionId);

    /**
     * 知识库整体导出(zip 流式打包, 边写边下载不落临时盘):
     * <ul>
     *   <li>files/        — 库内全部文档当前版本原文(按存储类型路由读取)</li>
     *   <li>manifest.json — 库信息 + 文档元数据清单(将来「导入」功能的依据)</li>
     *   <li>versions/     — 归档历史版本原文(可选, includeVersions)</li>
     *   <li>errors.txt    — 单个文件读取失败明细(不中断整包)</li>
     * </ul>
     * 注意: 导出不含向量数据, 重新导入后需重新解析入库。
     */
    void exportCollection(Long collectionId, boolean includeVersions, OutputStream out);

    /**
     * 批量删除文档: 一次请求删多个, 内部逐个删除互不影响;
     * 部分失败(如文档解析中/不存在)以明细返回, 不阻断其余文档。
     *
     * @param ids 文档 id 列表(自动去重, 单次上限 100)
     */
    RagBatchDeleteVO batchDeleteDocuments(List<Long> ids);

    /**
     * 文档历史版本列表(版本历史抽屉): 按版本号倒序, 只含被覆盖归档的旧版本。
     *
     * @param docId 文档 id(rag_document 主键)
     */
    List<RagDocumentVersionVO> listVersions(Long docId);

    /**
     * 下载历史版本原文(走后端鉴权, 不暴露对象存储地址)
     *
     * @param docId     文档 id
     * @param versionId 版本记录 id
     */
    RagFileVO downloadVersion(Long docId, Long versionId);

    /**
     * 触发解析(异步): 校验 + 置"解析中"状态后立即返回, 切分/向量化由 {@code RagParseWorker}
     * 在独立线程池执行, 进度/结果/失败原因实时回写 rag_document(前端轮询文档列表可见)。
     * <p>
     * 对已解析文档再次调用即<b>重新解析</b>: 先按 docId 清空该文档全部旧向量, 再按新配置重建
     * (换切分策略无需删除文档重传)。解析失败时状态置为"失败"并落库错误原因, 可再次触发重试。
     *
     * @param id          文档 id(rag_document 主键)
     * @param splitConfig 切分方案(方式/块大小/重叠/正则, 字段可为空 = 用所选方式默认值; 传 null 用默认递归切分)
     * @return 触发后的进度快照(状态=解析中, progress=0)
     */
    RagParseProgressVO parseDocument(Long id, SplitterConfig splitConfig);

    /**
     * 可选的文档切分方式列表(前端下拉框数据源, 由 SplitterType 枚举生成, 含默认参数与正则提示)
     */
    List<RagSplitterVO> listSplitters();

    /**
     * 文档列表: 服务端分页 + 筛选(文件名关键字/状态/格式/上传时间范围), 按编号升序。
     *
     * @param page     页码, 从 1 起
     * @param size     每页条数, 1~100
     * @param status   状态筛选(0待解析/1已解析/2解析中/3失败), null 不筛
     * @param fileType 格式筛选(pdf/docx/pptx/xlsx/xls/md/txt), 空 不筛
     * @param collectionId 库筛选(0 = 仅默认知识库; null = 全部库)
     * @param startDate 上传时间起(yyyy-MM-dd, 含当日), 空 不筛
     * @param endDate   上传时间止(yyyy-MM-dd, 含当日), 空 不筛
     * @param keyword  文件名关键字, 空 不筛
     */
    RagDocumentPageVO listDocuments(long page, long size, Integer status, String fileType,
                                    Long collectionId, String startDate, String endDate, String keyword);

    /**
     * 文档片段明细(片段抽屉): 从 rag_segment 表按 seq 升序物理分页,
     * 支持按片段原文关键字模糊过滤(检查切分质量用)
     *
     * @param docId  文档 id(rag_document 主键)
     * @param page   页码(1 起)
     * @param size   每页条数(1~100, 超界自动修正)
     * @param keyword 片段内容关键字(可空 = 不过滤)
     * @return 分页片段明细
     */
    RagSegmentPageVO listSegments(Long docId, long page, long size, String keyword);

    /**
     * 文档图片分页(图片资源页): rag_image 表按 id 倒序物理分页, 支持按文档/文件名/描述状态过滤;
     * 每条补齐所属文档名(批量查, 避免 N+1)。
     *
     * @param docId        所属文档 id(可空 = 全部文档)
     * @param keyword      文件名关键字(可空)
     * @param onlyNoCaption 是否仅看未描述的图片(VLM 落地前基本全为 true 的结果)
     */
    RagImagePageVO listImages(Long docId, long page, long size, String keyword, boolean onlyNoCaption);

    /**
     * 读取图片字节(图片资源页预览/下载): 按对象Key 在已注册的存储实现中自动定位(local/minio 均兼容)
     */
    RagFileVO downloadImage(Long id);

    /**
     * 删除单个文档: 先删其全部向量(按 docId 元数据过滤), 再删元数据记录
     *
     * @param id 文档 id
     */
    void deleteDocument(Long id);

    /**
     * 下载文档原文(管理页"查看原文"用): 按 rag_document.storage_type 路由到对应存储读取
     *
     * @param id 文档 id
     * @return 文件内容 + 文件名/类型(控制层组装下载响应)
     */
    RagFileVO downloadDocument(Long id);

    /**
     * 知识库问答: ContentRetriever 检索相关片段 → 组装参考上下文 → 千问生成回答(阻塞式整段返回)
     *
     * @param question     用户问题
     * @param collectionId 检索范围限定库(null/0 = 全部库; 指定库时仅在该库文档的片段中检索)
     * @return 回答文本 + 引用来源列表(检索层注入, 含文档名/匹配度/片段原文/所属库名)
     */
    RagAnswerVO answer(String question, Long collectionId);

    /** 当前知识库总片段数(数据库中成功文档片段数之和) */
    long size();
}
