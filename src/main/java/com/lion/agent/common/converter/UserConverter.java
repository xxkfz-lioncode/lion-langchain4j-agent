package com.lion.agent.common.converter;

import com.lion.agent.pojo.dto.UserVO;
import com.lion.agent.pojo.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 用户 Entity → VO 统一转换(MapStruct 编译期生成实现, 取代手工 setter 拷贝)。
 * componentModel = spring 注册为 Bean, 注入即用; password 等敏感字段不在 UserVO 上,
 * 天然不会被映射出去(unmappedTargetPolicy = IGNORE)。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface UserConverter {

    /** 实体 → 用户 VO(展示字段一一对应, 不含密码) */
    UserVO toVO(User user);
}
