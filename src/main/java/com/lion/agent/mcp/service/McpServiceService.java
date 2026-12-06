package com.lion.agent.mcp.service;

import com.lion.agent.common.PageResult;
import com.lion.agent.mcp.dto.McpServiceDTO;
import com.lion.agent.mcp.vo.McpServiceVO;

import java.util.List;
import java.util.Map;

/** MCP 服务注册管理(页面化维护, 运行时动态生效) */
public interface McpServiceService {

    /** 分页/搜索/分类/状态筛选 */
    PageResult<McpServiceVO> page(String keyword, String category, String status, long page, long size);

    /** 分类导航(带计数) */
    List<Map<String, Object>> categories();

    McpServiceVO get(Long id);

    Long create(McpServiceDTO dto);

    void update(Long id, McpServiceDTO dto);

    void delete(Long id);

    /** 启用/停用(停用即刻从对话工具集摘除) */
    void toggle(Long id);

    /** 连通测试: 临时握手 + 工具发现, 结果落库 */
    Map<String, Object> test(Long id);

    /** 工具列表(含完整 JSON Schema) */
    List<Map<String, Object>> tools(Long id);

    /** 直调工具(调试用), argumentsJson 为 JSON 字符串 */
    String callTool(Long id, String toolName, String argumentsJson);

    /** AI 生成调试用示例参数: 按工具 JSON Schema 让大模型产出一组语义合理、类型合法的业务数据 */
    Map<String, Object> sampleArgs(String toolName, String description, Map<String, Object> parameters);

    /** 立即巡检: 同步探测一次(ping/临时握手), 结果落库并返回 { status, consecutiveFailures, error } */
    Map<String, Object> patrolNow(Long id);
}
