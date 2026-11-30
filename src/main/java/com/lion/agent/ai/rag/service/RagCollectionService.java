package com.lion.agent.ai.rag.service;

import com.lion.agent.ai.rag.pojo.dto.RagCollectionRequest;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionStatsVO;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionVO;

import java.util.List;

/**
 * 知识库集合(库)管理: 文档逻辑分组的 CRUD
 * <p>
 * collection_id = 0 为「默认知识库」虚拟库(不占 rag_collection 记录);
 * 删除库时库内文档自动回落默认库, 向量/片段不受影响(检索隔离走 docId 过滤, 不依赖库元数据)。
 */
public interface RagCollectionService {

    /** 库列表(按 sort_order, id 排序), 含文档数/片段数实时统计 */
    List<RagCollectionVO> listCollections();

    /**
     * 库面板汇总统计: 全部文档/片段数 + 默认知识库(虚拟库)文档/片段数。
     * 实时 count, 不受当前选中库与筛选条件影响(前端固定行 Badge 用)。
     */
    RagCollectionStatsVO stats();

    /** 新建库(名称唯一) */
    RagCollectionVO createCollection(RagCollectionRequest request);

    /** 编辑库(改名/描述/排序/默认切分配置) */
    RagCollectionVO updateCollection(Long id, RagCollectionRequest request);

    /**
     * 删除库: 库内文档自动回落默认库(collection_id = 0), 向量/片段不动。
     *
     * @return 回落到默认库的文档数(前端确认框展示用)
     */
    long deleteCollection(Long id);
}
