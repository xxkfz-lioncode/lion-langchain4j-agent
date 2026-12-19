package com.lion.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lion.agent.common.converter.ConversationConverter;
import com.lion.agent.common.util.ChatUtils;
import com.lion.agent.mapper.ChatConversationMapper;
import com.lion.agent.pojo.entity.ChatConversationEntity;
import com.lion.agent.pojo.vo.ConversationVO;
import com.lion.agent.service.ConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 会话服务实现(基于 chat_conversation 表, 按 biz_type 隔离业务)
 */
@RequiredArgsConstructor
@Service
public class ConversationServiceImpl implements ConversationService {

    /** 默认会话标题 */
    private static final String DEFAULT_TITLE = "新对话";

    /** 用首条消息作为标题时截取的最大长度 */
    private static final int TITLE_MAX = 20;

    private final ChatConversationMapper conversationMapper;
    /** Entity → VO 统一转换(MapStruct, 取代手工 setter 拷贝) */
    private final ConversationConverter conversationConverter;

    @Override
    public List<ConversationVO> list(Long userId, String bizType) {
        List<ChatConversationEntity> rows = conversationMapper.selectList(
                new LambdaQueryWrapper<ChatConversationEntity>()
                        .eq(ChatConversationEntity::getUserId, userId)
                        .eq(ChatConversationEntity::getBizType, bizType)
                        .orderByDesc(ChatConversationEntity::getUpdateTime));
        return rows.stream().map(conversationConverter::toVO).collect(Collectors.toList());
    }

    @Override
    public ConversationVO create(Long userId, String bizType) {
        ChatConversationEntity entity = new ChatConversationEntity();
        entity.setUserId(userId);
        entity.setTitle(DEFAULT_TITLE);
        entity.setBizType(bizType == null ? ChatUtils.BIZ_CHAT : bizType);
        conversationMapper.insert(entity);
        // 重新查询一次以拿到数据库自动生成的 create_time / update_time
        return conversationConverter.toVO(conversationMapper.selectById(entity.getId()));
    }

    @Override
    public boolean delete(Long userId, Long conversationId, String bizType) {
        int rows = conversationMapper.delete(
                new LambdaQueryWrapper<ChatConversationEntity>()
                        .eq(ChatConversationEntity::getId, conversationId)
                        .eq(ChatConversationEntity::getUserId, userId)
                        .eq(ChatConversationEntity::getBizType, bizType));
        return rows > 0;
    }

    @Override
    public void renameIfDefault(Long conversationId, String text) {
        if (conversationId == null || text == null || text.isBlank()) {
            return;
        }
        ChatConversationEntity existed = conversationMapper.selectById(conversationId);
        if (existed == null || !DEFAULT_TITLE.equals(existed.getTitle())) {
            return;
        }
        ChatConversationEntity update = new ChatConversationEntity();
        update.setId(conversationId);
        update.setTitle(buildTitle(text));
        conversationMapper.updateById(update);
    }

    /** 截取消息开头作为标题 */
    private String buildTitle(String text) {
        String trimmed = text.trim();
        return trimmed.length() > TITLE_MAX ? trimmed.substring(0, TITLE_MAX) + "…" : trimmed;
    }

}
