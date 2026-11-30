package com.lion.agent.ai.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import cn.dev33.satoken.stp.StpUtil;
import com.lion.agent.ai.rag.mapper.RagCollectionMapper;
import com.lion.agent.ai.rag.mapper.RagDocumentMapper;
import com.lion.agent.ai.rag.pojo.dto.RagCollectionRequest;
import com.lion.agent.ai.rag.pojo.entity.RagCollectionEntity;
import com.lion.agent.ai.rag.pojo.entity.RagDocumentEntity;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionStatsVO;
import com.lion.agent.ai.rag.pojo.vo.RagCollectionVO;
import com.lion.agent.ai.rag.service.RagCollectionService;
import com.lion.agent.common.exception.BusinessException;
import com.lion.agent.pojo.entity.User;
import com.lion.agent.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库集合管理实现: 库 CRUD + 实时统计 + 删库回落默认库
 * <p>
 * 统计不落库(每次 count 实时查), 避免维护一致性的额外代码 —— 库数量级小(个位~十位),
 * 每库一次 count 的开销可忽略。删除库仅改文档归属字段, 向量/片段零改动。
 */
@Slf4j
@Service
public class RagCollectionServiceImpl implements RagCollectionService {

    private final RagCollectionMapper collectionMapper;
    private final RagDocumentMapper documentMapper;
    private final UserService userService;

    public RagCollectionServiceImpl(RagCollectionMapper collectionMapper,
                                    RagDocumentMapper documentMapper,
                                    UserService userService) {
        this.collectionMapper = collectionMapper;
        this.documentMapper = documentMapper;
        this.userService = userService;
    }

    /**
     * 当前操作人显示名(与 RagServiceImpl.currentOperator 同语义): Sa-Token 登录态 → 昵称;
     * 查不到用户/非 HTTP 上下文降级, 不阻断业务
     */
    private String currentOperator() {
        try {
            long uid = StpUtil.getLoginIdAsLong();
            User user = userService.getById(uid);
            if (user == null) {
                return String.valueOf(uid);
            }
            return user.getNickname() != null && !user.getNickname().isBlank()
                    ? user.getNickname() : user.getUsername();
        } catch (Exception e) {
            return "system";
        }
    }

    @Override
    public List<RagCollectionVO> listCollections() {
        List<RagCollectionEntity> list = collectionMapper.selectList(
                new LambdaQueryWrapper<RagCollectionEntity>()
                        .orderByAsc(RagCollectionEntity::getSortOrder)
                        .orderByAsc(RagCollectionEntity::getId));
        Map<Long, long[]> stat = countByCollection();

        List<RagCollectionVO> result = new ArrayList<>(list.size());
        for (RagCollectionEntity e : list) {
            RagCollectionVO vo = toVO(e);
            long[] arr = stat.getOrDefault(e.getId(), new long[2]);
            vo.setDocumentCount(arr[0]);
            vo.setSegmentCount(arr[1]);
            result.add(vo);
        }
        return result;
    }

    @Override
    public RagCollectionStatsVO stats() {
        Map<Long, long[]> stat = countByCollection();
        long[] def = stat.getOrDefault(0L, new long[2]);
        long allDocs = 0;
        long allSegments = 0;
        for (long[] arr : stat.values()) {
            allDocs += arr[0];
            allSegments += arr[1];
        }
        RagCollectionStatsVO vo = new RagCollectionStatsVO();
        vo.setAllDocumentCount(allDocs);
        vo.setAllSegmentCount(allSegments);
        vo.setDefaultDocumentCount(def[0]);
        vo.setDefaultSegmentCount(def[1]);
        return vo;
    }

