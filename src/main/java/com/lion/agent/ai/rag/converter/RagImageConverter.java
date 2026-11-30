package com.lion.agent.ai.rag.converter;

import com.lion.agent.ai.rag.pojo.entity.RagImageEntity;
import com.lion.agent.ai.rag.pojo.vo.RagImageVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.List;

/**
 * RAG 图片 Entity -> VO 统一转换(MapStruct 编译期生成实现, 取代手工 setter 拷贝)。
 * docName(所属文档名)由调用方批量查询后补填, 不参与自动映射。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface RagImageConverter {

    /** 实体 -> 图片 VO(基础字段一一对应) */
    RagImageVO toVO(RagImageEntity e);

    /** 实体列表 -> VO 列表(逐条复用 toVO) */
    List<RagImageVO> toVOList(List<RagImageEntity> list);
}