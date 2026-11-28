package com.lion.agent.ai.rag.pojo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 文档列表分页 VO: 服务端分页 + 筛选(状态/格式/上传时间/关键字)的数据源。
 */
@Data
public class RagDocumentPageVO {

    @Schema(description = "当前页文档列表")
    private List<RagDocumentVO> records;

    @Schema(description = "满足筛选条件的文档总数")
    private Long total;

    @Schema(description = "当前页码(从 1 起)")
    private Long page;

    @Schema(description = "每页条数")
    private Long size;

    @Schema(description = "全库片段总数(顶栏「片段 N」统计, 不随筛选变化)")
    private Long segmentTotal;
}
