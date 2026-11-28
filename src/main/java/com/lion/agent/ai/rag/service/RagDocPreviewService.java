package com.lion.agent.ai.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lion.agent.ai.rag.mapper.RagDocumentMapper;
import com.lion.agent.ai.rag.mapper.RagImageMapper;
import com.lion.agent.ai.rag.pojo.entity.RagDocumentEntity;
import com.lion.agent.ai.rag.pojo.entity.RagImageEntity;
import com.lion.agent.ai.rag.pojo.vo.RagDocPreviewVO;
import com.lion.agent.ai.rag.storage.FileStorage;
import com.lion.agent.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 文档预览: 按格式给知识库管理页返回前端可渲染的内容(全程只读, 不写向量/片段表)。
 * <ul>
 *   <li>native: pdf(浏览器原生查看器) / docx(docx-preview) / pptx(pptx-preview) / xls·xlsx(SheetJS),
 *       后端只返回模式标识, 前端再用下载接口取原文, 避免预览时重复落盘图片与重复解析;</li>
 *   <li>markdown: md 原文, 由前端 marked 渲染;</li>
 *   <li>text: txt 原文, 由前端 pre 展示;</li>
 *   <li>其余类型: 明确报错(上传白名单已拦截, 这里兜底历史脏数据)。</li>
 * </ul>
 * 前端渲染前会用 DOMPurify 过滤防 XSS。
 */
@Component
public class RagDocPreviewService {

    /** 单文档预览内容上限(字符), 防止超大文档把 marked 渲染卡死 */
    private static final int MAX_PREVIEW_CHARS = 200_000;
    /** 原文预览格式(前端各自有渲染库): 后端不解析, 只给 mode=native */
    private static final Set<String> NATIVE_TYPES = Set.of("pdf", "docx", "pptx", "xls", "xlsx");

    private final RagDocumentMapper ragDocumentMapper;
    private final RagImageMapper ragImageMapper;
    /** 全部存储实现(按 type() 索引), 按文档记录的 storage_type 路由读取原始文件 */
    private final Map<String, FileStorage> storages;
    private final FileStorage activeStorage;

    public RagDocPreviewService(RagDocumentMapper ragDocumentMapper,
                                RagImageMapper ragImageMapper,
                                List<FileStorage> storageImpls,
                                @Value("${lion.rag.storage-type:local}") String activeStorageType) {
        this.ragDocumentMapper = ragDocumentMapper;
        this.ragImageMapper = ragImageMapper;
        this.storages = storageImpls.stream()
                .collect(java.util.stream.Collectors.toMap(FileStorage::type, s -> s));
        FileStorage active = storages.get(activeStorageType);
        this.activeStorage = active != null ? active : storageImpls.get(0);
    }

    public RagDocPreviewVO preview(Long id) {
        if (id == null) {
            throw new BusinessException("文档 id 不能为空");
        }
        RagDocumentEntity entity = ragDocumentMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("文档不存在: " + id);
        }
        String type = entity.getFileType() == null
                ? "" : entity.getFileType().toLowerCase(Locale.ROOT);
        RagDocPreviewVO vo = new RagDocPreviewVO();
        vo.setFileName(entity.getFileName());
        vo.setFileType(type);
        Long imageCount = ragImageMapper.selectCount(new LambdaQueryWrapper<RagImageEntity>()
                .eq(RagImageEntity::getDocId, id));
        vo.setImageCount(imageCount == null ? 0 : imageCount.intValue());
        vo.setTruncated(false);

        if (NATIVE_TYPES.contains(type)) {
            vo.setMode("native");
            vo.setContent("");
            return vo;
        }

        byte[] data = storageOf(entity).load(entity.getFilePath());
        String content;
        switch (type) {
            case "txt" -> {
                vo.setMode("text");
                content = new String(data, StandardCharsets.UTF_8);
            }
            case "md" -> {
                vo.setMode("markdown");
                content = new String(data, StandardCharsets.UTF_8);
            }
            default -> throw new BusinessException("暂不支持预览的文档格式: " + type);
        }
        if (content.length() > MAX_PREVIEW_CHARS) {
            content = content.substring(0, MAX_PREVIEW_CHARS)
                    + "\n\n> 预览内容过长, 仅显示前 " + MAX_PREVIEW_CHARS + " 字符(完整内容请下载原文)。";
            vo.setTruncated(true);
        }
        vo.setContent(content);
        return vo;
    }

    /** 按记录的 storage_type 取存储实现(空/未知回退激活存储) */
    private FileStorage storageOf(RagDocumentEntity entity) {
        FileStorage storage = entity.getStorageType() == null ? null : storages.get(entity.getStorageType());
        return storage != null ? storage : activeStorage;
    }
}
