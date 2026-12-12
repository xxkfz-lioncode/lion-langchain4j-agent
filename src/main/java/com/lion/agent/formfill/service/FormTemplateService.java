package com.lion.agent.formfill.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lion.agent.ai.formfill.FormRuleValidator;
import com.lion.agent.common.exception.BusinessException;
import com.lion.agent.formfill.constant.FormFillConst;
import com.lion.agent.formfill.converter.FormTemplateConverter;
import com.lion.agent.formfill.entity.FormTemplateEntity;
import com.lion.agent.formfill.mapper.FormTemplateMapper;
import com.lion.agent.formfill.pojo.dto.FieldRule;
import com.lion.agent.formfill.pojo.dto.FormFieldDef;
import com.lion.agent.formfill.pojo.dto.FormTemplateDTO;
import com.lion.agent.formfill.support.FormFillJsonSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 表单模板管理: 模板即「一份字段定义」, 是通用填表唯一的可配置入口。
 * <p>
 * 校验集中在此, 因为字段定义合法性直接决定抽取质量:
 * key 非法会导致模型输出的 JSON 对不上; type 非法会让标准化走错分支;
 * enum 缺 options 则永远无法校验。这些错误必须在保存时拦住, 不能等到抽取时才暴露。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormTemplateService {

    /** 模板编码: 小写字母/数字/下划线/中划线, 2-64 位 */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z0-9_-]{2,64}$");

    /** 字段 key: 字母或下划线开头, 后续字母/数字/下划线, 最长 40 位 */
    private static final Pattern FIELD_KEY_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]{0,39}$");

    /** 支持的格式约束(仅文本类可用, 与基础类型正交; 用 List 保证报错信息里的顺序稳定) */
    private static final List<String> SUPPORTED_FORMATS = List.of(
            "phone", "email", "url", "idcard", "creditcode");

    private final FormTemplateMapper templateMapper;
    private final FormTemplateConverter templateConverter;

    // ====================== 查询 ======================

    /** 模板列表 */
    public List<FormTemplateEntity> list(boolean onlyEnabled) {
        return templateMapper.selectList(new LambdaQueryWrapper<FormTemplateEntity>()
                .eq(onlyEnabled, FormTemplateEntity::getEnabled, 1)
                .orderByAsc(FormTemplateEntity::getId));
    }

    /** 按主键取模板(不存在直接抛业务异常) */
    public FormTemplateEntity requireById(Long id) {
        FormTemplateEntity entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("表单模板不存在: " + id);
        }
        return entity;
    }

    /** 按编码取模板(抽取入口, 需校验启用状态) */
    public FormTemplateEntity requireByCode(String code) {
        FormTemplateEntity entity = templateMapper.selectOne(new LambdaQueryWrapper<FormTemplateEntity>()
                .eq(FormTemplateEntity::getCode, code));
        if (entity == null) {
            throw new BusinessException("表单模板不存在: " + code);
        }
        if (entity.getEnabled() != null && entity.getEnabled() == 0) {
            throw new BusinessException("表单模板已停用: " + code);
        }
        return entity;
    }

    /** 解析并校验模板字段定义 */
    public List<FormFieldDef> fieldsOf(FormTemplateEntity entity) {
        return parseFields(entity.getFieldsJson());
    }

    /** 解析字段定义 JSON(失败转为业务异常, 避免把反序列化栈抛给前端) */
    public List<FormFieldDef> parseFields(String json) {
        if (!StringUtils.hasText(json)) {
            throw new BusinessException("字段定义不能为空");
        }
        List<FormFieldDef> fields;
        try {
            fields = FormFillJsonSupport.readFields(json);
        } catch (Exception e) {
            throw new BusinessException("字段定义 JSON 解析失败: " + e.getMessage());
        }
        validate(fields);
        return fields;
    }

    // ====================== 校验 ======================

    /**
     * 字段定义校验(保存与抽取前各执行一次, 保证运行期不会遇到脏定义)。
     */
    public void validate(List<FormFieldDef> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new BusinessException("至少需要一个字段");
        }
        if (fields.size() > FormFillConst.MAX_TEMPLATE_FIELDS) {
            throw new BusinessException("单表单字段数不能超过 " + FormFillConst.MAX_TEMPLATE_FIELDS
                    + " 个, 当前 " + fields.size());
        }
        Set<String> keys = new HashSet<>(fields.size());
        for (FormFieldDef field : fields) {
            // 兼容旧定义: type=phone/email 与单条 pattern 都先迁移成新结构, 再校验
            field.migrateLegacyType();
            field.normalizeRules();
            if (!StringUtils.hasText(field.getKey()) || !FIELD_KEY_PATTERN.matcher(field.getKey()).matches()) {
                throw new BusinessException("字段 key 不合法(字母开头, 仅字母数字下划线): " + field.getKey());
            }
            if (!keys.add(field.getKey())) {
                throw new BusinessException("字段 key 重复: " + field.getKey());
            }
            if (!StringUtils.hasText(field.getLabel())) {
                throw new BusinessException("字段 " + field.getKey() + " 缺少展示名");
            }
            if (!FormFieldDef.SUPPORTED_TYPES.contains(field.typeOf())) {
                throw new BusinessException("字段 " + field.getKey() + " 类型不支持: " + field.getType()
                        + ", 可用类型: " + String.join("/", FormFieldDef.SUPPORTED_TYPES)
                        + " (手机号/邮箱等请用 format 表达)");
            }
            String format = field.formatOf();
            if (format != null) {
                if (!SUPPORTED_FORMATS.contains(format)) {
                    throw new BusinessException("字段 " + field.getKey() + " 格式不支持: " + field.getFormat()
                            + ", 可用格式: " + String.join("/", SUPPORTED_FORMATS));
                }
                if (!field.isTextual()) {
                    throw new BusinessException("字段 " + field.getKey() + " 的格式仅适用于 string/text 类型");
                }
            }
            if ("enum".equals(field.typeOf())
                    && (field.getOptions() == null || field.getOptions().size() < 2)) {
                throw new BusinessException("枚举字段 " + field.getKey() + " 至少需要 2 个可选值");
            }
            validateRules(field);
        }
        validateCrossRules(fields);
    }

    /** 单字段规则校验: 保存阶段就把非法配置挡住, 避免运行期才暴露 */
    private void validateRules(FormFieldDef field) {
        for (FieldRule rule : field.rulesOf()) {
            switch (rule.kindOf()) {
                case FieldRule.K_PATTERN -> {
                    String problem = FormRuleValidator.patternProblem(rule.getPattern());
                    if (problem != null) {
                        throw new BusinessException("字段 " + field.getKey() + " 的正则不可用: " + problem);
                    }
                }
                case FieldRule.K_LENGTH -> {
                    if (!field.isTextual()) {
                        throw new BusinessException("字段 " + field.getKey() + " 的长度约束仅适用于 string/text 类型");
                    }
                    Integer min = rule.getMinLength();
                    Integer max = rule.getMaxLength();
                    if (min == null && max == null) {
                        throw new BusinessException("字段 " + field.getKey() + " 的长度约束缺少边界");
                    }
                    if ((min != null && min < 0) || (max != null && max < 1)) {
                        throw new BusinessException("字段 " + field.getKey() + " 的长度边界不合法");
                    }
                    if (min != null && max != null && min > max) {
                        throw new BusinessException("字段 " + field.getKey() + " 的最小长度不能大于最大长度");
                    }
                }
                case FieldRule.K_RANGE -> {
                    String min = rule.getMin();
                    String max = rule.getMax();
                    boolean hasMin = min != null && !min.isBlank();
                    boolean hasMax = max != null && !max.isBlank();
                    if (!hasMin && !hasMax) {
                        throw new BusinessException("字段 " + field.getKey() + " 的取值区间缺少边界");
                    }
                    if (hasMin && !FormRuleValidator.isParsable(min)) {
                        throw new BusinessException("字段 " + field.getKey() + " 的区间下界无法识别: " + min);
                    }
                    if (hasMax && !FormRuleValidator.isParsable(max)) {
                        throw new BusinessException("字段 " + field.getKey() + " 的区间上界无法识别: " + max);
                    }
                    if (hasMin && hasMax
                            && FormRuleValidator.compareValues(min, max) > 0) {
                        throw new BusinessException("字段 " + field.getKey() + " 的区间下界不能大于上界");
                    }
                }
                case FieldRule.K_CROSS -> {
                    String target = rule.getField() == null ? "" : rule.getField().trim();
                    if (target.isEmpty()) {
                        throw new BusinessException("字段 " + field.getKey() + " 的跨字段规则未指定比较字段");
                    }
                    if (target.equals(field.getKey())) {
                        throw new BusinessException("字段 " + field.getKey() + " 的跨字段规则不能引用自身");
                    }
                    String op = rule.getOp() == null ? "" : rule.getOp().trim().toLowerCase();
                    if (!FieldRule.OPS.contains(op)) {
                        throw new BusinessException("字段 " + field.getKey() + " 的跨字段比较符不合法: " + rule.getOp());
                    }
                }
                default -> throw new BusinessException("字段 " + field.getKey() + " 的规则类型不支持: " + rule.getKind());
            }
        }
    }

    /** 跨字段规则: 目标字段必须存在, 且依赖关系不能成环 */
    private void validateCrossRules(List<FormFieldDef> fields) {
        Set<String> keys = new HashSet<>(fields.size());
        for (FormFieldDef f : fields) {
            keys.add(f.getKey());
        }
        for (FormFieldDef field : fields) {
            for (FieldRule rule : field.rulesOf()) {
                if (!FieldRule.K_CROSS.equals(rule.kindOf())) {
                    continue;
                }
                String target = rule.getField() == null ? "" : rule.getField().trim();
                if (!keys.contains(target)) {
                    throw new BusinessException("字段 " + field.getKey() + " 引用了不存在的字段: " + target);
                }
            }
        }
        if (FormRuleValidator.hasCycle(fields)) {
            throw new BusinessException("跨字段约束存在循环依赖(A 依赖 B 且 B 依赖 A), 请调整");
        }
    }

    // ====================== 写操作 ======================

    /** 新增模板 */
    @Transactional(rollbackFor = Exception.class)
    public FormTemplateEntity create(FormTemplateDTO dto, Long userId) {
        validateCode(dto);
        validate(dto.getFields());
        long exists = templateMapper.selectCount(new LambdaQueryWrapper<FormTemplateEntity>()
                .eq(FormTemplateEntity::getCode, dto.getCode().trim()));
        if (exists > 0) {
            throw new BusinessException("模板编码已存在: " + dto.getCode());
        }

        FormTemplateEntity entity = templateConverter.toEntity(dto);
        entity.setCode(dto.getCode().trim());
        entity.setName(dto.getName().trim());
        entity.setCategory(StringUtils.hasText(dto.getCategory()) ? dto.getCategory().trim() : "通用");
        entity.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        entity.setCreateBy(userId);
        entity.setCreateTime(LocalDateTime.now());
        templateMapper.insert(entity);

        log.info("[智能填表] 新增模板 {} ({}), 字段数 {}",
                entity.getCode(), entity.getName(), dto.getFields().size());
        return entity;
    }

    /**
     * 修改模板。
     * <p>
     * 所有模板一视同仁, 不做「内置/自定义」区分; 唯一不可变的是编码 {@code code},
     * 因为它被调用方当作稳定标识使用。
     */
    @Transactional(rollbackFor = Exception.class)
    public FormTemplateEntity update(Long id, FormTemplateDTO dto) {
        FormTemplateEntity entity = requireById(id);
        validate(dto.getFields());

        if (StringUtils.hasText(dto.getName())) {
            entity.setName(dto.getName().trim());
        }
        if (StringUtils.hasText(dto.getCategory())) {
            entity.setCategory(dto.getCategory().trim());
        }
        entity.setDescription(dto.getDescription());
        entity.setFieldsJson(FormFillJsonSupport.write(dto.getFields()));
        if (dto.getEnabled() != null) {
            entity.setEnabled(dto.getEnabled());
        }
        entity.setUpdateTime(LocalDateTime.now());
        templateMapper.updateById(entity);
        return entity;
    }

    /** 删除模板(历史任务不受影响: 任务里存的是字段与模板名快照) */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        FormTemplateEntity entity = requireById(id);
        templateMapper.deleteById(id);
    }

    /** 复制为自定义模板(想要保留原件再改一份时使用) */
    @Transactional(rollbackFor = Exception.class)
    public FormTemplateEntity copy(Long id, Long userId) {
        FormTemplateEntity source = requireById(id);
        FormTemplateDTO dto = new FormTemplateDTO();
        dto.setCode(source.getCode() + "_copy" + System.currentTimeMillis() % 10000);
        dto.setName(source.getName() + " 副本");
        dto.setCategory(source.getCategory());
        dto.setDescription(source.getDescription());
        dto.setFields(parseFields(source.getFieldsJson()));
        return create(dto, userId);
    }

    // ====================== 内部工具 ======================

    /** 编码与名称校验(新增场景) */
    private void validateCode(FormTemplateDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getCode())
                || !CODE_PATTERN.matcher(dto.getCode().trim()).matches()) {
            throw new BusinessException("模板编码不合法(小写字母/数字/下划线/中划线, 2-64 位)");
        }
        if (!StringUtils.hasText(dto.getName())) {
            throw new BusinessException("模板名称不能为空");
        }
    }
}
