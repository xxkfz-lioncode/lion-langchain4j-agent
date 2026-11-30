package com.lion.agent.common.converter;

import com.lion.agent.pojo.entity.ChatConversationEntity;
import com.lion.agent.pojo.vo.ConversationVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/**
 * 会话 Entity -> VO 统一转换(MapStruct 编译期生成实现, 取代手工 setter 拷贝)。
 * componentModel = spring 注册为 Bean; 源为 null 时返回 null(MapStruct 默认语义,
 * 与原手写方法一致)。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ConversationConverter {

    /** 实体 -> 会话 VO(id/标题/创建与更新时间) */
    ConversationVO toVO(ChatConversationEntity e);
}
