package com.lion.agent.formfill.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lion.agent.ai.formfill.FieldCodeExtractor;
import com.lion.agent.ai.formfill.FieldNormalizer;
import com.lion.agent.ai.formfill.FormFillImageReader;
import com.lion.agent.ai.formfill.FormRuleValidator;
import com.lion.agent.ai.formfill.FormSchemaBuilder;
import com.lion.agent.ai.structured.StructuredOutputService;
import com.lion.agent.common.exception.BusinessException;
import com.lion.agent.formfill.constant.FormFillConst;
import com.lion.agent.formfill.converter.FormFillTaskConverter;
import com.lion.agent.formfill.entity.FormFillTaskEntity;
import com.lion.agent.formfill.entity.FormTemplateEntity;
import com.lion.agent.formfill.mapper.FormFillTaskMapper;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import com.lion.agent.formfill.pojo.dto.FormFillRequest;
import com.lion.agent.formfill.pojo.vo.FieldResultVO;
import com.lion.agent.formfill.pojo.vo.FormFillRecordVO;
import com.lion.agent.formfill.pojo.vo.FormFillResultVO;
import com.lion.agent.formfill.pojo.vo.FormFillTaskVO;
import com.lion.agent.formfill.support.FormFillJsonSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能填表核心流水线。
 * <p>
 * 严格按「先便宜后昂贵」排布, 任一步失败都不浪费后续调用:
 * <ol>
 *   <li>解析并校验字段定义(纯内存, 零成本)</li>
 *   <li>素材 → 文本(仅图片需要调 VL)</li>
 *   <li>建任务(先落库, 让模型调用有 bizId 可归因)</li>
 *   <li>动态生成 Schema + 提示词 → 结构化抽取(三级降级)</li>
 *   <li>逐字段标准化(纯代码) + 依据回查(防幻觉)</li>
 *   <li>落库并返回字段级结果</li>
 * </ol>
 * 边界(V0 明确不做, 避免复杂度失控): 单表单 ≤30 字段、文本 ≤8000 字、单图 ≤8MB。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormFillService {

    private final FormTemplateService templateService;
    private final FormFillTaskMapper taskMapper;
    private final FormFillTaskConverter taskConverter;
    private final StructuredOutputService structuredOutputService;
    private final FormFillImageReader imageReader;

    /**
     * 每个模板的已确认记录条数(数据归档页下拉展示用)。
     * <p>
     * 权限与 {@link #records(String, String, int, int, Long)} 一致: admin 看全部, 普通用户只看自己的。
     * 一次 GROUP BY 聚合出全部模板, 避免前端为每个模板发一次 count 请求。
     */
    public Map<String, Long> confirmedCountByTemplate(Long userId) {
        boolean admin = StpUtil.hasRole("admin");
        List<Map<String, Object>> rows = taskMapper.selectMaps(new QueryWrapper<FormFillTaskEntity>()
                .select("template_code AS code", "COUNT(*) AS cnt")
                .eq("status", FormFillConst.STATUS_CONFIRMED)
                .isNotNull("template_code")
                .eq(!admin, "user_id", userId)
                .groupBy("template_code"));
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object code = row.get("code");
            Object cnt = row.get("cnt");
            if (code != null && cnt instanceof Number n) {
                counts.put(String.valueOf(code), n.longValue());
            }
        }
        return counts;
    }

    // ====================== 抽取 ======================

    /**
     * 抽取字段。
     *
     * @param req    表单来源(模板/内联字段定义) + 素材
     * @param userId 当前用户, 用于归属与模型调用归因
     */
    public FormFillResultVO fill(FormFillRequest req, Long userId) {
        if (req == null) {
            throw new BusinessException("请求不能为空");
        }
        long start = System.currentTimeMillis();

        // 1. 字段定义: 内联优先, 否则按模板(编码/主键)
        FormTemplateEntity template = null;
        List<FormFieldDef> fields;
        if (req.getFields() != null && !req.getFields().isEmpty()) {
            templateService.validate(req.getFields());
            fields = req.getFields();
        } else if (req.getTemplateId() != null) {
            template = templateService.requireById(req.getTemplateId());
            fields = templateService.fieldsOf(template);
        } else if (StringUtils.hasText(req.getTemplateCode())) {
            template = templateService.requireByCode(req.getTemplateCode());
            fields = templateService.fieldsOf(template);
        } else {
            throw new BusinessException("请选择表单模板, 或直接传入字段定义");
        }

        // 2. 素材 → 文本
        String inputType = resolveInputType(req.getInputType());
        String text = extractText(req, inputType, userId);
        boolean truncated = text.length() > FormFillConst.MAX_INPUT_CHARS;
        if (truncated) {
            text = text.substring(0, FormFillConst.MAX_INPUT_CHARS);
        }

        // 3. 建任务: 先落库拿到 id, 作为模型调用的业务追踪标识
        FormFillTaskEntity task = new FormFillTaskEntity();
        task.setUserId(userId);
        task.setTemplateId(template == null ? null : template.getId());
        task.setTemplateCode(template == null ? null : template.getCode());
        task.setTemplateName(template == null ? "内联字段定义" : template.getName());
        task.setInputType(inputType);
        task.setInputText(text);
        task.setStatus(FormFillConst.STATUS_PENDING);
        task.setCostMs(0);
        task.setTokenUsed(0);
        task.setCreateTime(LocalDateTime.now());
        taskMapper.insert(task);

        // 4. 代码预提取: 固定格式/固定锚点的字段不进模型, 从源头削减输出量
        Map<String, FieldCodeExtractor.Hit> codeHits = FieldCodeExtractor.extract(fields, text);
        List<FormFieldDef> modelFields = fields.stream()
                .filter(f -> !codeHits.containsKey(f.getKey()))
                .toList();
        log.info("[智能填表] 任务 {} 代码预提取: 命中 {} 个, 交给模型 {} 个 {}",
                task.getId(), codeHits.size(), modelFields.size(),
                modelFields.stream().map(FormFieldDef::getKey).toList());

        // 5. 结构化抽取 + 6. 字段判定
        try {
            Map<String, Object> obj = new LinkedHashMap<>();
            Map<String, String> evidence = new LinkedHashMap<>();
            String strategy = "CODE";
            List<String> failures = List.of();

            if (!modelFields.isEmpty()) {
                FormSchemaBuilder.Prepared prepared = FormSchemaBuilder.prepare(modelFields, text);
                log.info("[智能填表] 任务 {} 模型输入: 字段 {} 个, 素材 {} 字, 提示词 {} 字",
                        task.getId(), modelFields.size(), text.length(), prepared.prompt().length());
                StructuredOutputService.FallbackResult<Map> result = structuredOutputService
                        .extractWithFallback(prepared.prompt(), prepared.target());
                obj.putAll(FormSchemaBuilder.asMap(result.value()));
                evidence.putAll(FormSchemaBuilder.parseEvidence(obj.get(FormSchemaBuilder.EVIDENCE_KEY)));
                strategy = result.usedStrategy().name();
                failures = result.failures();
                log.info("[智能填表] 任务 {} 依据解析: {} 条, key 样例 {}",
                        task.getId(), evidence.size(), evidence.keySet().stream().limit(8).toList());
            }

            // 代码命中的值注入结果: 原文片段天然可逐字回查, 走与模型值相同的校验路径
            codeHits.forEach((key, hit) -> {
                obj.put(key, hit.value());
                evidence.put(key, hit.source());
            });
            // 依据整批缺失(降级到纯提示词时常见): 不能据此判幻觉, 统一降级为待确认
            boolean evidenceAvailable = !evidence.isEmpty();

            List<FieldResultVO> results = new ArrayList<>(fields.size());
            for (FormFieldDef field : fields) {
                results.add(judge(field, obj, evidence, text, evidenceAvailable));
            }
            // 跨字段一致性: 每个字段单独通过, 不代表整体自洽(如 开始日期 > 结束日期)
            applyCrossFieldRules(fields, results);

            int costMs = (int) (System.currentTimeMillis() - start);
            task.setStatus(FormFillConst.STATUS_EXTRACTED);
            task.setFieldJson(FormFillJsonSupport.write(results));
            task.setStrategy(strategy + "(code=" + codeHits.size() + ")");
            task.setCostMs(costMs);
            task.setUpdateTime(LocalDateTime.now());
            taskMapper.updateById(task);

            FormFillResultVO vo = taskConverter.toResultVO(task, results);
            vo.setFields(fields);
            vo.setFailures(failures);

            long filled = results.stream().filter(r -> StringUtils.hasText(r.getValue())).count();
            log.info("[智能填表] 任务 {} 抽取完成: 字段 {} 个, 命中 {} 个, 策略 {}, 耗时 {}ms",
                    task.getId(), fields.size(), filled, strategy, costMs);
            if (truncated) {
                log.warn("[智能填表] 任务 {} 素材超过 {} 字已截断, 可能影响末尾字段抽取",
                        task.getId(), FormFillConst.MAX_INPUT_CHARS);
            }
            return vo;
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            task.setStatus(FormFillConst.STATUS_FAILED);
            task.setErrorMsg(msg.length() > 490 ? msg.substring(0, 490) : msg);
            task.setCostMs((int) (System.currentTimeMillis() - start));
            task.setUpdateTime(LocalDateTime.now());
            taskMapper.updateById(task);
            log.warn("[智能填表] 任务 {} 抽取失败: {}", task.getId(), msg);
            throw new BusinessException("抽取失败: " + msg);
        }
    }

    /**
     * 单字段判定: 值 + 依据 → 状态 / 置信度 / 说明。
     * <p>
     * 「有值」不等于「可信」: 必须能在素材里逐字找到依据, 否则视为模型幻觉直接丢弃。
     * 这是通用场景下最便宜的防幻觉手段 —— 没有出处的字段一律不进表单。
     */
    private FieldResultVO judge(FormFieldDef def, Map<String, Object> obj,
                                Map<String, String> evidence, String text, boolean evidenceAvailable) {
        String rawValue = FormSchemaBuilder.valueOf(obj, def.getKey());
        String source = evidence.get(def.getKey());

        FieldResultVO vo = new FieldResultVO();
        vo.setKey(def.getKey());
        vo.setLabel(def.getLabel());
        vo.setType(def.typeOf());
        vo.setFormat(def.formatOf());
        vo.setRequired(def.isRequired());
        vo.setOptions(def.getOptions());
        vo.setSource(source);

        if (!StringUtils.hasText(rawValue)) {
            return mark(vo, "", 0.0, FormFillConst.FIELD_EMPTY, null);
        }
        if (!evidenceAvailable) {
            // 模型整批没给依据: 保留值, 但明确要求人工核对
            FieldNormalizer.Normalized normalized = FieldNormalizer.normalize(def, rawValue);
            return mark(vo, normalized.value(), FormFillConst.CONFIDENCE_NO_EVIDENCE,
                    FormFillConst.FIELD_NEED_CONFIRM, "AI 未返回原文依据, 请对照素材核对");
        }
        if (!FormSchemaBuilder.evidenceInText(source, text)) {
            // 依据串对不上 ≠ 编造: 模型常把片段改写成「合同编号：HT-2026-0001」这类带标签的形态,
            // 或用中文 label 当 key。只要抽取值本身能在素材里找到, 就不是幻觉 —— 保留值并降级
            // 为待确认交人工核对, 而不是把明明有出处的值清空(那样 28 个字段会全军覆没)。
            FieldNormalizer.Normalized normalized = FieldNormalizer.normalize(def, rawValue);
            if (FormSchemaBuilder.valueInText(rawValue, text)) {
                return mark(vo, normalized.value(), FormFillConst.CONFIDENCE_CONFIRM,
                        FormFillConst.FIELD_NEED_CONFIRM, "原文依据未能逐字匹配, 请核对");
            }
            return mark(vo, "", 0.0, FormFillConst.FIELD_DROPPED,
                    "抽取值在素材中找不到原文依据, 已丢弃(防编造)");
        }
        FieldNormalizer.Normalized normalized = FieldNormalizer.normalize(def, rawValue);
        if (!normalized.ok() || normalized.needConfirm()) {
            return mark(vo, normalized.value(), FormFillConst.CONFIDENCE_CONFIRM,
                    FormFillConst.FIELD_NEED_CONFIRM,
                    normalized.message() == null ? "需人工确认" : normalized.message());
        }
        double confidence = "enum".equals(def.typeOf())
                ? FormFillConst.CONFIDENCE_ENUM : FormFillConst.CONFIDENCE_AUTO;
        return mark(vo, normalized.value(), confidence, FormFillConst.FIELD_AUTO, null);
    }

    /**
     * 跨字段规则二次校验。
     * <p>
     * 与单字段校验拆成两个阶段的原因: 跨字段规则依赖其他字段的抽取结果,
     * 必须在全部字段判完之后才能评估。不通过时把字段降级为「待确认」而不是直接丢值,
     * 因为很可能只是某一侧抽错, 人工改一个值就能同时满足两边。
     */
    private void applyCrossFieldRules(List<FormFieldDef> fields, List<FieldResultVO> results) {
        Map<String, String> values = new LinkedHashMap<>();
        for (FieldResultVO r : results) {
            if (StringUtils.hasText(r.getValue())) {
                values.put(r.getKey(), r.getValue());
            }
        }
        Map<String, String> errors = FormRuleValidator.validateCrossFields(fields, values);
        if (errors.isEmpty()) {
            return;
        }
        for (FieldResultVO r : results) {
            String error = errors.get(r.getKey());
            if (error == null
                    || FormFillConst.FIELD_EMPTY.equals(r.getStatus())
                    || FormFillConst.FIELD_DROPPED.equals(r.getStatus())) {
                continue;
            }
            double current = r.getConfidence() == null ? FormFillConst.CONFIDENCE_CONFIRM : r.getConfidence();
            r.setStatus(FormFillConst.FIELD_NEED_CONFIRM);
            r.setConfidence(Math.min(current, FormFillConst.CONFIDENCE_CONFIRM));
            r.setMessage(r.getMessage() == null ? error : r.getMessage() + "; " + error);
        }
    }

    /**
     * 取任务对应的字段定义(用于确认阶段的跨字段校验)。
     * <p>
     * 模板可能已被删除或改为其它结构, 此时跳过跨字段校验而不是阻塞确认 ——
     * 历史任务的处理优先级高于新增的约束。
     */
    private List<FormFieldDef> fieldsOfTask(FormFillTaskEntity task) {
        if (task.getTemplateId() == null) {
            return List.of();
        }
        try {
            return templateService.fieldsOf(templateService.requireById(task.getTemplateId()));
        } catch (Exception e) {
            log.warn("[智能填表] 任务 {} 取模板 {} 字段失败, 跳过跨字段校验: {}",
                    task.getId(), task.getTemplateId(), e.getMessage());
            return List.of();
        }
    }

    /** 统一的字段结果落值, 避免各处重复 set */
    private FieldResultVO mark(FieldResultVO vo, String value, double confidence, String status, String message) {
        vo.setValue(value);
        vo.setConfidence(confidence);
        vo.setStatus(status);
        vo.setMessage(message);
        return vo;
    }

    // ====================== 确认 / 取消 ======================

    /**
     * 人工确认: 以用户提交值为准, 同时保留 AI 原始抽取信息用于回溯。
     */
    @Transactional(rollbackFor = Exception.class)
    public FormFillResultVO confirm(Long taskId, Map<String, String> values, Long userId) {
        FormFillTaskEntity task = requireTask(taskId, userId);
        if (!FormFillConst.STATUS_EXTRACTED.equals(task.getStatus())) {
            throw new BusinessException("该任务当前状态不可确认: " + task.getStatus());
        }
        List<FieldResultVO> results = FormFillJsonSupport.readResults(task.getFieldJson());
        Map<String, String> finalValues = new LinkedHashMap<>();

        for (FieldResultVO field : results) {
            String submitted = values == null ? null : values.get(field.getKey());
            String value = (submitted == null ? field.getValue() : submitted);
            value = value == null ? "" : value.trim();
            if (Boolean.TRUE.equals(field.getRequired()) && value.isEmpty()) {
                throw new BusinessException("请填写必填字段: " + field.getLabel());
            }
            finalValues.put(field.getKey(), value);
            if (!value.equals(field.getValue() == null ? "" : field.getValue())) {
                field.setValue(value);
                field.setStatus(FormFillConst.FIELD_MODIFIED);
                field.setConfidence(FormFillConst.CONFIDENCE_MANUAL);
                field.setMessage("已人工修正");
            }
        }

        // 跨字段一致性: 人工修正后同样要再校验一次, 否则「A > B」会被写进最终结果
        List<FormFieldDef> fields = fieldsOfTask(task);
        if (!fields.isEmpty()) {
            Map<String, String> crossErrors = FormRuleValidator.validateCrossFields(fields, finalValues);
            if (!crossErrors.isEmpty()) {
                throw new BusinessException(crossErrors.values().iterator().next());
            }
        }

        task.setStatus(FormFillConst.STATUS_CONFIRMED);
        task.setResultJson(FormFillJsonSupport.write(finalValues));
        task.setFieldJson(FormFillJsonSupport.write(results));
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(task);

        log.info("[智能填表] 任务 {} 已确认, 字段 {} 个", taskId, finalValues.size());
        return taskConverter.toResultVO(task, results);
    }

    /** 取消任务(已确认的不可取消) */
    public void cancel(Long taskId, Long userId) {
        FormFillTaskEntity task = requireTask(taskId, userId);
        if (FormFillConst.STATUS_CONFIRMED.equals(task.getStatus())) {
            throw new BusinessException("已确认的任务不能取消");
        }
        task.setStatus(FormFillConst.STATUS_CANCELLED);
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(task);
    }

    // ====================== 查询 ======================

    /**
     * 任务分页: 普通用户仅自己的, admin 可看全部。
     */
    public IPage<FormFillTaskVO> list(int page, int size, String status, String keyword, Long userId) {
        boolean admin = StpUtil.hasRole("admin");
        LambdaQueryWrapper<FormFillTaskEntity> wrapper = new LambdaQueryWrapper<FormFillTaskEntity>()
                .eq(!admin, FormFillTaskEntity::getUserId, userId)
                .eq(StringUtils.hasText(status), FormFillTaskEntity::getStatus, status)
                .like(StringUtils.hasText(keyword), FormFillTaskEntity::getTemplateName, keyword)
                .orderByDesc(FormFillTaskEntity::getId);
        Page<FormFillTaskEntity> result = taskMapper.selectPage(new Page<>(page, size), wrapper);
        return result.convert(taskConverter::toVO);
    }

    /**
     * 已确认数据分页(数据查询页)。
     * <p>
     * 只取 CONFIRMED, 按模板过滤, 关键字对 result_json 做全字段模糊匹配 ——
     * 模板字段是运行时数据, 无法为每个字段建索引, 这是通用场景下最实用的折中。
     *
     * @param templateCode 模板编码(为空则跨模板查询)
     * @param keyword      关键字(匹配任一字段的确认值)
     */
    public IPage<FormFillRecordVO> records(String templateCode, String keyword,
                                           int page, int size, Long userId) {
        boolean admin = StpUtil.hasRole("admin");
        LambdaQueryWrapper<FormFillTaskEntity> wrapper = new LambdaQueryWrapper<FormFillTaskEntity>()
                .eq(FormFillTaskEntity::getStatus, FormFillConst.STATUS_CONFIRMED)
                .eq(StringUtils.hasText(templateCode), FormFillTaskEntity::getTemplateCode, templateCode)
                .like(StringUtils.hasText(keyword), FormFillTaskEntity::getResultJson, keyword)
                .eq(!admin, FormFillTaskEntity::getUserId, userId)
                .orderByDesc(FormFillTaskEntity::getUpdateTime);
        return taskMapper.selectPage(new Page<>(page, size), wrapper).convert(taskConverter::toRecordVO);
    }

    /**
     * 任务详情: 含原文与字段明细, 用于复盘与二次确认。
     */
    public FormFillResultVO detail(Long taskId, Long userId) {
        FormFillTaskEntity task = requireTask(taskId, userId);
        FormFillResultVO vo = taskConverter.toResultVO(task);
        // 模板可能已被删除, 此时仅展示 field_json 里保存的字段元信息
        if (task.getTemplateId() != null) {
            try {
                FormTemplateEntity template = templateService.requireById(task.getTemplateId());
                vo.setFields(templateService.fieldsOf(template));
            } catch (BusinessException e) {
                log.info("[智能填表] 任务 {} 关联模板已删除, 使用字段快照展示", taskId);
            }
        }
        return vo;
    }

    // ====================== 内部工具 ======================

    /** 归属校验: 非 admin 只能操作自己的任务 */
    private FormFillTaskEntity requireTask(Long taskId, Long userId) {
        FormFillTaskEntity task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("任务不存在: " + taskId);
        }
        if (!StpUtil.hasRole("admin") && !userId.equals(task.getUserId())) {
            throw new BusinessException(403, "无权访问该任务");
        }
        return task;
    }

    /** 素材类型归一化(非法/缺省按文本处理) */
    private String resolveInputType(String inputType) {
        if (!StringUtils.hasText(inputType)) {
            return FormFillConst.INPUT_TEXT;
        }
        String type = inputType.trim().toUpperCase();
        return FormFillConst.INPUT_IMAGE.equals(type) ? FormFillConst.INPUT_IMAGE : FormFillConst.INPUT_TEXT;
    }

    /** 素材 → 文本: 图片走 VL 转录, 文本直接返回 */
    private String extractText(FormFillRequest req, String inputType, Long userId) {
        if (FormFillConst.INPUT_IMAGE.equals(inputType)) {
            return imageReader.read(req.getImageBase64(), req.getImageMime(),
                    "formfill:image:" + userId, userId);
        }
        if (!StringUtils.hasText(req.getContent())) {
            throw new BusinessException("素材内容不能为空");
        }
        return req.getContent().trim();
    }
}
