package com.lion.agent.formfill.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lion.agent.common.R;
import com.lion.agent.formfill.converter.FormTemplateConverter;
import com.lion.agent.formfill.pojo.dto.FormFillConfirmRequest;
import com.lion.agent.formfill.pojo.dto.FormFillRequest;
import com.lion.agent.formfill.pojo.dto.FormTemplateDTO;
import com.lion.agent.formfill.pojo.vo.FormFillRecordVO;
import com.lion.agent.formfill.pojo.vo.FormFillResultVO;
import com.lion.agent.formfill.pojo.vo.FormFillTaskVO;
import com.lion.agent.formfill.pojo.vo.FormTemplateVO;
import com.lion.agent.common.util.UserContextUtils;
import com.lion.agent.formfill.service.FormFillService;
import com.lion.agent.formfill.service.FormTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 智能填表接口。
 * <p>
 * 读写分离: 使用类接口(抽取/确认/历史)所有登录用户可用;
 * 模板写接口(新增/修改/删除/复制)仅 admin。鉴权由 Sa-Token 拦截器统一处理。
 */
@Tag(name = "智能填表", description = "任意表单 + 多源素材 → 结构化字段(抽取/确认/模板管理)")
@Slf4j
@RestController
@RequestMapping("/api/form-fill")
@RequiredArgsConstructor
public class FormFillController {

    private final FormFillService formFillService;
    private final FormTemplateService templateService;
    private final FormTemplateConverter templateConverter;

    // ====================== 模板 ======================

    @Operation(summary = "模板列表", description = "includeDisabled=true 时含停用模板(管理用)")
    @GetMapping("/templates")
    public R<List<FormTemplateVO>> templates(@RequestParam(defaultValue = "false") boolean includeDisabled) {
        Map<String, Long> counts = formFillService.confirmedCountByTemplate(UserContextUtils.currentUserId());
        List<FormTemplateVO> list = templateService.list(!includeDisabled).stream()
                .map(templateConverter::toVO)
                .peek(vo -> vo.setRecordCount(counts.getOrDefault(vo.getCode(), 0L).intValue()))
                .toList();
        return R.ok(list);
    }

    @Operation(summary = "新增模板(admin)")
    @SaCheckRole("admin")
    @PostMapping("/templates")
    public R<FormTemplateVO> createTemplate(@RequestBody FormTemplateDTO dto) {
        return R.ok(templateConverter.toVO(templateService.create(dto, UserContextUtils.currentUserId())));
    }

    @Operation(summary = "修改模板(admin)", description = "所有模板均可修改, 编码不可变")
    @SaCheckRole("admin")
    @PutMapping("/templates/{id}")
    public R<FormTemplateVO> updateTemplate(@PathVariable Long id, @RequestBody FormTemplateDTO dto) {
        return R.ok(templateConverter.toVO(templateService.update(id, dto)));
    }

    @Operation(summary = "删除模板(admin, 仅自定义模板)")
    @SaCheckRole("admin")
    @DeleteMapping("/templates/{id}")
    public R<Void> deleteTemplate(@PathVariable Long id) {
        templateService.delete(id);
        return R.ok();
    }

    @Operation(summary = "复制模板(admin)", description = "复制为新的自定义模板, 原件不受影响")
    @SaCheckRole("admin")
    @PostMapping("/templates/{id}/copy")
    public R<FormTemplateVO> copyTemplate(@PathVariable Long id) {
        return R.ok(templateConverter.toVO(templateService.copy(id, UserContextUtils.currentUserId())));
    }

    // ====================== 抽取 ======================

    @Operation(summary = "抽取字段", description = "传模板编码或内联字段定义 + 素材(文本/图片 base64), 返回字段级结果")
    @PostMapping("/extract")
    public R<FormFillResultVO> extract(@RequestBody FormFillRequest req) {
        return R.ok(formFillService.fill(req, UserContextUtils.currentUserId()));
    }

    @Operation(summary = "确认填表结果", description = "提交人工确认后的值, 落库为最终结果")
    @PostMapping("/tasks/{taskId}/confirm")
    public R<FormFillResultVO> confirm(@PathVariable Long taskId, @RequestBody FormFillConfirmRequest req) {
        return R.ok(formFillService.confirm(taskId, req == null ? null : req.getValues(), UserContextUtils.currentUserId()));
    }

    @Operation(summary = "取消任务")
    @PostMapping("/tasks/{taskId}/cancel")
    public R<Void> cancel(@PathVariable Long taskId) {
        formFillService.cancel(taskId, UserContextUtils.currentUserId());
        return R.ok();
    }

    // ====================== 历史 ======================

    @Operation(summary = "任务列表", description = "普通用户仅看自己的, admin 可看全部")
    @GetMapping("/tasks")
    public R<IPage<FormFillTaskVO>> tasks(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int size,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String keyword) {
        return R.ok(formFillService.list(page, Math.min(size, 50), status, keyword, UserContextUtils.currentUserId()));
    }

    @Operation(summary = "已确认数据分页", description = "按模板查询已确认记录, 表格列由模板字段动态决定")
    @GetMapping("/records")
    public R<IPage<FormFillRecordVO>> records(@RequestParam(required = false) String templateCode,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return R.ok(formFillService.records(templateCode, keyword, page, Math.min(size, 100), UserContextUtils.currentUserId()));
    }

    @Operation(summary = "任务详情", description = "含字段级结果与原文, 用于复盘与二次确认")
    @GetMapping("/tasks/{taskId}")
    public R<FormFillResultVO> taskDetail(@PathVariable Long taskId) {
        return R.ok(formFillService.detail(taskId, UserContextUtils.currentUserId()));
    }

    // ====================== 内部工具 ======================

}
