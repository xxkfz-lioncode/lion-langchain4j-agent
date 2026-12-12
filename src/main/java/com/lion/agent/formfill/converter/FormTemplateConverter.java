package com.lion.agent.formfill.converter;

import com.lion.agent.formfill.entity.FormTemplateEntity;
import com.lion.agent.formfill.pojo.dto.FormTemplateDTO;
import com.lion.agent.formfill.pojo.vo.FormTemplateVO;
import com.lion.agent.formfill.support.FormFillJsonSupport;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * 表单模板 Entity/VO/DTO 转换(MapStruct)。
 * <p>
 * 说明:
 * <ul>
 *   <li>{@code fieldsJson} 与 {@code fields} 是「文本 <-> 对象」的业务转换, 不属于字段拷贝,
 *       由 {@link FormFillJsonSupport} 在 expression / after 钩子中完成;</li>
 *   <li>{@code fieldCount} 是展示派生字段, 统一在 {@code @AfterMapping} 里计算,
 *       避免 Controller/Service 重复拼装。</li>
 * </ul>
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface FormTemplateConverter {

    /** Entity -> VO(fields / fieldCount 由 after 钩子补) */
    @Mapping(target = "fields", ignore = true)
    @Mapping(target = "fieldCount", ignore = true)
    FormTemplateVO toVO(FormTemplateEntity entity);

    /**
     * DTO -> Entity(仅新增场景使用: id/创建人/时间由 Service 赋值)。
     * <p>
     * expression 内使用全限定名: MapStruct 不会为 expression 自动补 import。
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "fieldsJson",
            expression = "java(com.lion.agent.formfill.support.FormFillJsonSupport.write(dto.getFields()))")
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    FormTemplateEntity toEntity(FormTemplateDTO dto);

    /** 派生字段: 字段列表、字段数 */
    @AfterMapping
    default void fillDerivedFields(FormTemplateEntity entity, @MappingTarget FormTemplateVO vo) {
        vo.setFields(FormFillJsonSupport.readFieldsQuietly(entity.getFieldsJson()));
        vo.setFieldCount(vo.getFields().size());
    }
}
