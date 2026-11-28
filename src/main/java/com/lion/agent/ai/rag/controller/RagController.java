package com.lion.agent.ai.rag.controller;

import com.lion.agent.ai.rag.pojo.dto.RagBatchDeleteRequest;
import com.lion.agent.ai.rag.pojo.dto.RagChatRequest;
import com.lion.agent.ai.rag.pojo.dto.RagUploadItem;
import com.lion.agent.ai.rag.util.RagUtils;
import com.lion.agent.common.R;
import com.lion.agent.common.exception.BusinessException;
import com.lion.agent.ai.rag.service.RagDocPreviewService;
import com.lion.agent.ai.rag.service.RagService;
import com.lion.agent.ai.rag.splitter.SplitterConfig;
import com.lion.agent.ai.rag.pojo.vo.RagAnswerVO;
import com.lion.agent.ai.rag.pojo.vo.RagBatchDeleteVO;
import com.lion.agent.ai.rag.pojo.vo.RagBatchUploadVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocPreviewVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocumentPageVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocumentVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocumentVersionVO;
import com.lion.agent.ai.rag.pojo.vo.RagFileVO;
import com.lion.agent.ai.rag.pojo.vo.RagImagePageVO;
import com.lion.agent.ai.rag.pojo.vo.RagParseProgressVO;
import com.lion.agent.ai.rag.pojo.vo.RagSegmentPageVO;
import com.lion.agent.ai.rag.pojo.vo.RagSplitterVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * RAG 知识库接口(登录后可用, 位于 /api/** 自动纳入 Sa-Token 登录校验)
 * <p>
 * 上传与解析分两阶段(上传零模型成本, 解析由用户显式触发):
 * <ol>
 *   <li>上传文档(仅保存):       POST   /api/rag/upload (multipart, 支持 .pdf/.txt/.md, 上限 20MB)</li>
 *   <li>解析文档(异步触发):     POST   /api/rag/documents/{id}/parse (校验后立即返回, 进度经列表轮询)</li>
 *   <li>下载文档原文:           GET    /api/rag/documents/{id}/download (鉴权后流式回吐)</li>
 *   <li>知识库问答:             POST   /api/rag/chat  body={"question":"你的问题"}</li>
 *   <li>文档列表:               GET    /api/rag/documents (按上传时间倒序, 含解析状态)</li>
 *   <li>删除单个文档:           DELETE /api/rag/documents/{id} (同时删除该文件全部向量)</li>
 *   <li>查看片段数:             GET    /api/rag/size</li>
 *   <li>切分方式列表:           GET    /api/rag/splitters (解析时下拉框数据源)</li>
 * </ol>
 */
@Tag(name = "RAG 知识库", description = "文档上传/解析入库 / 知识库问答 / 文档管理(需登录)")
@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagService ragService;
    /** 文档预览(与 RagService 解耦: 只读解析, 不碰向量/片段表) */
    private final RagDocPreviewService previewService;

    public RagController(RagService ragService, RagDocPreviewService previewService) {
        this.ragService = ragService;
        this.previewService = previewService;
    }

    /**
     * 上传知识文档(仅保存, 不解析不产生模型费用)
     * <p>
     * 切分方式在「解析」时指定: POST /api/rag/documents/{id}/parse。
     */
    @Operation(summary = "上传知识文档(仅保存)",
            description = "multipart 上传, 支持 .pdf/.txt/.md, 上限 20MB; 仅保存文件与元数据(状态=待解析), "
                    + "需再调用解析接口才会切分向量化入库; 相同内容(SHA-256)重复上传会被拒绝; "
                    + "同名文档内容变更则覆盖更新(归档旧版本; 旧版已解析过则沿用其切分方案自动重新解析, 否则保持待解析)")
    @PostMapping("/upload")
    public R<RagDocumentVO> upload(
            @Parameter(description = "知识文档文件(.pdf/.txt/.md/.markdown/.docx/.xlsx/.xls/.pptx)", required = true)
            @RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }
        String name = file.getOriginalFilename();
        if (!RagUtils.isSupported(name)) {
            throw new BusinessException("仅支持 .txt / .md / .markdown / .pdf / .docx / .xlsx / .xls / .pptx 格式的知识文档");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (Exception e) {
            throw new BusinessException("读取上传文件失败: " + RagUtils.rootMessage(e));
        }
        return R.ok(ragService.uploadDocument(name, file.getSize(), data));
    }

    /**
     * 批量上传知识文档(一次请求多文件): 前端多选后不再逐个文件各发一个请求
     */
    @Operation(summary = "批量上传知识文档(仅保存)", description = "multipart 多文件(files 字段), 每个文件走完整上传语义"
            + "(查重/同名覆盖更新); 单文件失败(格式不支持/内容重复)不阻断其余, "
            + "返回 { success, fail, items: [{ id, fileName, overwritten, archivedVersionNo }], failures: [{ fileName, message }] }")
    @PostMapping("/upload-batch")
    public R<RagBatchUploadVO> uploadBatch(
            @Parameter(description = "多个知识文档文件(.pdf/.txt/.md/.docx/.xlsx/.xls/.pptx, 单个 ≤ 20MB)", required = true)
            @RequestParam("files") List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new BusinessException("请选择要上传的文件");
        }
        List<RagUploadItem> items = new java.util.ArrayList<>();
        for (MultipartFile file : files) {
            byte[] data;
            try {
                data = file.getBytes(); // 空文件转成空数组, 由 Service 统一报"文件内容为空"
            } catch (Exception e) {
                throw new BusinessException("读取上传文件失败: " + RagUtils.rootMessage(e));
            }
            items.add(new RagUploadItem(file.getOriginalFilename(), file.getSize(), data));
        }
        return R.ok(ragService.batchUploadDocuments(items));
    }

    /**
     * 触发文档解析(异步, 立即返回; 对已解析文档重复调用即重新解析)
     * <p>
     * 切分方式可由前端指定(见 GET /api/rag/splitters): splitterType 选方式,
     * segmentSize / overlap / pattern 覆盖默认参数, 不传则用该方式的默认值。
     * 进度通过文档列表(GET /api/rag/documents)轮询 status/progress 获取。
     */
    @Operation(summary = "触发解析(异步)",
            description = "校验并置'解析中'后立即返回; 切分+向量化由后台线程池执行, "
                    + "进度/结果经文档列表的 status/progress/errorMsg 字段轮询获取; "
                    + "对已解析文档重复调用 = 重新解析(先清旧向量再按新配置重建); "
                    + "切分方式由 splitterType 等可选参数指定, 不传用默认值")
    @PostMapping("/documents/{id}/parse")
    public R<RagParseProgressVO> parse(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id,
            @Parameter(description = "切分方式, 见 GET /api/rag/splitters", example = "PARAGRAPH")
            @RequestParam(value = "splitterType", required = false) String splitterType,
            @Parameter(description = "片段大小(字符数)", example = "500")
            @RequestParam(value = "segmentSize", required = false) Integer segmentSize,
            @Parameter(description = "相邻片段重叠字符数", example = "80")
            @RequestParam(value = "overlap", required = false) Integer overlap,
            @Parameter(description = "自定义切分正则(仅 REGEX 方式需要)")
            @RequestParam(value = "pattern", required = false) String pattern) {
        return R.ok(ragService.parseDocument(id,
                SplitterConfig.of(splitterType, segmentSize, overlap, pattern)));
    }

    /**
     * 文档列表(文件列表页数据源): 服务端分页, 支持文件名关键字/状态/格式/上传时间范围筛选
     */
    @Operation(summary = "文档列表", description = "服务端分页; 筛选: keyword 文件名关键字, "
            + "status 0待解析/1已解析/2解析中/3失败, fileType 格式编码, startDate/endDate 上传时间范围(yyyy-MM-dd, 含当日)")
    @GetMapping("/documents")
    public R<RagDocumentPageVO> documents(
            @Parameter(description = "页码, 从 1 起", example = "1")
            @RequestParam(defaultValue = "1") long page,
            @Parameter(description = "每页条数(1~100)", example = "10")
            @RequestParam(defaultValue = "10") long size,
            @Parameter(description = "状态: 0待解析 1已解析 2解析中 3失败", example = "3")
            @RequestParam(required = false) Integer status,
            @Parameter(description = "格式: pdf/docx/pptx/xlsx/xls/md/txt", example = "pdf")
            @RequestParam(required = false) String fileType,
            @Parameter(description = "上传时间起(yyyy-MM-dd, 含当日)", example = "2026-11-01")
            @RequestParam(required = false) String startDate,
            @Parameter(description = "上传时间止(yyyy-MM-dd, 含当日)", example = "2026-11-30")
            @RequestParam(required = false) String endDate,
            @Parameter(description = "文件名关键字", example = "测试")
            @RequestParam(required = false) String keyword) {
        return R.ok(ragService.listDocuments(page, size, status, fileType, startDate, endDate, keyword));
    }

    /**
     * 文档片段明细(片段抽屉): 按片段序号升序物理分页, 支持原文关键字过滤
     */
    @Operation(summary = "文档片段明细", description = "rag_segment 表数据(切分原文视角), "
            + "用于检查切分质量/核对引用溯源; keyword 按片段内容模糊过滤")
    @GetMapping("/documents/{id}/segments")
    public R<RagSegmentPageVO> segments(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id,
            @Parameter(description = "页码(1 起)", example = "1")
            @RequestParam(value = "page", defaultValue = "1") long page,
            @Parameter(description = "每页条数(1~100)", example = "20")
            @RequestParam(value = "size", defaultValue = "20") long size,
            @Parameter(description = "片段内容关键字(可空)")
            @RequestParam(value = "keyword", required = false) String keyword) {
        return R.ok(ragService.listSegments(id, page, size, keyword));
    }

    /**
     * 文档图片列表(图片资源页): rag_image 表物理分页, 支持按文档/文件名/描述状态过滤
     */
    @Operation(summary = "文档图片列表", description = "解析 PDF 时提取并存储的内嵌图片; "
            + "caption 为 VLM 看图说话预留, 当前为空")
    @GetMapping("/images")
    public R<RagImagePageVO> images(
            @Parameter(description = "页码(1 起)", example = "1")
            @RequestParam(value = "page", defaultValue = "1") long page,
            @Parameter(description = "每页条数(1~100)", example = "12")
            @RequestParam(value = "size", defaultValue = "12") long size,
            @Parameter(description = "所属文档 id(可空 = 全部)")
            @RequestParam(value = "docId", required = false) Long docId,
            @Parameter(description = "文件名关键字(可空)")
            @RequestParam(value = "keyword", required = false) String keyword,
            @Parameter(description = "仅看未描述图片", example = "false")
            @RequestParam(value = "onlyNoCaption", defaultValue = "false") boolean onlyNoCaption) {
        return R.ok(ragService.listImages(docId, page, size, keyword, onlyNoCaption));
    }

    /**
     * 预览/下载图片字节: 走后端鉴权回吐, 不暴露对象存储地址(预览用 inline)
     */
    @Operation(summary = "图片内容", description = "按 mime 回吐图片字节; 前端 blob → objectURL 预览")
    @GetMapping("/images/{id}/content")
    public ResponseEntity<byte[]> imageContent(
            @Parameter(description = "图片记录 id", required = true, example = "2")
            @PathVariable("id") Long id) {
        RagFileVO file = ragService.downloadImage(id);
        String encodedName = URLEncoder.encode(file.getFileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(file.getFileType());
        } catch (Exception e) {
            mediaType = MediaType.IMAGE_PNG;
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + encodedName)
                .contentLength(file.getData().length)
                .body(file.getData());
    }

    /**
     * 删除单个文档(同时删除该文件在向量库中的全部片段)
     */
    @Operation(summary = "删除单个文档", description = "同时删除该文件在向量库中的全部片段")
    @DeleteMapping("/documents/{id}")
    public R<Void> deleteDocument(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id) {
        ragService.deleteDocument(id);
        return R.ok();
    }

    /**
     * 批量删除文档(一次请求): 前端勾选多个后不再循环调单个删除接口
     */
    @Operation(summary = "批量删除文档", description = "body={\"ids\":[1,2,3]}; 逐个清理向量/片段/图片/历史版本, "
            + "单条失败(如解析中)不阻断其余, 返回 { success, fail, failures: [{ id, fileName, message }] }")
    @PostMapping("/documents/batch-delete")
    public R<RagBatchDeleteVO> batchDeleteDocuments(@Valid @RequestBody RagBatchDeleteRequest req) {
        return R.ok(ragService.batchDeleteDocuments(req.getIds()));
    }

    /**
     * 文档内容预览(管理页"预览"弹窗): 按格式返回 native / markdown / text 三种模式。
     * PDF 走浏览器原生查看器; Office 文档复用解析层转 Markdown; txt/md 直接回吐原文。
     */
    @Operation(summary = "预览文档内容", description = "只读预览: pdf/docx/pptx/xls/xlsx→native(前端原文渲染), "
            + "md→Markdown 原文, txt→纯文本")
    @GetMapping("/documents/{id}/preview")
    public R<RagDocPreviewVO> preview(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id) {
        return R.ok(previewService.preview(id));
    }

    /**
     * 下载文档原文(管理页"查看原文"用): 走后端鉴权流式回吐, 不暴露对象存储地址
     */
    @Operation(summary = "下载文档原文", description = "按文档记录的存储方式(local/minio)读取原文并回吐; "
            + "bucket 为私有, 外部获取统一走本接口鉴权")
    @GetMapping("/documents/{id}/download")
    public ResponseEntity<byte[]> download(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id) {
        return toDownloadResponse(ragService.downloadDocument(id));
    }

    /**
     * 文档历史版本列表(版本历史抽屉): 同名覆盖更新时归档的旧版本, 按版本号倒序
     */
    @Operation(summary = "文档历史版本", description = "只含被覆盖归档的旧版本(原文副本 + 当时元数据); 向量始终以当前版本为准")
    @GetMapping("/documents/{id}/versions")
    public R<List<RagDocumentVersionVO>> versions(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id) {
        return R.ok(ragService.listVersions(id));
    }

    /**
     * 下载历史版本原文(版本历史抽屉"下载"用): 按版本记录的存储方式读取归档副本
     */
    @Operation(summary = "下载历史版本原文", description = "按版本记录 storage_type 读取归档副本并回吐, 不暴露对象存储地址")
    @GetMapping("/documents/{id}/versions/{versionId}/download")
    public ResponseEntity<byte[]> downloadVersion(
            @Parameter(description = "文档id", required = true, example = "1")
            @PathVariable("id") Long id,
            @Parameter(description = "版本记录id", required = true, example = "1")
            @PathVariable("versionId") Long versionId) {
        return toDownloadResponse(ragService.downloadVersion(id, versionId));
    }

    /** 文件字节 → 带中文文件名与 MIME 的 attachment 响应(当前文档/历史版本共用) */
    private ResponseEntity<byte[]> toDownloadResponse(RagFileVO file) {
        // RFC 5987 编码文件名(中文/空格安全); 按文档类型回吐正确 MIME(二进制 Office 文档不再当纯文本)
        String encodedName = URLEncoder.encode(file.getFileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        String type = file.getFileType() == null ? "" : file.getFileType().toLowerCase(java.util.Locale.ROOT);
        MediaType mediaType = switch (type) {
            case "pdf" -> MediaType.APPLICATION_PDF;
            case "docx" -> MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            case "xls", "xlsx" -> MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            case "pptx" -> MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation");
            case "txt", "md" -> MediaType.parseMediaType("text/plain;charset=UTF-8");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" + encodedName)
                .contentLength(file.getData().length)
                .body(file.getData());
    }

    /**
     * 知识库问答(阻塞式, 整段返回 AI 回答 + 引用来源)
     */
    @Operation(summary = "知识库问答", description = "阻塞式, 先向量检索相关知识片段再由千问生成回答; "
            + "返回回答文本与引用来源列表(检索层注入, 含文档名/匹配度/片段原文)")
    @PostMapping("/chat")
    public R<RagAnswerVO> chat(@RequestBody @Valid RagChatRequest request) {
        return R.ok(ragService.answer(request.getQuestion()));
    }

    /**
     * 当前知识库片段数
     */
    @Operation(summary = "当前知识库片段数", description = "向量库中所有知识片段的总数")
    @GetMapping("/size")
    public R<Long> size() {
        return R.ok(ragService.size());
    }

    /**
     * 可选的切分方式列表(上传时下拉框数据源, 含默认参数与正则填写提示)
     */
    @Operation(summary = "切分方式列表", description = "上传文档时下拉框数据源, 含默认参数与正则填写提示")
    @GetMapping("/splitters")
    public R<List<RagSplitterVO>> splitters() {
        return R.ok(ragService.listSplitters());
    }
}
