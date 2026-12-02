package com.lion.agent.ai.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.lion.agent.ai.observability.ObservedChatModelFactory;
import com.lion.agent.ai.rag.mapper.RagImageMapper;
import com.lion.agent.ai.rag.mapper.RagSegmentMapper;
import com.lion.agent.ai.rag.pojo.entity.RagDocumentEntity;
import com.lion.agent.ai.rag.pojo.entity.RagImageEntity;
import com.lion.agent.ai.rag.pojo.entity.RagSegmentEntity;
import com.lion.agent.ai.rag.service.impl.RagServiceImpl;
import com.lion.agent.ai.rag.storage.FileStorage;
import com.lion.agent.ai.rag.util.RagUtils;
import com.lion.agent.common.exception.BusinessException;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 图片看图说话(VLM): 解析收尾后把 rag_image 中的图片字节发给视觉大模型(千问 VL, OpenAI 兼容协议)
 * 生成中文描述, 实现「图片可被检索」的闭环:
 * <ol>
 *   <li>描述回写 rag_image.caption —— 图片资源页从「待生成」变为描述文字;</li>
 *   <li>描述作为 elementType=image 的文本片段入向量(Milvus) + rag_segment(BM25 路),
 *       元数据带 docId/fileName/page/imageId —— 问答引用可标记「图片」来源。</li>
 * </ol>
 * 设计边界:
 * <ul>
 *   <li>enabled=false 或 api-key 为空时整个功能静默关闭, 维持旧「留底」语义;</li>
 *   <li>逐图兜底: 单图失败仅告警跳过, 不影响其它图, 更不影响解析状态(仅图片检索能力降级);</li>
 *   <li>重解析时 rag_image 先删后插, 描述随图片重新生成(一致性优先于省费用)。</li>
 * </ul>
 */
@Slf4j
@Component
public class RagImageCaptioner {

    /** 看图说话提示词: 约束输出为客观、可直接用于检索的短描述 */
    static final String CAPTION_PROMPT =
            "请用不超过 100 字的中文客观描述这张图片的内容, 聚焦图中关键信息(如数据、结构、流程、结论), "
                    + "不要以\"这是一张/一幅图片\"之类语句开头, 不要输出任何无关解释。";

    /** 图片片段的元素类型编码(引用展示据此显示「图片」徽标) */
    public static final String ELEMENT_TYPE_IMAGE = "image";

    private final RagImageMapper ragImageMapper;
    private final RagSegmentMapper ragSegmentMapper;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    /** 全部存储实现(rag_image 未记 storage_type, 与图片内容接口一致按对象Key 自动定位) */
    private final Map<String, FileStorage> storages;
    private final FileStorage activeStorage;
    /** 视觉大模型(enabled=true 且 api-key 有值时构建, 否则 null = 功能关闭) */
    private final ChatModel vlmChatModel;
    /** 单文档最多描述的图片数(防超大文档费用失控) */
    private final int maxImagesPerDoc;

    public RagImageCaptioner(RagImageMapper ragImageMapper,
                             RagSegmentMapper ragSegmentMapper,
                             EmbeddingModel embeddingModel,
                             EmbeddingStore<TextSegment> embeddingStore,
                             List<FileStorage> storageImpls,
                             ObservedChatModelFactory observedModelFactory,
                             @Value("${lion.rag.storage-type:local}") String activeStorageType,
                             @Value("${lion.rag.vlm.enabled:true}") boolean enabled,
                             @Value("${lion.rag.vlm.model:qwen3-vl-plus}") String model,
                             @Value("${lion.rag.vlm.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}") String baseUrl,
                             @Value("${lion.rag.vlm.api-key:}") String apiKey,
                             @Value("${lion.rag.vlm.max-images-per-doc:20}") int maxImagesPerDoc,
                             @Value("${lion.rag.vlm.timeout-seconds:60}") int timeoutSeconds) {
        this.ragImageMapper = ragImageMapper;
        this.ragSegmentMapper = ragSegmentMapper;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.storages = storageImpls.stream()
                .collect(java.util.stream.Collectors.toMap(FileStorage::type, s -> s));
        FileStorage active = storages.get(activeStorageType);
        this.activeStorage = active != null ? active : storageImpls.get(0);
        // 显式关闭 / 未配置密钥 → 不构建模型, 功能静默关闭(保持旧「留底」语义);
        // 模型经可观测工厂构建: 自动挂 LoggingChatModelListener, 调用落 llm_call_log
        this.vlmChatModel = enabled && apiKey != null && !apiKey.isBlank()
                ? observedModelFactory.create(new ObservedChatModelFactory.ModelSpec(
                baseUrl, apiKey, model, Duration.ofSeconds(timeoutSeconds), 1, true, true))
                : null;
        this.maxImagesPerDoc = maxImagesPerDoc;
        if (enabled && this.vlmChatModel == null) {
            log.info("图片看图说话已启用但未配置 api-key(lion.rag.vlm.api-key / QWEN_API_KEY), 功能关闭");
        }
    }