    /**
     * 一次全表扫描, 按 collection_id 分组统计 [文档数, 片段数](不落库冗余);
     * 存量数据 collection_id 为 NULL 的行归一到默认知识库(0), 避免漏计。
     */
    private Map<Long, long[]> countByCollection() {
        List<RagDocumentEntity> docs = documentMapper.selectList(
                new LambdaQueryWrapper<RagDocumentEntity>().select(RagDocumentEntity::getId,
                        RagDocumentEntity::getCollectionId, RagDocumentEntity::getSegmentCount));
        Map<Long, long[]> stat = new HashMap<>(); // [0]=文档数, [1]=片段数
        for (RagDocumentEntity d : docs) {
            Long cid = d.getCollectionId() == null ? 0L : d.getCollectionId();
            long[] arr = stat.computeIfAbsent(cid, k -> new long[2]);
            arr[0]++;
            arr[1] += d.getSegmentCount() == null ? 0 : d.getSegmentCount();
        }
        return stat;
    }

    @Override
    public RagCollectionVO createCollection(RagCollectionRequest request) {
        String name = request.getName() == null ? "" : request.getName().trim();
        checkNameUnique(name, null);
        RagCollectionEntity e = new RagCollectionEntity();
        applyRequest(e, request, name);
        e.setOwner(currentOperator());
        collectionMapper.insert(e);
        log.info("知识库[{}]已创建(id={})", name, e.getId());
        return toVO(e);
    }

    @Override
    public RagCollectionVO updateCollection(Long id, RagCollectionRequest request) {
        RagCollectionEntity e = collectionMapper.selectById(id);
        if (e == null) {
            throw new BusinessException("知识库不存在: " + id);
        }
        String name = request.getName() == null ? "" : request.getName().trim();
        checkNameUnique(name, id);
        applyRequest(e, request, name);
        collectionMapper.updateById(e);
        log.info("知识库[{}]已更新(id={})", name, id);
        return toVO(e);
    }

    @Override
    public long deleteCollection(Long id) {
        RagCollectionEntity e = collectionMapper.selectById(id);
        if (e == null) {
            throw new BusinessException("知识库不存在: " + id);
        }
        // 库内文档回落默认库(collection_id = 0): 只改归属字段, 向量/片段/版本零改动
        long moved = documentMapper.selectCount(
                new LambdaQueryWrapper<RagDocumentEntity>().eq(RagDocumentEntity::getCollectionId, id));
        documentMapper.update(null, new LambdaUpdateWrapper<RagDocumentEntity>()
                .eq(RagDocumentEntity::getCollectionId, id)
                .set(RagDocumentEntity::getCollectionId, 0L));
        collectionMapper.deleteById(id);
        log.info("知识库[{}]已删除(id={}), {} 个文档回落默认库", e.getName(), id, moved);
        return moved;
    }

    /** 校验库名唯一(排除自身) */
    private void checkNameUnique(String name, Long excludeId) {
        Long dup = collectionMapper.selectCount(new LambdaQueryWrapper<RagCollectionEntity>()
                .eq(RagCollectionEntity::getName, name)
                .ne(excludeId != null, RagCollectionEntity::getId, excludeId));
        if (dup != null && dup > 0) {
            throw new BusinessException("知识库名称已存在:「" + name + "」");
        }
    }

    private void applyRequest(RagCollectionEntity e, RagCollectionRequest request, String name) {
        e.setName(name);
        e.setDescription(request.getDescription() == null || request.getDescription().isBlank()
                ? null : request.getDescription().trim());
        e.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        e.setSplitterType(request.getSplitterType() == null || request.getSplitterType().isBlank()
                ? null : request.getSplitterType().trim());
        e.setSegmentSize(request.getSegmentSize());
        e.setOverlapSize(request.getOverlapSize());
        e.setSplitterPattern(request.getSplitterPattern() == null || request.getSplitterPattern().isBlank()
                ? null : request.getSplitterPattern().trim());
    }

    private RagCollectionVO toVO(RagCollectionEntity e) {
        RagCollectionVO vo = new RagCollectionVO();
        vo.setId(e.getId());
        vo.setName(e.getName());
        vo.setDescription(e.getDescription());
        vo.setSortOrder(e.getSortOrder());
        vo.setSplitterType(e.getSplitterType());
        vo.setSegmentSize(e.getSegmentSize());
        vo.setOverlapSize(e.getOverlapSize());
        vo.setSplitterPattern(e.getSplitterPattern());
        vo.setOwner(e.getOwner());
        vo.setCreateTime(e.getCreateTime());
        return vo;
    }
}
