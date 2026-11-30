package com.lion.agent.ai.rag.controller;

import com.lion.agent.ai.rag.pojo.dto.RagCollectionRequest;
import com.lion.agent.common.R;
import com.lion.agent.ai.rag.service.RagCollectionService;
import com.lion.agent.ai.rag.service.RagService;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionExportPreviewVO;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionStatsVO;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * RAG 知识库(集合)接口: 库的 CRUD/统计/整体导出(左侧库面板与导出弹窗数据源, 登录后可用)
 * <p>
 * 端点清单:
 * <ol>
 *   <li>知识库列表:          GET    /api/rag-collections (含文档数/片段数统计)</li>
 *   <li>面板汇总统计:        GET    /api/rag-collections/stats (「全部文档」「默认知识库」Badge)</li>
 *   <li>导出预览:            GET    /api/rag-collections/{id}/export/preview (导出确认框数据源)</li>
 *   <li>整体导出(zip):       GET    /api/rag-collections/{id}/export (流式打包)</li>
 *   <li>新建知识库:          POST   /api/rag-collections</li>
 *   <li>编辑知识库:          PUT    /api/rag-collections/{id}</li>
 *   <li>删除知识库:          DELETE /api/rag-collections/{id}</li>
 *   <li>当前片段总数:        GET    /api/rag-collections/segments-total (顶栏「片段 N」统计)</li>
 * </ol>
 */
@Tag(name = "RAG 知识库", description = "知识库(文档逻辑分组)的 CRUD / 统计 / 整体导出(需登录)")
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/rag-collections")
public class RagCollectionController {

    /** 知识库集合(库)管理: 文档逻辑分组的 CRUD */
    private final RagCollectionService collectionService;
    /** 导出依赖 RagService: 需读取库下文档的存储原文与历史版本 */
    private final RagService ragService;

    /**
     * 知识库列表(左侧库面板数据源): 含文档数/片段数实时统计, sort_order 升序
     */
    @Operation(summary = "知识库列表", description = "文档逻辑分组; 含 documentCount/segmentCount 实时统计; "
            + "collection_id=0 为默认知识库虚拟库, 不在本列表中(前端固定渲染)")
    @GetMapping
    public R<List<RagCollectionVO>> collections() {
        return R.ok(collectionService.listCollections());
    }

    /**
     * 库面板汇总统计: 「全部文档」「默认知识库」两个固定行的 Badge 数据源
     * (实时 count, 不受当前选中库/筛选条件影响, 避免前端拿列表分页 total 推算导致失真)
     */
    @Operation(summary = "知识库面板汇总统计", description = "全部文档数/片段数 + 默认知识库(collection_id=0)文档数/片段数; "
            + "实时统计, 不随当前库视图或筛选条件变化")
    @GetMapping("/stats")
    public R<RagCollectionStatsVO> collectionStats() {
        return R.ok(collectionService.stats());
    }

    /**
     * 知识库导出预览(前端导出确认框数据源): 库名 + 文档/片段/版本统计 + 原文总体积;
     * 同时是导出前的校验入口(库不存在/空库/超上限在此以 JSON 报错)。
     */
    @Operation(summary = "知识库导出预览", description = "id=0 表示默认知识库; 返回库名/文档数/片段数/历史版本数/原文总体积")
    @GetMapping("/{id}/export/preview")
    public R<RagCollectionExportPreviewVO> previewExport(@PathVariable Long id) {
        return R.ok(ragService.previewExport(id));
    }

    /**
     * 知识库整体导出(zip 流式打包, 边写边下载不落临时盘):
     * files/(库内全部文档原文) + manifest.json(库与文档元数据清单) + 可选 versions/(历史版本)。
     * 注意: 先走一次预览校验再提交响应头, 保证校验失败时前端收到 JSON 错误而非损坏的 zip。
     */
    @Operation(summary = "知识库整体导出(zip)", description = "流式打包; 单个文件读取失败记入包内 errors.txt 不中断整包; 导出不含向量, 导入后需重新解析")
    @GetMapping("/{id}/export")
    public void exportCollection(@PathVariable Long id,
            @Parameter(description = "是否包含历史版本原文") @RequestParam(defaultValue = "false") boolean includeVersions,
            HttpServletResponse response) throws IOException {
        ragService.previewExport(id); // 前置校验(空库/超上限 → JSON 错误)
        response.setContentType("application/zip");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=rag-collection-"
                + (id == null ? 0 : id) + ".zip");
        ragService.exportCollection(id, includeVersions, response.getOutputStream());
    }

    @Operation(summary = "新建知识库", description = "库名唯一校验; 可选携带库级默认切分配置(解析弹窗预填)")
    @PostMapping
    public R<RagCollectionVO> createCollection(@Valid @RequestBody RagCollectionRequest request) {
        return R.ok(collectionService.createCollection(request));
    }

    @Operation(summary = "编辑知识库", description = "改名/描述/排序/默认切分配置; 改名不影响文档归属")
    @PutMapping("/{id}")
    public R<RagCollectionVO> updateCollection(
            @Parameter(description = "库 id", required = true) @PathVariable("id") Long id,
            @Valid @RequestBody RagCollectionRequest request) {
        return R.ok(collectionService.updateCollection(id, request));
    }

    @Operation(summary = "删除知识库", description = "库内文档自动回落默认知识库(向量/片段零改动, 返回回落文档数)")
    @DeleteMapping("/{id}")
    public R<Long> deleteCollection(
            @Parameter(description = "库 id", required = true) @PathVariable("id") Long id) {
        return R.ok(collectionService.deleteCollection(id));
    }

    /**
     * 当前知识库片段总数
     */
    @Operation(summary = "当前知识库片段总数", description = "向量库中所有知识片段的总数")
    @GetMapping("/segments-total")
    public R<Long> size() {
        return R.ok(ragService.size());
    }
}
