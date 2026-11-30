package com.lion.agent.ai.rag.converter;

import com.lion.agent.ai.rag.pojo.entity.RagDocumentEntity;
import com.lion.agent.ai.rag.pojo.entity.RagDocumentVersionEntity;
import com.lion.agent.ai.rag.pojo.entity.RagSegmentEntity;
import com.lion.agent.ai.rag.pojo.vo.RagDocSegmentVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocumentVO;
import com.lion.agent.ai.rag.pojo.vo.RagDocumentVersionVO;
import com.lion.agent.ai.rag.pojo.vo.RagParseProgressVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.List;

/**
 * RAG 文档 Entity → VO 统一转换(MapStruct 编译期生成实现, 取代手工 setter 拷贝)。
 * <p>
 * 约定:
 * <ul>
 *   <li>componentModel = spring: 生成的实现类注册为 Spring Bean, 注入即用, 全局单例无状态</li>
 *   <li>同名字段自动映射; VO 上实体没有的派生属性(collectionName 等)由调用方在转换后补填</li>
 *   <li>unmappedTargetPolicy = IGNORE: 未映射的目标属性不告警(派生/统计字段统一后填)</li>
 * </ul>
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface RagDocumentConverter {

    /** 实体 → 文档 VO(基础字段一一对应) */
    RagDocumentVO toVO(RagDocumentEntity e);

    /** 实体列表 → VO 列表(逐条复用 toVO) */
    List<RagDocumentVO> toVOList(List<RagDocumentEntity> list);

    /** 实体 → 解析进度 VO(解析触发接口返回值, 只取进度相关字段) */
    RagParseProgressVO toProgressVO(RagDocumentEntity e);

    /** 历史版本实体 → 版本 VO(版本历史抽屉数据源) */
    RagDocumentVersionVO toVersionVO(RagDocumentVersionEntity v);

    /** 片段实体 → 文档片段 VO; charCount 为派生字段(内容长度), 用表达式计算 */
    @Mapping(target = "charCount",
            expression = "java(e.getContent() == null ? 0 : e.getContent().length())")
    RagDocSegmentVO toSegmentVO(RagSegmentEntity e);
}
