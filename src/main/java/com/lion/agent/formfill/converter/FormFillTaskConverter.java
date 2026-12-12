package com.lion.agent.formfill.converter;

import com.lion.agent.formfill.constant.FormFillConst;
import com.lion.agent.formfill.entity.FormFillTaskEntity;
import com.lion.agent.formfill.pojo.vo.FieldResultVO;
import com.lion.agent.formfill.pojo.vo.FormFillRecordVO;
import com.lion.agent.formfill.pojo.vo.FormFillResultVO;
import com.lion.agent.formfill.pojo.vo.FormFillTaskVO;
import com.lion.agent.formfill.support.FormFillJsonSupport;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 抽取任务 Entity -> VO 转换(MapStruct)。
 * <p>
 * 分工:
 * <ul>
 *   <li>同名字段(status / costMs / strategy / createTime …)由 MapStruct 自动拷贝;</li>
 *   <li>{@code fieldJson} 反序列化、命中统计、预览截断、必填缺失等派生展示字段,
 *       在 {@code @AfterMapping} 中集中计算, 保证列表与详情口径一致。</li>
 * </ul>
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface FormFillTaskConverter {

    /** Entity -> 列表项(命中数/总字段数/素材预览由 after 钩子补) */
    @Mapping(target = "filled", ignore = true)
    @Mapping(target = "total", ignore = true)
    @Mapping(target = "inputPreview", ignore = true)
    FormFillTaskVO toVO(FormFillTaskEntity entity);

    /**
     * Entity -> 抽取结果。
     * <p>
     * {@code fields}(模板字段定义)与 {@code failures}(降级失败原因)不属于任务表字段,
     * 由 Service 按需补充; {@code results/missing} 从 field_json 还原,
     * 因此「确认后再次查看」也能拿到带 MODIFIED 标记的字段明细。
     */
    @Mapping(target = "taskId", source = "id")
    @Mapping(target = "fields", ignore = true)
    @Mapping(target = "results", ignore = true)
    @Mapping(target = "missing", ignore = true)
    @Mapping(target = "failures", ignore = true)
    FormFillResultVO toResultVO(FormFillTaskEntity entity);

    /**
     * Entity -> 已确认数据行。
     * <p>
     * {@code values} 由 {@code result_json} 解析, 列顺序与模板字段一致;
     * 确认时间取 {@code update_time}(确认动作即最后一次状态流转)。
     */
    @Mapping(target = "taskId", source = "id")
    @Mapping(target = "confirmedTime", source = "updateTime")
    @Mapping(target = "values", ignore = true)
    FormFillRecordVO toRecordVO(FormFillTaskEntity entity);

    /**
     * Entity + 字段明细 -> 抽取结果。
     * <p>
     * 用于「刚抽完」与「刚确认」两个场景: 此时 results 是内存中的最新对象(含 MODIFIED 标记),
     * 直接透传比回表再解析更准确, 也少一次反序列化。
     */
    default FormFillResultVO toResultVO(FormFillTaskEntity entity, List<FieldResultVO> results) {
        FormFillResultVO vo = toResultVO(entity);
        vo.setResults(results);
        vo.setMissing(FormFillJsonSupport.missingKeys(results));
        return vo;
    }

    /** 列表派生字段: 命中数、字段总数、素材首行预览 */
    @AfterMapping
    default void fillTaskDerived(FormFillTaskEntity entity, @MappingTarget FormFillTaskVO vo) {
        List<FieldResultVO> results = FormFillJsonSupport.readResults(entity.getFieldJson());
        vo.setTotal(results.size());
        vo.setFilled((int) results.stream().filter(r -> StringUtils.hasText(r.getValue())).count());
        String text = entity.getInputText() == null ? "" : entity.getInputText().replaceAll("\\s+", " ");
        vo.setInputPreview(text.length() > FormFillConst.PREVIEW_CHARS
                ? text.substring(0, FormFillConst.PREVIEW_CHARS) + "..."
                : text);
    }

    /** 详情派生字段: 字段明细与必填缺失清单 */
    @AfterMapping
    default void fillResultDerived(FormFillTaskEntity entity, @MappingTarget FormFillResultVO vo) {
        List<FieldResultVO> results = FormFillJsonSupport.readResults(entity.getFieldJson());
        vo.setResults(results);
        vo.setMissing(FormFillJsonSupport.missingKeys(results));
    }

    /** 数据行派生字段: 确认值按键展开(表格列由模板字段决定) */
    @AfterMapping
    default void fillRecordValues(FormFillTaskEntity entity, @MappingTarget FormFillRecordVO vo) {
        vo.setValues(FormFillJsonSupport.readValues(entity.getResultJson()));
    }
}
