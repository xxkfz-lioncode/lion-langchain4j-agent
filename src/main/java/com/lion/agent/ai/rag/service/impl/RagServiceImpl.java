package com.lion.agent.ai.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lion.agent.ai.rag.pojo.dto.RagUploadItem;
import com.lion.agent.ai.rag.pojo.vo.*;
import com.lion.agent.common.exception.BusinessException;

import com.lion.agent.ai.rag.pojo.entity.RagDocumentEntity;
import com.lion.agent.ai.rag.pojo.entity.RagDocumentVersionEntity;
import com.lion.agent.ai.rag.pojo.entity.RagImageEntity;
import com.lion.agent.ai.rag.pojo.entity.RagCollectionEntity;
import com.lion.agent.ai.rag.pojo.entity.RagSegmentEntity;
import com.lion.agent.ai.rag.mapper.RagCollectionMapper;
import com.lion.agent.ai.rag.mapper.RagDocumentMapper;
import com.lion.agent.ai.rag.mapper.RagDocumentVersionMapper;
import com.lion.agent.ai.rag.mapper.RagImageMapper;
import com.lion.agent.ai.rag.mapper.RagSegmentMapper;
import com.lion.agent.ai.rag.rerank.RagRerankProperties;
import com.lion.agent.ai.rag.rerank.RagReranker;
import com.lion.agent.ai.rag.search.HybridRetriever;
import com.lion.agent.ai.rag.search.RetrievedSegment;
import com.lion.agent.ai.rag.service.RagParseWorker;
import com.lion.agent.ai.rag.service.RagService;
import com.lion.agent.ai.rag.splitter.DocumentSplitterFactory;
import com.lion.agent.ai.rag.splitter.ResolvedSplitter;
import com.lion.agent.ai.rag.splitter.SplitterConfig;
import com.lion.agent.ai.rag.splitter.SplitterType;
import com.lion.agent.ai.rag.storage.FileStorage;
import com.lion.agent.ai.rag.util.RagUtils;
import com.lion.agent.pojo.entity.User;
import com.lion.agent.service.UserService;
import cn.dev33.satoken.stp.StpUtil;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.HashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * RAG 知识库服务实现
 * <p>
 * 链路(上传与解析解耦, 上传阶段零模型调用):
 * 1. 上传: 原始文件存入激活存储({@link FileStorage}, local/minio 由 lion.rag.storage-type 决定)
 *    + 落 rag_document(status=待解析, storage_type 随之记录), 不产生任何模型费用;
 * 2. 解析(用户显式触发): 按记录的 storage_type 从对应存储读取原始文件(PDF 用 ApachePdfBoxDocumentParser 流式解析)
 *    → 切分(支持多种方式, 见 {@link SplitterType}, 参数由 {@link SplitterConfig} 传入,
 *    经 {@link DocumentSplitterFactory} 校验后构建切分器, 默认递归 300/50)
 *    → 分批(≤10 条/批, DashScope text-embedding-v3 单请求上限)调 {@link EmbeddingModel#embedAll}
 *    → 写入向量库(避开 EmbeddingStoreIngestor 整篇一次性 embedAll 的 batch size 限制);
 *    已解析文档可重新解析(先清旧向量再按新配置重建);
 * 3. 问答: 直接检索向量库(带相似度分数)取 Top-N 片段(低于 minScore 过滤) → 拼入提示词 → 千问作答,
 *    片段随回答作为引用来源一并返回(文档名/匹配度/原文)。
 * <p>
 * 说明:
 * - 向量化模型 = DashScope text-embedding-v3(由 application.yml embedding-model 配置自动装配);
 * - 向量库 = MilvusEmbeddingStore(langchain4j-milvus-spring-boot-starter 自动装配, 需 Milvus 2.4+,
 *   见 application.yml 的 langchain4j.milvus.* 与 {@code rag/config/RagVectorStoreConfig});
 * - 入库采用"追加式": 多个文档向量共存, 每个片段携带 docId/fileName 元数据(随片段存入 Milvus 的
 *   metadata JSON 字段), 支持文档列表持久化(rag_document)与按文件删除(removeAll(Filter));
 * - 原始文件经 {@link FileStorage} 抽象存储: local(upload 目录, lion.rag.upload-dir)或
 *   MinIO(lion.minio.*), 对象Key记录在 rag_document.file_path, 存储方式记录在 storage_type,
 *   删除/解析/下载均按 storage_type 路由, 两种存储可共存(local 存量数据无需迁移即可继续解析)。
 */
@Slf4j
@Service
public class RagServiceImpl implements RagService {

    /** 引用来源摘要截断长度(超出部分以 … 结尾, 全文走 text 字段) */
    private static final int SNIPPET_MAX = 120;

    /** 向量片段元数据: 文档 id(即 rag_document.id, 删除/过滤用) */
    public static final String META_DOC_ID = "docId";
    /** 向量片段元数据: 文件名(展示/溯源用) */
    public static final String META_FILE_NAME = "fileName";
    /** 向量片段元数据: PDF 页码(引用溯源"第 N 页"展示用; txt/md 无页码) */
    public static final String META_PAGE = "page";
    /** 向量片段元数据: 元素类型(table/paragraph/list/text, 结构化解析产出) */
    public static final String META_ELEMENT_TYPE = "elementType";
    /** 向量片段元数据: 章节路径(如 "部署要求 > 2.1 服务器要求") */
    public static final String META_SECTION = "section";
    /** 向量片段元数据: 表格片段起始数据行号(1 起, 不含表头; 仅 table 类型有值) */
    public static final String META_ROW_START = "rowStart";
    /** 向量片段元数据: 表格片段结束数据行号 */
    public static final String META_ROW_END = "rowEnd";
    /** 向量片段元数据: 整张表的数据行总数(用于展示"第 1~40 行 / 共 1000 行") */
    public static final String META_ROW_TOTAL = "rowTotal";
    /** 向量片段元数据: 图片描述片段所属 rag_image 主键(引用展示缩略图/跳转图片资源页用) */
    public static final String META_IMAGE_ID = "imageId";

    private final ChatModel chatModel;
    /** 切分器工厂: 按请求参数(方式/块大小/重叠/正则)构建切分器, 支持前端自定义切分 */
    private final DocumentSplitterFactory splitterFactory;
    /** 向量库(重新解析清旧向量/删除文档清向量时直接操作; 问答检索走 HybridRetriever) */
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final RagDocumentMapper ragDocumentMapper;
    /** 知识库集合 Mapper: 文档归属校验 / 列表库名填充 / 问答范围限定 */
    private final RagCollectionMapper ragCollectionMapper;
    /** 全部存储实现(local + minio), 按各自 type() 索引; 存量文件按 rag_document.storage_type 路由 */
    private final Map<String, FileStorage> storages;
    /** 激活存储(lion.rag.storage-type): 新上传文件落这里 */
    private final FileStorage activeStorage;
    /** 异步解析执行器: 校验/置状态后把耗时任务交给它(独立线程池, 不占 HTTP 线程) */
    private final RagParseWorker parseWorker;
    /** 混合检索器: 向量 + BM25 双路召回 → RRF 融合(问答链路第一步) */
    private final HybridRetriever hybridRetriever;
    /** 精排器: DashScope gte-rerank 交叉编码器(问答链路第二步, 可降级) */
    private final RagReranker reranker;
    /** 精排配置(topN/minScore/enabled) */
    private final RagRerankProperties rerankProperties;
    /** 片段表 Mapper: 删除文档时同步清理(BM25 关键词路数据源) */
    private final RagSegmentMapper ragSegmentMapper;
    /** 图片表 Mapper: 删除文档时同步清理(提取图片留底) */
    private final RagImageMapper ragImageMapper;
    /** 用户服务: 上传/解析时取登录昵称作为操作人(仅展示用, 不参与鉴权) */
    private final UserService userService;
    /** 历史版本 Mapper: 同名覆盖更新时归档旧版本 */
    private final RagDocumentVersionMapper ragDocumentVersionMapper;
    /** JSON 序列化(导出 manifest.json / segments.json 用, Spring Boot 自动配置含 JavaTimeModule) */
    private final ObjectMapper objectMapper;

    public RagServiceImpl(ChatModel chatModel,
                          EmbeddingStore<TextSegment> embeddingStore,
                          DocumentSplitterFactory splitterFactory,
                          RagDocumentMapper ragDocumentMapper,
                          RagCollectionMapper ragCollectionMapper,
                          List<FileStorage> storageImpls,
                          RagParseWorker parseWorker,
                          HybridRetriever hybridRetriever,
                          RagReranker reranker,
                          RagRerankProperties rerankProperties,
                          RagSegmentMapper ragSegmentMapper,
                          RagImageMapper ragImageMapper,
                          UserService userService,
                          RagDocumentVersionMapper ragDocumentVersionMapper,
                          ObjectMapper objectMapper,
                          @Value("${lion.rag.storage-type:local}") String activeStorageType) {
        this.chatModel = chatModel;
        this.embeddingStore = embeddingStore;
        this.splitterFactory = splitterFactory;
        this.ragDocumentMapper = ragDocumentMapper;
        this.ragCollectionMapper = ragCollectionMapper;
        this.parseWorker = parseWorker;
        this.hybridRetriever = hybridRetriever;
        this.reranker = reranker;
        this.rerankProperties = rerankProperties;
        this.ragSegmentMapper = ragSegmentMapper;
        this.ragImageMapper = ragImageMapper;
        this.userService = userService;
        this.ragDocumentVersionMapper = ragDocumentVersionMapper;
        this.objectMapper = objectMapper;
        this.storages = storageImpls.stream()
                .collect(Collectors.toMap(FileStorage::type, Function.identity()));
        FileStorage active = storages.get(activeStorageType);
        if (active == null) {
            throw new IllegalArgumentException("未知的存储方式: " + activeStorageType + " (可选: " + storages.keySet() + ")");
        }
        this.activeStorage = active;
    }

    /** 按记录的 storage_type 取存储实现(空/未知回退激活存储, 兼容历史数据) */
    private FileStorage storageOf(RagDocumentEntity entity) {
        String type = entity.getStorageType();
        FileStorage storage = type == null ? null : storages.get(type);
        return storage != null ? storage : activeStorage;
    }

    /**
     * 重复文件检测: 按内容 SHA-256 精确比对, 与文件名无关(同名不同内容走覆盖, 不同名同内容拦)。
     */
    private RagDocumentEntity findDuplicate(String hash) {
        return ragDocumentMapper.selectOne(new LambdaQueryWrapper<RagDocumentEntity>()
                .eq(RagDocumentEntity::getFileHash, hash)
                .last("LIMIT 1"));
    }

    /** collectionId → 显示名(0/null = 默认知识库虚拟库; 库已删时兜底显示编号) */
    private String collectionNameOf(Long collectionId) {
        if (collectionId == null || collectionId == 0) {
            return "默认知识库";
        }
        RagCollectionEntity c = ragCollectionMapper.selectById(collectionId);
        return c != null ? c.getName() : "编号 " + collectionId;
    }

    /**
     * 同名覆盖更新: 内容已变更 → 旧版本归档 + 清旧向量 → 主记录沿用同一 docId 切到新版本
     * → 自动按上次切分方案重新解析(无需"删了重传", 引用/向量元数据里的 docId 保持稳定)。
     * <p>
     * 注意对象Key: FileStorage.save 用 "docId_文件名" 命名, 若新版本沿用同一 Key 会覆写旧字节,
     * 历史版本原文就没了。因此归档副本用 archive_vN_ 前缀、新主文件用 vN_ 前缀, 三者互不覆盖。
     */
    private RagDocumentVO overwriteExisting(RagDocumentEntity old, String fileName,
                                            String type, byte[] data, String hash) {
        Long docId = old.getId();
        if (old.getStatus() != null && old.getStatus() == 2) {
            throw new BusinessException("同名文档「" + fileName + "」正在解析中, 请等待完成后再上传新版本");
        }
        int oldVersion = old.getVersionNo() == null ? 1 : old.getVersionNo();
        int newVersion = oldVersion + 1;
        String operator = currentOperator();

        // 1. 归档旧版本: 复制原文到独立对象Key, 连同当时的元数据/切分参数落 rag_document_version
        byte[] oldData;
        try {
            oldData = storageOf(old).load(old.getFilePath());
        } catch (Exception e) {
            throw new BusinessException("旧版本原文读取失败, 无法覆盖更新: " + RagUtils.rootMessage(e));
        }
        String archiveKey = activeStorage.save(docId, "archive_v" + oldVersion + "_" + fileName, oldData);
        RagDocumentVersionEntity version = new RagDocumentVersionEntity();
        version.setDocId(docId);
        version.setVersionNo(oldVersion);
        version.setFileName(old.getFileName());
        version.setFileSize(old.getFileSize());
        version.setFileHash(old.getFileHash());
        version.setFilePath(archiveKey);
        version.setStorageType(activeStorage.type());
        version.setSegmentCount(old.getSegmentCount());
        version.setSplitterType(old.getSplitterType());
        version.setSegmentSize(old.getSegmentSize());
        version.setOverlapSize(old.getOverlapSize());
        version.setSplitterPattern(old.getSplitterPattern());
        version.setParseTime(old.getParseTime());
        version.setUploadBy(old.getUploadBy());
        version.setArchivedBy(operator);
        version.setArchivedTime(LocalDateTime.now());
        version.setCreateTime(old.getCreateTime());
        ragDocumentVersionMapper.insert(version);

        // 2. 清旧向量/片段/图片(与删除链路同语义, 但保留主记录)
        embeddingStore.removeAll(MetadataFilterBuilder.metadataKey(META_DOC_ID)
                .isEqualTo(String.valueOf(docId)));
        ragSegmentMapper.delete(new LambdaQueryWrapper<RagSegmentEntity>()
                .eq(RagSegmentEntity::getDocId, docId));
        List<RagImageEntity> images = ragImageMapper.selectList(
                new LambdaQueryWrapper<RagImageEntity>().eq(RagImageEntity::getDocId, docId));
        for (RagImageEntity img : images) {
            storageOf(old).delete(img.getObjectKey());
        }
        ragImageMapper.delete(new LambdaQueryWrapper<RagImageEntity>()
                .eq(RagImageEntity::getDocId, docId));

        // 3. 新文件写入独立对象Key + 主记录切换到新版本
        String newKey;
        try {
            newKey = activeStorage.save(docId, "v" + newVersion + "_" + fileName, data);
        } catch (Exception e) {
            throw new BusinessException("新版本文件保存失败(旧版本已归档): " + RagUtils.rootMessage(e));
        }
        RagDocumentEntity cur = new RagDocumentEntity();
        cur.setId(docId);
        cur.setFileName(fileName);
        cur.setFileSize((long) data.length);
        cur.setFileType(type);
        cur.setFileHash(hash);
        cur.setFilePath(newKey);
        cur.setStorageType(activeStorage.type());
        cur.setUploadBy(operator);
        cur.setUpdateBy(operator);
        cur.setVersionNo(newVersion);
        cur.setSegmentCount(0);
        cur.setStatus(0);
        cur.setProgress(0);
        cur.setErrorMsg("");
        ragDocumentMapper.updateById(cur);
        ragDocumentMapper.update(null, new LambdaUpdateWrapper<RagDocumentEntity>()
                .eq(RagDocumentEntity::getId, docId)
                .set(RagDocumentEntity::getParseTime, null)
                .set(RagDocumentEntity::getParseDurationMs, null));
        // 旧主文件对象不再被引用(归档副本已独立保留), 删掉避免存储垃圾
        storageOf(old).delete(old.getFilePath());

        // 4. 自动重新解析仅在旧版本解析过时触发(沿用上次切分方案完成向量替换);
        //    旧版本从未解析过 → 保持待解析, 由用户显式选择切分方式(不擅自花模型费用)
        boolean parsedBefore = old.getSplitterType() != null && !old.getSplitterType().isBlank();
        if (parsedBefore) {
            SplitterConfig cfg = SplitterConfig.of(old.getSplitterType(), old.getSegmentSize(),
                    old.getOverlapSize(), old.getSplitterPattern() == null || old.getSplitterPattern().isBlank()
                            ? null : old.getSplitterPattern());
            parseDocument(docId, cfg);
            log.info("文档[{}]覆盖更新: v{} 已归档, 当前 v{}, 沿用上次方案自动重新解析", fileName, oldVersion, newVersion);
        } else {
            log.info("文档[{}]覆盖更新: v{} 已归档, 当前 v{}, 旧版本未解析过, 保持待解析", fileName, oldVersion, newVersion);
        }

        RagDocumentVO vo = toVO(ragDocumentMapper.selectById(docId));
        vo.setOverwritten(true);
        vo.setArchivedVersionNo(oldVersion);
        return vo;
    }

    @Override
    public List<RagDocumentVersionVO> listVersions(Long docId) {
        if (docId == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        return ragDocumentVersionMapper.selectList(new LambdaQueryWrapper<RagDocumentVersionEntity>()
                        .eq(RagDocumentVersionEntity::getDocId, docId)
                        .orderByDesc(RagDocumentVersionEntity::getVersionNo))
                .stream().map(this::toVersionVO).toList();
    }

    @Override
    public RagFileVO downloadVersion(Long docId, Long versionId) {
        RagDocumentVersionEntity v = ragDocumentVersionMapper.selectById(versionId);
        if (v == null || docId == null || !docId.equals(v.getDocId())) {
            throw new BusinessException("历史版本不存在: " + versionId);
        }
        String type = v.getStorageType();
        FileStorage storage = type == null ? null : storages.get(type);
        byte[] data = (storage != null ? storage : activeStorage).load(v.getFilePath());
        RagFileVO vo = new RagFileVO();
        vo.setFileName("v" + v.getVersionNo() + "_" + v.getFileName());
        vo.setFileType(RagUtils.typeOf(v.getFileName()));
        vo.setData(data);
        return vo;
    }

    private RagDocumentVersionVO toVersionVO(RagDocumentVersionEntity v) {
        RagDocumentVersionVO vo = new RagDocumentVersionVO();
        vo.setId(v.getId());
        vo.setDocId(v.getDocId());
        vo.setVersionNo(v.getVersionNo());
        vo.setFileName(v.getFileName());
        vo.setFileSize(v.getFileSize());
        vo.setFileHash(v.getFileHash());
        vo.setSegmentCount(v.getSegmentCount());
        vo.setSplitterType(v.getSplitterType());
        vo.setSegmentSize(v.getSegmentSize());
        vo.setOverlapSize(v.getOverlapSize());
        vo.setSplitterPattern(v.getSplitterPattern());
        vo.setParseTime(v.getParseTime());
        vo.setUploadBy(v.getUploadBy());
        vo.setArchivedBy(v.getArchivedBy());
        vo.setArchivedTime(v.getArchivedTime());
        vo.setCreateTime(v.getCreateTime());
        return vo;
    }

    /** 字节内容 SHA-256 摘要(hex 小写) */
    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少 SHA-256 算法", e);
        }
    }

    /**
     * 当前操作人显示名: Sa-Token 登录态(loginId = 用户 id) → 昵称;
     * 查不到用户/非 HTTP 上下文时降级为 id 或 system, 不阻断业务(鉴权由 Sa-Token 拦截器负责)。
     */
    private String currentOperator() {
        try {
            long uid = StpUtil.getLoginIdAsLong();
            User user = userService.getById(uid);
            if (user == null) {
                return String.valueOf(uid);
            }
            return user.getNickname() != null && !user.getNickname().isBlank()
                    ? user.getNickname() : user.getUsername();
        } catch (Exception e) {
            return "system";
        }
    }

    @Override
    public RagDocumentVO uploadDocument(String fileName, long fileSize, byte[] data, Long collectionId) {
        if (fileName == null || fileName.isBlank()) {
            throw new BusinessException("文件名不能为空");
        }
        if (data == null || data.length == 0) {
            throw new BusinessException("文件内容为空");
        }
        String type = RagUtils.typeOf(fileName);
        // 准入校验必须用 isSupported() 白名单: typeOf 的 default 分支是 "txt",
        // 用它判断会把 json/图片/exe 等任意未知格式静默当纯文本入库(曾导致导出包内 manifest.json 混入)
        if (!RagUtils.isSupported(fileName)) {
            if ("unsupported".equals(type)) {
                throw new BusinessException("暂不支持 .doc / .ppt 老版二进制格式, 请另存为 .docx / .pptx 后上传");
            }
            throw new BusinessException("不支持的文件格式:「" + fileName
                    + "」, 仅支持 pdf/docx/xlsx/xls/pptx/md/txt");
        }
        // 目标库校验(0/null = 默认知识库虚拟库, 不查表)
        long targetCollectionId = normalizeCollectionId(collectionId);

        String hash = sha256Hex(data);
        // 1. 相同内容(不论文件名/不论库)禁止重复入库 —— 全局查重: 双份向量会让问答重复引用同一来源,
        //    且多花一次 embedding 费用; 报错带上已存在文档的归属库, 方便定位
        RagDocumentEntity dup = findDuplicate(hash);
        if (dup != null) {
            throw new BusinessException("文件内容已存在:「" + dup.getFileName() + "」(编号 " + dup.getId()
                    + ", 所属: " + collectionNameOf(dup.getCollectionId())
                    + "), 内容未变更无需重复上传");
        }

        // 2. 同名文档 + 内容已变更 → 覆盖更新(归档旧版本 → 清旧向量 → 自动重新解析)。
        //    仅匹配「目标库内」的同名: 库=文件夹语义, 不同库允许同名不同内容共存;
        //    覆盖时保持文档原有归属库不变(移动归属走 moveCollection 显式操作)
        RagDocumentEntity sameName = ragDocumentMapper.selectOne(new LambdaQueryWrapper<RagDocumentEntity>()
                .eq(RagDocumentEntity::getFileName, fileName)
                .eq(RagDocumentEntity::getCollectionId, targetCollectionId)
                .orderByDesc(RagDocumentEntity::getId)
                .last("LIMIT 1"));
        if (sameName != null) {
            return overwriteExisting(sameName, fileName, type, data, hash);
        }

        // 3. 新文档: 落 rag_document 元数据(状态=待解析, 片段数 0, 切分方式留空)
        RagDocumentEntity entity = new RagDocumentEntity();
        String operator = currentOperator();
        entity.setFileName(fileName);
        entity.setFileSize(fileSize);
        entity.setFileType(type);
        entity.setFileHash(hash);
        entity.setCollectionId(targetCollectionId);
        entity.setUploadBy(operator);
        entity.setUpdateBy(operator);
        entity.setVersionNo(1);
        entity.setSegmentCount(0);
        entity.setStatus(0);
        ragDocumentMapper.insert(entity);
        Long docId = entity.getId();

        try {
            // 2. 原始文件存入激活存储(local/minio 由 lion.rag.storage-type 决定)
            String objectKey = activeStorage.save(docId, fileName, data);
            entity.setFilePath(objectKey);
            entity.setStorageType(activeStorage.type());
            ragDocumentMapper.updateById(entity);
            log.info("文档[{}]已上传(仅保存, 待解析): id={}, 库={}, 存储={}, 对象={}",
                    fileName, docId, targetCollectionId, activeStorage.type(), objectKey);
            return toVO(entity);
        } catch (Exception e) {
            // 失败回滚: 删元数据记录 + 删已保存文件(此阶段无向量, 无需清理)
            ragDocumentMapper.deleteById(docId);
            throw new BusinessException("文件上传失败: " + RagUtils.rootMessage(e));
        }
    }

    @Override
    public RagBatchUploadVO batchUploadDocuments(List<RagUploadItem> items) {
        if (items == null || items.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }
        long startMs = System.currentTimeMillis();
        int workers = Math.min(items.size(), 8);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        List<RagBatchUploadVO.Item> successList = new ArrayList<>();
        List<RagBatchUploadVO.Failure> failures = new ArrayList<>();
        try {
            // 阶段1: 并行计算内容 SHA-256(纯 CPU, 大文件是上传阶段的主要开销)
            Map<RagUploadItem, String> hashes = new ConcurrentHashMap<>();
            pool.invokeAll(items.stream()
                    .map(i -> (Callable<Void>) () -> {
                        hashes.put(i, sha256Hex(i.data()));
                        return null;
                    })
                    .toList());

            // 阶段2: 批次内同内容去重 —— 并行上传会让应用层查重出现"都查不到对方"的窗口
            // (查重无唯一索引), 同批重复在此直接拦截; 跨请求的并发窗口依旧由 insert 时机保证
            List<RagUploadItem> deduped = new ArrayList<>();
            Map<String, RagUploadItem> seen = new LinkedHashMap<>();
            for (RagUploadItem item : items) {
                RagUploadItem prev = seen.putIfAbsent(hashes.get(item), item);
                if (prev != null) {
                    RagBatchUploadVO.Failure f = new RagBatchUploadVO.Failure();
                    f.setFileName(item.fileName());
                    f.setMessage("与本批次内「" + prev.fileName() + "」内容重复");
                    failures.add(f);
                } else {
                    deduped.add(item);
                }
            }

            // 阶段3: 按文件名分组上传 —— 不同名并行清理各自的新文档; 同名必须串行
            // (覆盖更新会清旧向量并触发自动解析, 并行会互相踩踏)
            Map<String, List<RagUploadItem>> groups = new LinkedHashMap<>();
            for (RagUploadItem item : deduped) {
                groups.computeIfAbsent(item.fileName(), k -> new ArrayList<>()).add(item);
            }
            List<Callable<GroupResult>> tasks = groups.values().stream()
                    .map(g -> (Callable<GroupResult>) () -> uploadGroup(g))
                    .toList();
            List<Future<GroupResult>> futures = pool.invokeAll(tasks);
            for (Future<GroupResult> future : futures) {
                GroupResult r = future.get(); // invokeAll 返回时任务已全部结束, 此处不阻塞
                successList.addAll(r.items());
                failures.addAll(r.failures());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("批量上传被中断, 请重试");
        } catch (ExecutionException e) {
            // 任务内已全部捕获业务/IO 异常, 此处仅兜底(理论不可达)
            throw new BusinessException("批量上传异常: " + RagUtils.rootMessage(e));
        } finally {
            pool.shutdownNow();
        }
        RagBatchUploadVO vo = new RagBatchUploadVO();
        vo.setSuccess(successList.size());
        vo.setFail(failures.size());
        vo.setItems(successList);
        vo.setFailures(failures);
        log.info("批量上传完成: 请求 {} 个, 成功 {}, 失败 {}, 并发 {}, 耗时 {}ms",
                items.size(), successList.size(), failures.size(), workers, System.currentTimeMillis() - startMs);
        return vo;
    }

    /** 组(同名文件)内串行上传, 保持覆盖更新语义的顺序; 任务内不抛出, 结果全部转明细 */
    private GroupResult uploadGroup(List<RagUploadItem> group) {
        List<RagBatchUploadVO.Item> ok = new ArrayList<>();
        List<RagBatchUploadVO.Failure> bad = new ArrayList<>();
        for (RagUploadItem item : group) {
            try {
                RagDocumentVO doc = uploadDocument(item.fileName(), item.fileSize(), item.data(),
                        item.collectionId());
                RagBatchUploadVO.Item it = new RagBatchUploadVO.Item();
                it.setId(doc.getId());
                it.setFileName(doc.getFileName());
                it.setOverwritten(Boolean.TRUE.equals(doc.getOverwritten()));
                it.setArchivedVersionNo(doc.getArchivedVersionNo());
                ok.add(it);
            } catch (Exception e) {
                RagBatchUploadVO.Failure f = new RagBatchUploadVO.Failure();
                f.setFileName(item.fileName());
                f.setMessage(RagUtils.rootMessage(e));
                bad.add(f);
                log.warn("批量上传: 文件[{}]失败: {}", item.fileName(), f.getMessage());
            }
        }
        return new GroupResult(ok, bad);
    }

    /** 单组上传结果(并行任务合并回主结果用) */
    private record GroupResult(List<RagBatchUploadVO.Item> items, List<RagBatchUploadVO.Failure> failures) {
    }

    // ---------------- 压缩包上传(zip 自动展开) ----------------

    /** 压缩包本体上限(含无关文件的整包体积) */
    private static final long ARCHIVE_MAX_BYTES = 50L * 1024 * 1024;
    /** 压缩包内单文件上限(与普通上传白名单一致) */
    private static final long ARCHIVE_ENTRY_MAX_BYTES = 20L * 1024 * 1024;
    /** 解压后累计字节上限(zip 炸弹防护: 逐条目校验, 超限立即终止) */
    private static final long ARCHIVE_UNCOMPRESSED_MAX = 100L * 1024 * 1024;
    /** 压缩包内有效条目上限(超出引导分多包上传) */
    private static final int ARCHIVE_MAX_ENTRIES = 100;

    @Override
    public RagBatchUploadVO uploadArchive(String fileName, byte[] data, Long collectionId) {
        if (fileName == null || !fileName.toLowerCase().endsWith(".zip")) {
            throw new BusinessException("仅支持 .zip 压缩包(rar/7z 等请先解压后逐个上传)");
        }
        if (data == null || data.length == 0) {
            throw new BusinessException("压缩包内容为空");
        }
        if (data.length > ARCHIVE_MAX_BYTES) {
            throw new BusinessException("压缩包不能超过 50MB");
        }
        long targetCollectionId = normalizeCollectionId(collectionId);

        /*
         * 解压展开: 目录/隐藏文件/__MACOSX 元数据跳过; basename 重名只取首个(同名不同内容
         * 在批量上传里会触发覆盖更新, 展开阶段无法区分, 直接拦下更安全); 非白名单格式
         * (含嵌套 zip/rar/图片等)记失败明细, 不中断整包 —— 与批量上传的单文件失败语义一致
         */
        List<RagUploadItem> items = new ArrayList<>();
        List<RagBatchUploadVO.Failure> skips = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        long totalUncompressed = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(data), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String rawName = entry.getName();
                // 只取 basename 并做非法字符清洗(不按 entry 目录结构落库, 天然规避 Zip Slip 目录穿越)
                String baseName = FileStorage.sanitizeFileName(
                        rawName.substring(rawName.lastIndexOf('/') + 1));
                if (baseName.isBlank() || baseName.startsWith(".") || rawName.contains("__MACOSX")) {
                    continue;
                }
                int consumed = items.size() + skips.size();
                if (consumed >= ARCHIVE_MAX_ENTRIES) {
                    skips.add(failureOf(baseName, "压缩包内文件超过 " + ARCHIVE_MAX_ENTRIES + " 个, 已截断, 请分多包上传"));
                    break;
                }
                byte[] content = zis.readAllBytes(); // 读到当前 entry 结束
                totalUncompressed += content.length;
                if (totalUncompressed > ARCHIVE_UNCOMPRESSED_MAX) {
                    throw new BusinessException("压缩包解压后总大小超过 100MB, 请分多包上传");
                }
                if (content.length == 0) {
                    skips.add(failureOf(baseName, "文件内容为空"));
                    continue;
                }
                if (content.length > ARCHIVE_ENTRY_MAX_BYTES) {
                    skips.add(failureOf(baseName, "单文件超过 20MB"));
                    continue;
                }
                // 包内条目同样按白名单过滤(typeOf 的 default="txt" 会放行 json 等任意格式)
                if (!RagUtils.isSupported(baseName)) {
                    String reason = "unsupported".equals(RagUtils.typeOf(baseName))
                            ? "不支持 .doc/.ppt 老版二进制格式, 请另存为 .docx/.pptx"
                            : "不支持的格式(仅支持 pdf/docx/xlsx/xls/pptx/md/txt)";
                    skips.add(failureOf(baseName, reason));
                    continue;
                }
                if (!seenNames.add(baseName.toLowerCase())) {
                    skips.add(failureOf(baseName, "压缩包内文件名重复, 已跳过(仅保留首个)"));
                    continue;
                }
                items.add(new RagUploadItem(baseName, content.length, content, targetCollectionId));
            }
        } catch (IOException e) {
            throw new BusinessException("压缩包读取失败: " + RagUtils.rootMessage(e));
        }
        if (items.isEmpty()) {
            throw new BusinessException("压缩包内没有可导入的知识文档"
                    + (skips.isEmpty() ? "(包为空)" : ", " + skips.size() + " 个文件被跳过"));
        }
        // 展开结果走批量上传完整语义(内容查重/同名覆盖更新/失败明细), 跳过项并入失败明细
        RagBatchUploadVO vo = batchUploadDocuments(items);
        vo.setFail(vo.getFail() + skips.size());
        vo.getFailures().addAll(0, skips);
        log.info("压缩包[{}]展开上传完成: 展开 {} 个文件, 跳过 {}, 成功 {}, 失败 {}",
                fileName, items.size(), skips.size(), vo.getSuccess(), vo.getFail());
        return vo;
    }

    /** 构造失败明细项 */
    private RagBatchUploadVO.Failure failureOf(String fileName, String message) {
        RagBatchUploadVO.Failure f = new RagBatchUploadVO.Failure();
        f.setFileName(fileName);
        f.setMessage(message);
        return f;
    }

    // ---------------- 知识库整体导出(zip) ----------------

    /** 单库导出文档数上限: 流式打包虽不占内存, 但同步响应时间随文档数线性增长, 超限引导分库导出 */
    private static final int EXPORT_MAX_DOCS = 200;

    @Override
    public RagCollectionExportPreviewVO previewExport(Long collectionId) {
        long cid = normalizeCollectionId(collectionId);
        String libName = resolveExportLibName(cid);
        List<RagDocumentEntity> docs = listExportDocs(cid, libName);
        RagCollectionExportPreviewVO vo = new RagCollectionExportPreviewVO();
        vo.setLibName(libName);
        vo.setDocumentCount((long) docs.size());
        vo.setSegmentCount(docs.stream()
                .mapToLong(d -> d.getSegmentCount() == null ? 0 : d.getSegmentCount()).sum());
        vo.setTotalBytes(docs.stream()
                .mapToLong(d -> d.getFileSize() == null ? 0 : d.getFileSize()).sum());
        List<Long> docIds = docs.stream().map(RagDocumentEntity::getId).toList();
        vo.setVersionCount(docIds.isEmpty() ? 0 : ragDocumentVersionMapper.selectCount(
                new LambdaQueryWrapper<RagDocumentVersionEntity>()
                        .in(RagDocumentVersionEntity::getDocId, docIds)));
        return vo;
    }

    @Override
    public void exportCollection(Long collectionId, boolean includeVersions, OutputStream out) {
        long cid = normalizeCollectionId(collectionId);
        String libName = resolveExportLibName(cid);
        List<RagDocumentEntity> docs = listExportDocs(cid, libName);
        long startMs = System.currentTimeMillis();
        List<String> errors = new ArrayList<>();
        List<Long> docIds = docs.stream().map(RagDocumentEntity::getId).toList();
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            // 1. manifest.json —— 库信息 + 文档元数据(将来「导入」功能据此重建)
            RagCollectionEntity collection = cid == 0 ? null : ragCollectionMapper.selectById(cid);
            Map<String, Object> manifest = new LinkedHashMap<>();
            manifest.put("exportVersion", 1);
            manifest.put("exportTime", LocalDateTime.now().withNano(0).toString());
            manifest.put("collectionId", cid);
            manifest.put("collectionName", libName);
            if (collection != null) {
                manifest.put("description", collection.getDescription());
                manifest.put("splitterType", collection.getSplitterType());
                manifest.put("segmentSize", collection.getSegmentSize());
                manifest.put("overlapSize", collection.getOverlapSize());
                manifest.put("splitterPattern", collection.getSplitterPattern());
            }
            manifest.put("documents", docs.stream().map(this::toExportDocMap).collect(Collectors.toList()));
            writeZipEntry(zip, "manifest.json", objectMapper.writeValueAsBytes(manifest));

            // 2. files/ —— 当前版本原文(按各文档记录的 storage_type 路由读取)
            for (RagDocumentEntity d : docs) {
                String entry = "files/" + d.getId() + "_"
                        + FileStorage.sanitizeFileName(d.getFileName());
                try {
                    writeZipEntry(zip, entry, storageOf(d).load(d.getFilePath()));
                } catch (Exception e) {
                    errors.add("files/" + entry + ": " + RagUtils.rootMessage(e));
                    log.warn("导出: 文档[{}]原文读取失败: {}", d.getId(), RagUtils.rootMessage(e));
                }
            }

            // 3. versions/ —— 归档历史版本原文(可选, 按版本记录的 storage_type 路由)
            if (includeVersions && !docIds.isEmpty()) {
                List<RagDocumentVersionEntity> versions = ragDocumentVersionMapper.selectList(
                        new LambdaQueryWrapper<RagDocumentVersionEntity>()
                                .in(RagDocumentVersionEntity::getDocId, docIds)
                                .orderByAsc(RagDocumentVersionEntity::getDocId)
                                .orderByAsc(RagDocumentVersionEntity::getVersionNo));
                for (RagDocumentVersionEntity v : versions) {
                    String entry = "versions/" + v.getDocId() + "/v" + v.getVersionNo() + "_"
                            + FileStorage.sanitizeFileName(v.getFileName());
                    try {
                        FileStorage storage = storages.getOrDefault(v.getStorageType(), activeStorage);
                        writeZipEntry(zip, entry, storage.load(v.getFilePath()));
                    } catch (Exception e) {
                        errors.add(entry + ": " + RagUtils.rootMessage(e));
                        log.warn("导出: 文档[{}]版本 v{} 读取失败: {}", v.getDocId(), v.getVersionNo(),
                                RagUtils.rootMessage(e));
                    }
                }
            }

            // 4. errors.txt —— 仅在有失败时写入, 单个对象缺失不毁掉整包
            if (!errors.isEmpty()) {
                writeZipEntry(zip, "errors.txt", String.join("\n", errors).getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new BusinessException("导出打包失败: " + RagUtils.rootMessage(e));
        }
        log.info("知识库[{}]导出完成: {} 个文档, 版本原文={}, 读取失败={}, 耗时 {}ms",
                libName, docs.size(), includeVersions, errors.size(),
                System.currentTimeMillis() - startMs);
    }

    /** 导出库名(0 = 默认知识库虚拟库; 其余必须存在) */
    private String resolveExportLibName(long cid) {
        if (cid == 0) {
            return "默认知识库";
        }
        RagCollectionEntity c = ragCollectionMapper.selectById(cid);
        if (c == null) {
            throw new BusinessException("知识库不存在: " + cid);
        }
        return c.getName();
    }

    /** 导出文档列表(全量不分页) + 空库/数量上限校验 */
    private List<RagDocumentEntity> listExportDocs(long cid, String libName) {
        List<RagDocumentEntity> docs = ragDocumentMapper.selectList(
                new LambdaQueryWrapper<RagDocumentEntity>()
                        .eq(RagDocumentEntity::getCollectionId, cid)
                        .orderByAsc(RagDocumentEntity::getId));
        if (docs.isEmpty()) {
            throw new BusinessException("知识库「" + libName + "」暂无文档, 无需导出");
        }
        if (docs.size() > EXPORT_MAX_DOCS) {
            throw new BusinessException("该库文档数(" + docs.size() + ")超过导出上限 " + EXPORT_MAX_DOCS
                    + ", 请分库导出");
        }
        return docs;
    }

    /** 文档元数据 → 导出用 Map(避免序列化内部字段) */
    private Map<String, Object> toExportDocMap(RagDocumentEntity d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("fileName", d.getFileName());
        m.put("fileSize", d.getFileSize());
        m.put("fileType", d.getFileType());
        m.put("fileHash", d.getFileHash());
        m.put("status", d.getStatus());
        m.put("versionNo", d.getVersionNo());
        m.put("segmentCount", d.getSegmentCount());
        m.put("splitterType", d.getSplitterType());
        m.put("segmentSize", d.getSegmentSize());
        m.put("overlapSize", d.getOverlapSize());
        m.put("splitterPattern", d.getSplitterPattern());
        m.put("storageType", d.getStorageType());
        m.put("uploadBy", d.getUploadBy());
        m.put("createTime", d.getCreateTime());
        m.put("parseTime", d.getParseTime());
        return m;
    }

    /** 写一个 zip 条目(UTF-8 文件名由 ZipOutputStream 构造参数保证) */
    private void writeZipEntry(ZipOutputStream zip, String entryName, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(entryName));
        zip.write(data);
        zip.closeEntry();
    }

    @Override
    public RagParseProgressVO parseDocument(Long id, SplitterConfig splitConfig) {
        if (id == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        RagDocumentEntity entity = ragDocumentMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("文档不存在: " + id);
        }
        if (entity.getFilePath() == null || entity.getFilePath().isBlank()) {
            throw new BusinessException("文档缺少已上传的原始文件, 请删除后重新上传");
        }
        if (entity.getStatus() != null && entity.getStatus() == 2) {
            throw new BusinessException("文档正在解析中, 请等待完成后再操作");
        }

        // 0. 先解析切分参数(非法参数直接报错, 不动库不动向量)
        ResolvedSplitter resolved = splitterFactory.resolve(splitConfig);

        // 1. 重新解析: 先清空该文档全部旧向量(失败可重试, 片段以最后成功的一次为准)
        boolean isReParse = entity.getStatus() != null && entity.getStatus() == 1;
        if (isReParse) {
            embeddingStore.removeAll(MetadataFilterBuilder.metadataKey(META_DOC_ID).isEqualTo(String.valueOf(id)));
            log.info("文档[{}]重新解析: 已清空旧向量 {} 个", entity.getFileName(), entity.getSegmentCount());
        }

        // 2. 置"解析中"并把切分方案持久化到记录上(异步任务据此重建切分器), 触发即返回
        entity.setStatus(2);
        entity.setProgress(0);
        entity.setErrorMsg("");
        entity.setRetryCount((entity.getRetryCount() == null ? 0 : entity.getRetryCount()) + 1);
        entity.setSplitterType(resolved.type().getCode());
        entity.setSegmentSize(resolved.segmentSize());
        entity.setOverlapSize(resolved.overlap());
        entity.setSplitterPattern(resolved.pattern() == null ? "" : resolved.pattern());
        entity.setUpdateBy(currentOperator());
        ragDocumentMapper.updateById(entity);
        // 重新解析期间清掉上次完成时间/耗时(MyBatis-Plus updateById 默认跳过 null 字段, 显式置空)
        ragDocumentMapper.update(null, new LambdaUpdateWrapper<RagDocumentEntity>()
                .eq(RagDocumentEntity::getId, id)
                .set(RagDocumentEntity::getParseTime, null)
                .set(RagDocumentEntity::getParseDurationMs, null));

        // 3. 交给独立线程池异步执行(读文件/切分/向量化为耗时任务, 不占 HTTP 线程)
        parseWorker.executeParse(id);
        log.info("文档[{}]解析任务已提交(异步执行)", entity.getFileName());
        return toProgressVO(entity);
    }

    /** 实体 → 列表 VO(字段一一对应) */
    private RagDocumentVO toVO(RagDocumentEntity e) {
        RagDocumentVO vo = new RagDocumentVO();
        vo.setId(e.getId());
        vo.setFileName(e.getFileName());
        vo.setFileSize(e.getFileSize());
        vo.setFileType(e.getFileType());
        vo.setFilePath(e.getFilePath());
        vo.setSegmentCount(e.getSegmentCount());
        vo.setStatus(e.getStatus());
        vo.setProgress(e.getProgress());
        vo.setErrorMsg(e.getErrorMsg());
        vo.setRetryCount(e.getRetryCount());
        vo.setParseTime(e.getParseTime());
        vo.setSplitterType(e.getSplitterType());
        vo.setSegmentSize(e.getSegmentSize());
        vo.setOverlapSize(e.getOverlapSize());
        vo.setSplitterPattern(e.getSplitterPattern());
        vo.setCreateTime(e.getCreateTime());
        vo.setParseDurationMs(e.getParseDurationMs());
        vo.setUploadBy(e.getUploadBy());
        vo.setUpdateBy(e.getUpdateBy());
        vo.setUpdateTime(e.getUpdateTime());
        vo.setStorageType(e.getStorageType());
        vo.setFileHash(e.getFileHash());
        vo.setVersionNo(e.getVersionNo());
        vo.setCollectionId(e.getCollectionId());
        return vo;
    }

    /** 归属规整: null → 0(默认知识库虚拟库); >0 必须存在, 否则明确报错 */
    private long normalizeCollectionId(Long collectionId) {
        if (collectionId == null || collectionId == 0) {
            return 0L;
        }
        if (ragCollectionMapper.selectById(collectionId) == null) {
            throw new BusinessException("目标知识库不存在: " + collectionId);
        }
        return collectionId;
    }

    @Override
    public int moveCollection(List<Long> ids, Long collectionId) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("文档 id 列表不能为空");
        }
        long target = normalizeCollectionId(collectionId);
        List<Long> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            throw new BusinessException("文档 id 列表不能为空");
        }
        if (distinct.size() > 100) {
            throw new BusinessException("单次最多移动 100 个文档");
        }
        // 仅改归属字段: 检索隔离走 docId 过滤, 移库即时生效, 向量/片段/版本零改动
        int moved = ragDocumentMapper.update(null, new LambdaUpdateWrapper<RagDocumentEntity>()
                .in(RagDocumentEntity::getId, distinct)
                .set(RagDocumentEntity::getCollectionId, target));
        log.info("批量移动文档到库[{}]: 请求 {} 个, 成功 {}", target, distinct.size(), moved);
        return moved;
    }

    /** 实体 → 解析进度 VO(触发接口返回值) */
    private RagParseProgressVO toProgressVO(RagDocumentEntity e) {
        RagParseProgressVO vo = new RagParseProgressVO();
        vo.setId(e.getId());
        vo.setFileName(e.getFileName());
        vo.setStatus(e.getStatus());
        vo.setProgress(e.getProgress());
        vo.setErrorMsg(e.getErrorMsg());
        vo.setRetryCount(e.getRetryCount());
        return vo;
    }

    @Override
    public RagDocumentPageVO listDocuments(long page, long size, Integer status, String fileType,
                                           Long collectionId, String startDate, String endDate, String keyword) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        // 参数规整: 空串/空白统一为 null(不筛选), 避免 like 条件拿到空值
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();
        String ft = fileType == null || fileType.isBlank()
                ? null : fileType.trim().toLowerCase(Locale.ROOT);
        // 库筛选: null = 全部库; 0 = 仅默认知识库(虚拟库); >0 = 指定库
        boolean filterByCollection = collectionId != null;

        LambdaQueryWrapper<RagDocumentEntity> wrapper = new LambdaQueryWrapper<RagDocumentEntity>()
                .like(kw != null, RagDocumentEntity::getFileName, kw)
                .eq(status != null, RagDocumentEntity::getStatus, status)
                .eq(ft != null, RagDocumentEntity::getFileType, ft)
                .eq(filterByCollection, RagDocumentEntity::getCollectionId, collectionId)
                .orderByAsc(RagDocumentEntity::getId);
        // 时间范围: 日期串 yyyy-MM-dd → [起日 00:00, 止日次日 00:00), 止日含当日
        LocalDate start = parseDate(startDate, "startDate");
        LocalDate end = parseDate(endDate, "endDate");
        if (start != null) {
            wrapper.ge(RagDocumentEntity::getCreateTime, start.atStartOfDay());
        }
        if (end != null) {
            wrapper.lt(RagDocumentEntity::getCreateTime, end.plusDays(1).atStartOfDay());
        }

        Page<RagDocumentEntity> result = ragDocumentMapper.selectPage(Page.of(safePage, safeSize), wrapper);
        Map<Long, String> names = collectionNames(result.getRecords().stream()
                .map(RagDocumentEntity::getCollectionId).toList());
        List<RagDocumentVO> records = new ArrayList<>(result.getRecords().size());
        for (RagDocumentEntity e : result.getRecords()) {
            RagDocumentVO vo = toVO(e);
            Long cid = e.getCollectionId();
            vo.setCollectionName(cid == null ? null : names.get(cid));
            records.add(vo);
        }

        RagDocumentPageVO vo = new RagDocumentPageVO();
        vo.setRecords(records);
        vo.setTotal(result.getTotal());
        vo.setPage(result.getCurrent());
        vo.setSize(result.getSize());
        // 顶栏「片段 N」是全库统计(不随筛选变化): rag_segment 一片一行, count 即总片段数
        vo.setSegmentTotal(ragSegmentMapper.selectCount(null));
        return vo;
    }

    /** 日期串解析(yyyy-MM-dd), 空/空白返回 null, 格式错误明确报错 */
    private LocalDate parseDate(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException(field + " 日期格式应为 yyyy-MM-dd");
        }
    }

    @Override
    public RagSegmentPageVO listSegments(Long docId, long page, long size, String keyword) {
        if (docId == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        RagDocumentEntity doc = ragDocumentMapper.selectById(docId);
        if (doc == null) {
            throw new BusinessException("文档不存在: " + docId);
        }
        // 参数修正: 页码至少 1, 每页条数限制在 1~100(防一把捞全量)
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);

        LambdaQueryWrapper<RagSegmentEntity> wrapper = new LambdaQueryWrapper<RagSegmentEntity>()
                .eq(RagSegmentEntity::getDocId, docId)
                .orderByAsc(RagSegmentEntity::getSeq);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(RagSegmentEntity::getContent, keyword.trim());
        }

        // 物理分页(分页插件), content 全量返回, 截断展示由前端 CSS 完成
        Page<RagSegmentEntity> result = ragSegmentMapper.selectPage(Page.of(safePage, safeSize), wrapper);
        List<RagDocSegmentVO> records = new ArrayList<>(result.getRecords().size());
        for (RagSegmentEntity s : result.getRecords()) {
            RagDocSegmentVO vo = new RagDocSegmentVO();
            vo.setId(s.getId());
            vo.setSeq(s.getSeq());
            vo.setPage(s.getPage());
            vo.setElementType(s.getElementType());
            vo.setSectionPath(s.getSectionPath());
            vo.setRowStart(s.getRowStart());
            vo.setRowEnd(s.getRowEnd());
            vo.setRowTotal(s.getRowTotal());
            vo.setCharCount(s.getContent() == null ? 0 : s.getContent().length());
            vo.setContent(s.getContent());
            records.add(vo);
        }

        RagSegmentPageVO vo = new RagSegmentPageVO();
        vo.setTotal(result.getTotal());
        vo.setPages(result.getPages());
        vo.setPage(result.getCurrent());
        vo.setSize(result.getSize());
        vo.setRecords(records);
        return vo;
    }

    @Override
    public RagImagePageVO listImages(Long docId, long page, long size, String keyword, boolean onlyNoCaption) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        // keyword.trim() 必须先算好: .like(condition, 列, 值) 的值参数是调用时求值,
        // 写成 keyword.trim() 会在 keyword 为 null 时先炸(条件短路也救不了)
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();
        LambdaQueryWrapper<RagImageEntity> wrapper = new LambdaQueryWrapper<RagImageEntity>()
                .eq(docId != null, RagImageEntity::getDocId, docId)
                .like(kw != null, RagImageEntity::getFileName, kw)
                .and(onlyNoCaption, w -> w.isNull(RagImageEntity::getCaption)
                        .or().eq(RagImageEntity::getCaption, ""))
                .orderByDesc(RagImageEntity::getId);
        Page<RagImageEntity> result = ragImageMapper.selectPage(Page.of(safePage, safeSize), wrapper);

        // 批量补文档名(每页最多 100 条, 一次 IN 查询, 避免逐行查库)
        Set<Long> docIds = result.getRecords().stream()
                .map(RagImageEntity::getDocId).collect(Collectors.toSet());
        Map<Long, String> docNames = docIds.isEmpty() ? Map.of()
                : ragDocumentMapper.selectBatchIds(docIds).stream()
                .collect(Collectors.toMap(RagDocumentEntity::getId,
                        d -> d.getFileName() == null ? "" : d.getFileName(), (a, b) -> a));

        List<RagImageVO> records = new ArrayList<>(result.getRecords().size());
        for (RagImageEntity img : result.getRecords()) {
            RagImageVO vo = new RagImageVO();
            vo.setId(img.getId());
            vo.setDocId(img.getDocId());
            vo.setDocName(docNames.get(img.getDocId()));
            vo.setFileName(img.getFileName());
            vo.setPage(img.getPage());
            vo.setMime(img.getMime());
            vo.setWidth(img.getWidth());
            vo.setHeight(img.getHeight());
            vo.setCaption(img.getCaption());
            vo.setObjectKey(img.getObjectKey());
            vo.setCreateTime(img.getCreateTime());
            records.add(vo);
        }

        RagImagePageVO vo = new RagImagePageVO();
        vo.setTotal(result.getTotal());
        vo.setPages(result.getPages());
        vo.setPage(result.getCurrent());
        vo.setSize(result.getSize());
        vo.setRecords(records);
        return vo;
    }

    @Override
    public RagFileVO downloadImage(Long id) {
        if (id == null) {
            throw new BusinessException("图片 id 不能为空");
        }
        RagImageEntity img = ragImageMapper.selectById(id);
        if (img == null) {
            throw new BusinessException("图片不存在: " + id);
        }
        // rag_image 未记 storage_type(历史数据可能跨存储切换), 在所有已注册实现中按对象Key 定位
        String key = img.getObjectKey();
        FileStorage storage = Stream.concat(storages.values().stream(), Stream.of(activeStorage))
                .filter(s -> s.exists(key))
                .findFirst()
                .orElseThrow(() -> new BusinessException("图片文件不存在(" + key + "), 可能已被清理"));
        RagFileVO vo = new RagFileVO();
        vo.setFileName(img.getFileName() == null ? "image.png" : img.getFileName());
        vo.setFileType(img.getMime() == null ? "image/png" : img.getMime());
        vo.setData(storage.load(key));
        return vo;
    }

    @Override
    public List<RagSplitterVO> listSplitters() {
        // 下拉框数据源由 SplitterType 枚举生成: 枚举新增一项, 前端无需改动即可展示
        List<RagSplitterVO> options = new ArrayList<>(SplitterType.values().length);
        for (SplitterType type : SplitterType.values()) {
            RagSplitterVO vo = new RagSplitterVO();
            vo.setCode(type.getCode());
            vo.setLabel(type.getLabel());
            vo.setShortLabel(type.getShortLabel());
            vo.setDescription(type.getDescription());
            vo.setDefaultSegmentSize(type.getDefaultSegmentSize());
            vo.setDefaultOverlap(type.getDefaultOverlap());
            vo.setPatternSupported(type.isPatternSupported());
            vo.setDefaultPattern(type.getDefaultPattern());
            vo.setPatternHint(type.getPatternHint());
            vo.setMinSegmentSize(DocumentSplitterFactory.MIN_SEGMENT_SIZE);
            vo.setMaxSegmentSize(DocumentSplitterFactory.MAX_SEGMENT_SIZE);
            options.add(vo);
        }
        return options;
    }

    @Override
    public void deleteDocument(Long id) {
        if (id == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        RagDocumentEntity entity = ragDocumentMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("文档不存在: " + id);
        }
        if (entity.getStatus() != null && entity.getStatus() == 2) {
            // 解析中的文档删除会导致异步任务回写失败/残留向量, 直接拒绝
            throw new BusinessException("文档正在解析中, 请等待解析完成后再删除");
        }
        // 1. 先删该文档的全部向量(按 docId 元数据过滤, Milvus metadata JSON 字段支撑)
        embeddingStore.removeAll(MetadataFilterBuilder.metadataKey(META_DOC_ID)
                .isEqualTo(String.valueOf(id)));

        // 2. 同步删除片段表记录(BM25 关键词路数据源, 与向量保持一致) + 提取的图片(行 + 存储对象)
        ragSegmentMapper.delete(new LambdaQueryWrapper<RagSegmentEntity>()
                .eq(RagSegmentEntity::getDocId, id));
        List<RagImageEntity> images = ragImageMapper.selectList(
                new LambdaQueryWrapper<RagImageEntity>().eq(RagImageEntity::getDocId, id));
        for (RagImageEntity img : images) {
            storageOf(entity).delete(img.getObjectKey());
        }
        ragImageMapper.delete(new LambdaQueryWrapper<RagImageEntity>()
                .eq(RagImageEntity::getDocId, id));

        // 3. 连带删除历史版本(归档副本文件 + 版本行), 避免删除主文档后留下孤儿版本
        List<RagDocumentVersionEntity> versions = ragDocumentVersionMapper.selectList(
                new LambdaQueryWrapper<RagDocumentVersionEntity>()
                        .eq(RagDocumentVersionEntity::getDocId, id));
        for (RagDocumentVersionEntity v : versions) {
            String type = v.getStorageType();
            FileStorage storage = type == null ? null : storages.get(type);
            (storage != null ? storage : activeStorage).delete(v.getFilePath());
        }
        if (!versions.isEmpty()) {
            ragDocumentVersionMapper.delete(new LambdaQueryWrapper<RagDocumentVersionEntity>()
                    .eq(RagDocumentVersionEntity::getDocId, id));
        }

        // 4. 再删元数据记录
        ragDocumentMapper.deleteById(id);
        // 5. 最后删原始文件(按记录的 storage_type 路由; 失败仅告警, 不阻断主流程)
        storageOf(entity).delete(entity.getFilePath());
        log.info("文档[{}]已删除(含 {} 个向量片段, 存储={}, 对象={})",
                entity.getFileName(), entity.getSegmentCount(), entity.getStorageType(), entity.getFilePath());
    }

    @Override
    public RagBatchDeleteVO batchDeleteDocuments(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("文档 id 列表不能为空");
        }
        List<Long> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            throw new BusinessException("文档 id 列表不能为空");
        }
        if (distinct.size() > 100) {
            throw new BusinessException("单次最多删除 100 个文档");
        }
        long startMs = System.currentTimeMillis();
        // 每个文档的清理互相独立(Milvus 向量 + rag_segment/rag_image/rag_document_version 三表 + 存储对象),
        // 属 IO 密集操作, 并行清理; 固定并发上限 8, 避免打满数据库连接池/Milvus 客户端
        int parallelism = Math.min(distinct.size(), 8);
        List<Callable<RagBatchDeleteVO.Failure>> tasks = distinct.stream()
                .map(id -> (Callable<RagBatchDeleteVO.Failure>) () -> deleteOneForBatch(id))
                .toList();
        int success = 0;
        List<RagBatchDeleteVO.Failure> failures = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(parallelism);
        try {
            List<Future<RagBatchDeleteVO.Failure>> futures = pool.invokeAll(tasks);
            for (Future<RagBatchDeleteVO.Failure> future : futures) {
                RagBatchDeleteVO.Failure f = future.get(); // invokeAll 返回时任务已全部结束, 此处不阻塞
                if (f == null) {
                    success++;
                } else {
                    failures.add(f);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("批量删除被中断, 请重试");
        } catch (ExecutionException e) {
            // 任务内已全部捕获业务/IO 异常, 此处仅兜底(理论不可达)
            throw new BusinessException("批量删除异常: " + RagUtils.rootMessage(e));
        } finally {
            pool.shutdownNow();
        }
        RagBatchDeleteVO result = new RagBatchDeleteVO();
        result.setSuccess(success);
        result.setFail(failures.size());
        result.setFailures(failures);
        log.info("批量删除完成: 请求 {} 个, 成功 {}, 失败 {}, 并发 {}, 耗时 {}ms",
                distinct.size(), success, failures.size(), parallelism, System.currentTimeMillis() - startMs);
        return result;
    }

    /**
     * 批量删除的单文档任务: 任务内不抛出(全部转成失败明细), 保证 invokeAll 逐个收集结果;
     * 返回 null = 删除成功, 返回 Failure = 失败明细(文档名 + 原因, 供前端展示)。
     */
    private RagBatchDeleteVO.Failure deleteOneForBatch(Long id) {
        RagDocumentEntity entity = ragDocumentMapper.selectById(id);
        RagBatchDeleteVO.Failure failure = new RagBatchDeleteVO.Failure();
        failure.setId(id);
        failure.setFileName(entity == null ? String.valueOf(id) : entity.getFileName());
        try {
            deleteDocument(id);
            return null;
        } catch (Exception e) {
            failure.setMessage(RagUtils.rootMessage(e));
            return failure;
        }
    }

    @Override
    public RagFileVO downloadDocument(Long id) {
        if (id == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        RagDocumentEntity entity = ragDocumentMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("文档不存在: " + id);
        }
        FileStorage storage = storageOf(entity);
        byte[] data = storage.load(entity.getFilePath());
        RagFileVO vo = new RagFileVO();
        vo.setFileName(entity.getFileName());
        vo.setFileType(entity.getFileType());
        vo.setData(data);
        return vo;
    }

    @Override
    public RagAnswerVO answer(String question, Long collectionId) {
        if (question == null || question.isBlank()) {
            throw new BusinessException("问题内容不能为空");
        }

        // 1. 检索范围限定: 指定库时解析为该库文档 id 列表(docId IN 过滤 —— 移库只改归属字段, 即时生效)
        List<Long> scopeDocIds = null;
        if (collectionId != null && collectionId != 0) {
            scopeDocIds = ragDocumentMapper.selectList(new LambdaQueryWrapper<RagDocumentEntity>()
                            .select(RagDocumentEntity::getId)
                            .eq(RagDocumentEntity::getCollectionId, collectionId))
                    .stream().map(RagDocumentEntity::getId).toList();
            if (scopeDocIds.isEmpty()) {
                RagAnswerVO empty = new RagAnswerVO();
                empty.setAnswer("该知识库暂无文档, 请先上传并解析知识文档后再提问。");
                empty.setSources(List.of());
                return empty;
            }
        }

        // 2. 混合检索: 向量路(语义) + BM25 路(字面) 双路召回 → RRF 融合(见 HybridRetriever)
        List<RetrievedSegment> fused = hybridRetriever.retrieve(question, scopeDocIds);
        if (fused.isEmpty()) {
            RagAnswerVO empty = new RagAnswerVO();
            empty.setAnswer("知识库中暂时没有与您的问题相关的资料, 请先导入知识文档, 或换个问法试试。");
            empty.setSources(List.of());
            return empty;
        }

        // 2. 精排: gte-rerank 交叉编码器对"问题+片段"逐对打分(生产 RAG 效果提升最大单点), 常开;
        //    失败/超时自动降级为融合排序(rerank 是增强项, 绝不做单点故障)
        List<RagReranker.RerankResult> ranked;
        try {
            ranked = reranker.rerank(question, fused);
        } catch (Exception e) {
            log.warn("Rerank 精排失败, 降级为融合排序: {}", RagUtils.rootMessage(e));
            ranked = fallbackRanked(fused);
        }

        // 3. 低相关剔除 + 取 Top-N(与拼进提示词的片段一一对应, 引用永远真实可查)
        List<RagReranker.RerankResult> top = ranked.stream()
                .filter(r -> r.relevance() >= rerankProperties.getMinScore())
                .limit(rerankProperties.getTopN())
                .toList();
        if (top.isEmpty()) {
            RagAnswerVO empty = new RagAnswerVO();
            empty.setAnswer("知识库中暂时没有与您的问题相关的资料, 请先导入知识文档, 或换个问法试试。");
            empty.setSources(List.of());
            return empty;
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < top.size(); i++) {
            context.append(i + 1).append(". ").append(top.get(i).segment().segment().text()).append('\n');
        }

        String systemText = "你是知识库问答助手。请仅依据下面提供的参考资料回答用户的问题; "
                + "若资料中找不到答案, 请如实说明知识库中没有相关信息, 不要编造。\n\n参考资料:\n" + context;
        var response = chatModel.chat(ChatRequest.builder()
                .messages(List.of(SystemMessage.from(systemText), UserMessage.from(question)))
                .build());

        RagAnswerVO vo = new RagAnswerVO();
        vo.setAnswer(response.aiMessage().text());
        // 引用来源标注所属库名: 命中文档 → 归属库 → 库名(展示用, 查不到为 null 前端省略)
        Map<Long, String> sourceCollectionNames = collectionNamesOfSourceDocs(top);
        vo.setSources(top.stream().map(r -> toSource(r, sourceCollectionNames)).toList());
        return vo;
    }

    /** 命中片段 docId → 所属库名映射(引用来源展示用) */
    private Map<Long, String> collectionNamesOfSourceDocs(List<RagReranker.RerankResult> top) {
        List<Long> docIds = new ArrayList<>();
        for (RagReranker.RerankResult r : top) {
            String docId = r.segment().segment().metadata().getString(META_DOC_ID);
            if (docId != null && !docId.isBlank()) {
                try {
                    docIds.add(Long.valueOf(docId));
                } catch (NumberFormatException ignored) {
                    // 元数据异常不阻断回答
                }
            }
        }
        if (docIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> docToCollection = new HashMap<>();
        for (RagDocumentEntity d : ragDocumentMapper.selectBatchIds(docIds)) {
            docToCollection.put(d.getId(), d.getCollectionId());
        }
        Map<Long, String> names = collectionNames(new ArrayList<>(docToCollection.values()));
        Map<Long, String> result = new HashMap<>();
        docToCollection.forEach((docId, cid) -> result.put(docId, cid == null ? null : names.get(cid)));
        return result;
    }

    /** 库 id 列表 → 库名映射(0/未知库无记录, 映射中无键) */
    private Map<Long, String> collectionNames(List<Long> collectionIds) {
        List<Long> distinct = collectionIds.stream()
                .filter(id -> id != null && id > 0).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> map = new HashMap<>();
        for (RagCollectionEntity c : ragCollectionMapper.selectBatchIds(distinct)) {
            map.put(c.getId(), c.getName());
        }
        return map;
    }

    /** 降级排序: 保持融合顺序, 用向量相似度当作展示分数(BM25-only 命中的片段无向量分为 null) */
    private List<RagReranker.RerankResult> fallbackRanked(List<RetrievedSegment> fused) {
        return fused.stream()
                .map(r -> new RagReranker.RerankResult(r, r.vectorScore() == null ? 0 : r.vectorScore()))
                .toList();
    }

    /**
     * 精排结果 → 引用来源 VO:
     * score = 精排相关性 × 100(降级时为向量相似度); vectorScore 保留向量召回分供对比;
     * 文档名/docId/页码来自片段元数据, 全文供详情展示, 摘要截断供列表展示
     */
    private RagSourceVO toSource(RagReranker.RerankResult result, Map<Long, String> collectionNames) {
        TextSegment segment = result.segment().segment();
        Metadata meta = segment.metadata();
        RagSourceVO vo = new RagSourceVO();
        String docId = meta.getString(META_DOC_ID);
        Long parsedDocId = docId == null || docId.isBlank() ? null : Long.valueOf(docId);
        vo.setDocId(parsedDocId);
        vo.setCollectionName(parsedDocId == null ? null : collectionNames.get(parsedDocId));
        vo.setFileName(meta.getString(META_FILE_NAME));
        vo.setElementType(meta.getString(META_ELEMENT_TYPE));
        String imageId = meta.getString(META_IMAGE_ID);
        vo.setImageId(imageId == null || imageId.isBlank() ? null : Long.valueOf(imageId));
        String page = meta.getString(META_PAGE);
        vo.setPage(page == null || page.isBlank() ? null : Integer.valueOf(page));
        vo.setScore((int) Math.round(result.relevance() * 100));
        Double vectorScore = result.segment().vectorScore();
        vo.setVectorScore(vectorScore == null ? null : (int) Math.round(vectorScore * 100));
        String text = segment.text();
        vo.setText(text);
        vo.setSnippet(RagUtils.snippet(text, SNIPPET_MAX));
        return vo;
    }

    @Override
    public long size() {
        return ragDocumentMapper.sumSegmentCount();
    }
}
