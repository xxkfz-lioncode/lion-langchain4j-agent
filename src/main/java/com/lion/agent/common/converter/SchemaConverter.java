package com.lion.agent.common.converter;

import com.lion.agent.text2sql.entity.DataSchemaColumnEntity;
import com.lion.agent.text2sql.entity.DataSchemaTableEntity;
import com.lion.agent.text2sql.pojo.vo.SchemaColumnVO;
import com.lion.agent.text2sql.pojo.vo.SchemaTableVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * Text2SQL 元数据 Entity -> VO 统一转换(MapStruct 编译期生成实现)。
 * isQueryable/isSensitive 存库为 0/1 整型, VO 为布尔, 用表达式换算。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface SchemaConverter {

    /** 表实体 -> 表 VO */
    @Mapping(target = "queryable",
            expression = "java(e.getIsQueryable() != null && e.getIsQueryable() == 1)")
    SchemaTableVO toVO(DataSchemaTableEntity e);

    /** 列实体 -> 列 VO */
    @Mapping(target = "sensitive",
            expression = "java(e.getIsSensitive() != null && e.getIsSensitive() == 1)")
    SchemaColumnVO toVO(DataSchemaColumnEntity e);
}