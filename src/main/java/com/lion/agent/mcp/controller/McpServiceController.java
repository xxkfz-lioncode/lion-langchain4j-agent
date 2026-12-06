package com.lion.agent.mcp.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.json.JSONUtil;
import com.lion.agent.common.PageResult;
import com.lion.agent.common.R;
import com.lion.agent.mcp.dto.McpServiceDTO;
import com.lion.agent.mcp.service.McpServiceService;
import com.lion.agent.mcp.vo.McpServiceVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
 * MCP 服务注册管理: 页面化维护任意外部 MCP(增删改查/启停/连通测试/工具发现/直调)。
 * <p>
 * 权限: 读接口(市场浏览/工具查看)所有登录用户可用; 写接口仅 admin —— 新增/编辑/启停/删除
 * 会直接影响对话工具集, 属于管理动作。
 */
@Tag(name = "MCP 服务管理", description = "多 MCP 服务注册与维护(运行时动态生效)")
@RestController
@RequestMapping("/api/mcp-services")
@RequiredArgsConstructor
public class McpServiceController {

    private final McpServiceService service;

    @Operation(summary = "服务列表", description = "关键字/分类/状态筛选 + 分页(市场页数据源)")
    @GetMapping
    public R<PageResult<McpServiceVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "50") long size) {
        return R.ok(service.page(keyword, category, status, page, size));
    }

    @Operation(summary = "分类导航", description = "分类 + 服务数(左侧分类栏)")
    @GetMapping("/categories")
    public R<List<Map<String, Object>>> categories() {
        return R.ok(service.categories());
    }

    @Operation(summary = "服务详情")
    @GetMapping("/{id}")
    public R<McpServiceVO> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @SaCheckRole("admin")
    @Operation(summary = "注册服务")
    @PostMapping
    public R<Long> create(@Valid @RequestBody McpServiceDTO dto) {
        return R.ok(service.create(dto));
    }

    @SaCheckRole("admin")
    @Operation(summary = "编辑服务", description = "配置变更后断开旧连接, 下次按新配置重连")
    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody McpServiceDTO dto) {
        service.update(id, dto);
        return R.ok();
    }

    @SaCheckRole("admin")
    @Operation(summary = "删除服务")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @SaCheckRole("admin")
    @Operation(summary = "启用/停用", description = "停用即刻从对话工具集摘除, 无需重启")
    @PostMapping("/{id}/toggle")
    public R<Void> toggle(@PathVariable Long id) {
        service.toggle(id);
        return R.ok();
    }

    @SaCheckRole("admin")
    @Operation(summary = "连通测试", description = "临时握手 + 工具发现, 结果落库")
    @PostMapping("/{id}/test")
    public R<Map<String, Object>> test(@PathVariable Long id) {
        return R.ok(service.test(id));
    }

    @Operation(summary = "工具列表", description = "含完整 JSON Schema(详情抽屉)")
    @GetMapping("/{id}/tools")
    public R<List<Map<String, Object>>> tools(@PathVariable Long id) {
        return R.ok(service.tools(id));
    }

    @SaCheckRole("admin")
    @Operation(summary = "立即巡检", description = "同步探测一次(ping/临时握手), 结果落库并返回健康状态")
    @PostMapping("/{id}/patrol")
    public R<Map<String, Object>> patrol(@PathVariable Long id) {
        return R.ok(service.patrolNow(id));
    }

    @SaCheckRole("admin")
    @Operation(summary = "直调工具", description = "调试用: 传入工具名与参数对象, 返回执行结果文本")
    @PostMapping("/{id}/tools/{name}/call")
    public R<String> callTool(@PathVariable Long id, @PathVariable String name,
                              @RequestBody(required = false) Map<String, Object> arguments) {
        String json;
        try {
            json = JSONUtil.toJsonStr(arguments == null ? Map.of() : arguments);
        } catch (Exception e) {
            json = "{}";
        }
        return R.ok(service.callTool(id, name, json));
    }

    @SaCheckRole("admin")
    @Operation(summary = "AI 生成工具测试数据", description = "按工具 JSON Schema 用大模型生成一组示例参数, 仅用于调试演示")
    @PostMapping("/sample-args")
    public R<Map<String, Object>> sampleArgs(@RequestBody Map<String, Object> body) {
        Object toolName = body.get("toolName");
        Object description = body.get("description");
        Object rawParameters = body.get("parameters");
        @SuppressWarnings("unchecked")
        Map<String, Object> parameters = rawParameters instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        return R.ok(service.sampleArgs(
                toolName == null ? "" : String.valueOf(toolName),
                description == null ? "" : String.valueOf(description),
                parameters));
    }
}
