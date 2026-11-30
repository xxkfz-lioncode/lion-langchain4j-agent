package com.lion.agent.ai.rag.converter;

import com.lion.agent.ai.rag.pojo.entity.RagCollectionEntity;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.List;

/**
 * RAG 知识库 Entity → VO 统一转换(MapStruct 编译期生成实现, 取代手工 setter 拷贝)。
 * <p>
 * 约定: componentModel = spring 注册为 Bean; documentCount/segmentCount 等统计字段
 * 由 Service 查询后补填, 不参与自动映射(unmappedTargetPolicy = IGNORE)。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface RagCollectionConverter {

    /** 实体 → 知识库 VO(基础字段一一对应) */
    RagCollectionVO toVO(RagCollectionEntity e);

    /** 实体列表 → VO 列表(逐条复用 toVO) */
    List<RagCollectionVO> toVOList(List<RagCollectionEntity> list);
}
