package com.lion.agent.common.converter;

import com.lion.agent.text2sql.entity.DataQueryFeedbackEntity;
import com.lion.agent.text2sql.pojo.vo.BadCaseVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 反馈 Entity -> BadCase VO 统一转换(MapStruct 编译期生成实现)。
 * question/generatedSql 来自关联查询日志(另一实体), 由调用方查询后补填, 不参与自动映射。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface FeedbackConverter {

    /** 反馈实体 -> BadCase VO(基础字段一一对应) */
    BadCaseVO toVO(DataQueryFeedbackEntity e);
}