    /**
     * 为文档的图片生成描述, 在解析收尾(saveImages 之后)调用。
     * 只处理当前 caption 为空的图片(重解析场景新插行为 NULL; 对已描述图片天然幂等)。
     */
    public void generateForDocument(RagDocumentEntity entity) {
        if (vlmChatModel == null) {
            return;
        }
        List<RagImageEntity> images = ragImageMapper.selectList(new LambdaQueryWrapper<RagImageEntity>()
                .eq(RagImageEntity::getDocId, entity.getId())
                .and(w -> w.isNull(RagImageEntity::getCaption)
                        .or().eq(RagImageEntity::getCaption, ""))
                .orderByAsc(RagImageEntity::getId));
        if (images.isEmpty()) {
            return;
        }
        int limit = Math.min(images.size(), maxImagesPerDoc);
        if (limit < images.size()) {
            log.warn("文档[{}]图片 {} 张超过单文档上限 {}, 仅描述前 {} 张(其余保持待生成)",
                    entity.getFileName(), images.size(), maxImagesPerDoc, limit);
        }
        log.info("文档[{}]图片描述生成开始: {} 张", entity.getFileName(), limit);
        // 任务级追踪 id: 该文档全部图片的 VLM 调用在 llm_call_log 里共享同一 bizId,
        // 「LLM 调用日志」页按 bizId 可看到本次看图说话任务的逐图记录(模型/Token/耗时/成败)
        String bizId = "vlm-caption:doc-" + entity.getId() + ":"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        int seq = nextSeqBase(entity.getId());
        int ok = 0;
        for (int i = 0; i < limit; i++) {
            RagImageEntity img = images.get(i);
            try {
                byte[] data = storageOfImage(img.getObjectKey()).load(img.getObjectKey());
                String caption = describe(data, img.getMime(), bizId);
                if (caption == null || caption.isBlank()) {
                    throw new IllegalStateException("VLM 返回空描述");
                }
                caption = caption.strip();
                img.setCaption(caption);
                ragImageMapper.updateById(img);
                indexCaption(entity, img, caption, seq++);
                ok++;
            } catch (Exception e) {
                log.warn("文档[{}]图片描述失败[{}]: {}",
                        entity.getFileName(), img.getFileName(), RagUtils.rootMessage(e));
            }
        }
        log.info("文档[{}]图片描述生成完成: 成功 {}/{}(失败图片保持待生成, 可重新解析重试)",
                entity.getFileName(), ok, limit);
    }

    /** 描述入检索链路: 向量(Milvus) + 片段表(rag_segment, BM25 路), 元数据带 imageId 供引用展示 */
    private void indexCaption(RagDocumentEntity entity, RagImageEntity img, String caption, int seq) {
        Metadata meta = new Metadata()
                .put(RagServiceImpl.META_DOC_ID, String.valueOf(entity.getId()))
                .put(RagServiceImpl.META_FILE_NAME, entity.getFileName())
                .put(RagServiceImpl.META_ELEMENT_TYPE, ELEMENT_TYPE_IMAGE)
                .put(RagServiceImpl.META_IMAGE_ID, String.valueOf(img.getId()));
        if (img.getPage() != null) {
            meta.put(RagServiceImpl.META_PAGE, String.valueOf(img.getPage()));
        }
        TextSegment segment = TextSegment.from(caption, meta);
        Embedding embedding = embeddingModel.embed(segment).content();
        embeddingStore.addAll(List.of(embedding), List.of(segment));

        RagSegmentEntity row = new RagSegmentEntity();
        row.setDocId(entity.getId());
        row.setSeq(seq);
        row.setPage(img.getPage());
        row.setElementType(ELEMENT_TYPE_IMAGE);
        row.setContent(caption);
        ragSegmentMapper.insert(row);
    }

    /**
     * 单图 VLM 调用: base64 图片 + 描述提示词 → 中文描述。
     * 经 {@link ObservedChatModelFactory#callAudited} 登记审计上下文(userId 空 = 系统任务),
     * 失败时异常继续向上抛(逐图兜底语义不变), 监听器 onError 会先落一条失败日志。
     */
    private String describe(byte[] data, String mime, String bizId) {
        return ObservedChatModelFactory.callAudited(bizId, null, () -> {
            String base64 = Base64.getEncoder().encodeToString(data);
            UserMessage message = UserMessage.from(
                    TextContent.from(CAPTION_PROMPT),
                    ImageContent.from(base64, mime == null || mime.isBlank() ? "image/png" : mime));
            return vlmChatModel.chat(ChatRequest.builder()
                    .messages(List.of(message))
                    .build()).aiMessage().text();
        });
    }

    /** 按对象Key 在所有已注册存储实现中定位(rag_image 无 storage_type, 兼容 local/minio 历史数据) */
    private FileStorage storageOfImage(String objectKey) {
        return Stream.concat(storages.values().stream(), Stream.of(activeStorage))
                .filter(s -> s.exists(objectKey))
                .findFirst()
                .orElseThrow(() -> new BusinessException("图片文件不存在(" + objectKey + "), 可能已被清理"));
    }

    /** 该文档当前最大片段序号(图片描述片段接在其后编号, 保持抽屉顺序语义) */
    private int nextSeqBase(Long docId) {
        List<Object> objs = ragSegmentMapper.selectObjs(new QueryWrapper<RagSegmentEntity>()
                .select("COALESCE(MAX(seq), -1)")
                .eq("doc_id", docId));
        if (objs.isEmpty() || objs.get(0) == null) {
            return 0;
        }
        return Integer.parseInt(String.valueOf(objs.get(0))) + 1;
    }
}
