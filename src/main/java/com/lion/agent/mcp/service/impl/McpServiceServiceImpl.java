package com.lion.agent.mcp.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lion.agent.ai.observability.LlmCallContext;
import com.lion.agent.common.PageResult;
import com.lion.agent.common.exception.BusinessException;
import com.lion.agent.mcp.converter.McpServiceConverter;
import com.lion.agent.mcp.dto.McpServiceDTO;
import com.lion.agent.mcp.entity.McpServiceEntity;
import com.lion.agent.mcp.mapper.McpServiceMapper;
import com.lion.agent.mcp.patrol.McpHealthPatrolService;
import com.lion.agent.mcp.registry.McpClientRegistry;
import com.lion.agent.mcp.service.McpServiceService;
import com.lion.agent.mcp.vo.McpServiceVO;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpServiceServiceImpl implements McpServiceService {

    private final McpServiceMapper mapper;
    private final McpServiceConverter converter;
    private final McpClientRegistry registry;
    /** 巡检服务: @ConditionalOnProperty 装配, 巡检总开关关闭时为 null, 用 Provider 安全获取 */
    private final ObjectProvider<McpHealthPatrolService> patrolProvider;

    /**
     * 示例参数生成用的 LLM。用 @Resource 按 bean 名注入, 因为 Lombok 的
     * {@code @RequiredArgsConstructor} 无法把 {@code @Qualifier} 透传到生成的构造器参数。
     */
    @Resource(name = "openAiChatModel")
    private ChatModel chatModel;

    private static final String SAMPLE_ARGS_SYSTEM_PROMPT = """
            你是 MCP 工具调试数据生成器。根据工具的 JSON Schema, 生成一组可直接用于测试演示的真实业务参数值。
            严格要求:
            1. 只输出一个 JSON 对象, 不要 markdown 代码块、不要任何解释文字。
            2. 必须覆盖 required 里的全部字段, 并尽量覆盖其它 properties。
            3. 值类型以 schema 的 type 为准: string 给符合描述语义的字符串, integer/number 给数字,
               boolean 给 true/false, array 给 1~3 个元素, object 给嵌套对象; enum 只能取枚举值之一。
            4. 优先参考 description / format 中的约束: 车牌号用真实格式(如 "京A12345"), 时间用
               "yyyy-MM-dd HH:mm:ss" 且开始早于结束, 人名/地名/编号等用合乎常识的值。
            5. 不要输出空字符串、0、null、"string"、"xxx" 等占位值; 敏感字段用格式合法但明显虚构的值。
            6. 若 description 与 type 冲突, 一律以 type 为准(例如 type=integer 而描述是颜色清单, 就给一个合理数字)。
            """;

    @Override
    public PageResult<McpServiceVO> page(String keyword, String category, String status, long page, long size) {
        LambdaQueryWrapper<McpServiceEntity> qw = new LambdaQueryWrapper<McpServiceEntity>()
                .and(StringUtils.hasText(keyword), w -> w.like(McpServiceEntity::getName, keyword)
                        .or().like(McpServiceEntity::getCode, keyword)
                        .or().like(McpServiceEntity::getDescription, keyword)
                        .or().like(McpServiceEntity::getProvider, keyword))
                .eq(StringUtils.hasText(category), McpServiceEntity::getCategory, category)
                .eq(StringUtils.hasText(status), McpServiceEntity::getStatus, status)
                .orderByDesc(McpServiceEntity::getCreateTime);
        Page<McpServiceEntity> p = mapper.selectPage(Page.of(page, size), qw);
        List<McpServiceVO> records = p.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(p.getTotal(), records);
    }

    @Override
    public List<Map<String, Object>> categories() {
        List<McpServiceEntity> all = mapper.selectList(
                new LambdaQueryWrapper<McpServiceEntity>().select(
                        McpServiceEntity::getId, McpServiceEntity::getCategory));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (McpServiceEntity e : all) {
            String c = StringUtils.hasText(e.getCategory()) ? e.getCategory() : "其他";
            counts.merge(c, 1, Integer::sum);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Object> allItem = new LinkedHashMap<>();
        allItem.put("name", "全部");
        allItem.put("count", all.size());
        result.add(allItem);
        counts.forEach((name, count) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("count", count);
            result.add(m);
        });
        return result;
    }

    @Override
    public McpServiceVO get(Long id) {
        return toVO(require(id));
    }

    @Override
    @Transactional
    public Long create(McpServiceDTO dto) {
        checkUnique(dto.getName(), dto.getCode(), null);
        McpServiceEntity e = apply(dto, new McpServiceEntity(), Map.of());
        e.setStatus("untested");
        e.setToolCount(0);
        e.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        e.setPatrolEnabled(dto.getPatrolEnabled() == null ? 1 : dto.getPatrolEnabled());
        e.setConsecutiveFailures(0);
        e.setCreateBy(currentUserId());
        e.setCreateTime(LocalDateTime.now());
        e.setUpdateTime(e.getCreateTime());
        validateConnectionConfig(e);
        mapper.insert(e);
        log.info("[MCP服务] 注册成功: {}({}), transport={}", e.getName(), e.getCode(), e.getTransport());
        return e.getId();
    }

    @Override
    @Transactional
    public void update(Long id, McpServiceDTO dto) {
        McpServiceEntity old = require(id);
        checkUnique(dto.getName(), dto.getCode(), id);
        Map<String, String> oldHeaders = registry.decryptHeaders(old.getHeadersCipher());
        McpServiceEntity e = apply(dto, old, oldHeaders);
        e.setUpdateTime(LocalDateTime.now());
        validateConnectionConfig(e);
        mapper.updateById(e);
        // 配置变了: 断开旧连接, 下次按新配置重连; 状态回到未测试并清零失败计数
        registry.invalidate(id);
        mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getId, id)
                .set(McpServiceEntity::getStatus, "untested")
                .set(McpServiceEntity::getConsecutiveFailures, 0));
        log.info("[MCP服务] 更新成功: {}({})", e.getName(), e.getCode());
    }

    @Override
    @Transactional
    public void delete(Long id) {
        McpServiceEntity e = require(id);
        registry.invalidate(id);
        mapper.deleteById(id);
        log.info("[MCP服务] 删除成功: {}({})", e.getName(), e.getCode());
    }

    @Override
    public void toggle(Long id) {
        McpServiceEntity e = require(id);
        int next = e.getEnabled() != null && e.getEnabled() == 1 ? 0 : 1;
        LambdaUpdateWrapper<McpServiceEntity> uw = new LambdaUpdateWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getId, id)
                .set(McpServiceEntity::getEnabled, next)
                .set(McpServiceEntity::getUpdateTime, LocalDateTime.now());
        if (next == 1) {
            // 重新启用: 旧巡检计数带病上岗没有意义, 状态回到未测试
            uw.set(McpServiceEntity::getStatus, "untested")
                    .set(McpServiceEntity::getConsecutiveFailures, 0);
        }
        mapper.update(null, uw);
        registry.invalidate(id);
        log.info("[MCP服务] {}({}) 已{}", e.getName(), e.getCode(), next == 1 ? "启用" : "停用");
    }

    @Override
    public Map<String, Object> test(Long id) {
        McpServiceEntity e = require(id);
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            McpClientRegistry.TestResult t = registry.test(e);
            mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                    .eq(McpServiceEntity::getId, id)
                    .set(McpServiceEntity::getStatus, "ok")
                    .set(McpServiceEntity::getToolCount, t.toolCount())
                    .set(McpServiceEntity::getLastError, null)
                    .set(McpServiceEntity::getLastTestTime, LocalDateTime.now()));
            registry.invalidate(id);
            result.put("success", true);
            result.put("toolCount", t.toolCount());
            result.put("durationMs", t.durationMs());
            result.put("tools", t.tools());
        } catch (Exception ex) {
            String msg = friendlyError(ex);
            log.warn("[MCP服务] 连通测试失败 id={}, code={}", id, e.getCode(), ex);
            mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                    .eq(McpServiceEntity::getId, id)
                    .set(McpServiceEntity::getStatus, "fail")
                    .set(McpServiceEntity::getLastError, msg.length() > 500 ? msg.substring(0, 500) : msg)
                    .set(McpServiceEntity::getLastTestTime, LocalDateTime.now()));
            registry.invalidate(id);
            result.put("success", false);
            result.put("error", msg);
        }
        return result;
    }

    @Override
    public Map<String, Object> patrolNow(Long id) {
        McpServiceEntity e = require(id);
        McpHealthPatrolService patrol = patrolProvider.getIfAvailable();
        if (patrol == null) {
            throw new BusinessException("健康巡检未启用(lion.mcp.patrol.enabled=false)");
        }
        return patrol.probeNow(e);
    }

    @Override
    public List<Map<String, Object>> tools(Long id) {
        McpServiceEntity e = require(id);
        try {
            List<Map<String, Object>> tools = registry.listTools(e);
            mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                    .eq(McpServiceEntity::getId, id)
                    .set(McpServiceEntity::getToolCount, tools.size())
                    .set(McpServiceEntity::getStatus, "ok")
                    .set(McpServiceEntity::getLastTestTime, LocalDateTime.now()));
            return tools;
        } catch (Exception ex) {
            String msg = friendlyError(ex);
            log.warn("[MCP服务] 工具列表获取失败 id={}, code={}", id, e.getCode(), ex);
            mapper.update(null, new LambdaUpdateWrapper<McpServiceEntity>()
                    .eq(McpServiceEntity::getId, id)
                    .set(McpServiceEntity::getStatus, "fail")
                    .set(McpServiceEntity::getLastError, msg.length() > 500 ? msg.substring(0, 500) : msg));
            registry.invalidate(id);
            throw new BusinessException("获取工具列表失败: " + msg);
        }
    }

    @Override
    public String callTool(Long id, String toolName, String argumentsJson) {
        return registry.callTool(require(id), toolName, argumentsJson);
    }

    // ==================== 内部 ====================

    /** Entity -> VO: MapStruct 负责基础字段, JSON/解密脱敏字段在此补填 */
    private McpServiceVO toVO(McpServiceEntity e) {
        McpServiceVO vo = converter.toVO(e);
        vo.setCommand(registry.parseList(e.getCommand()));
        vo.setEnv(registry.parseMap(e.getEnvJson()));
        Map<String, String> masked = new LinkedHashMap<>();
        registry.decryptHeaders(e.getHeadersCipher())
                .forEach((k, v) -> masked.put(k, McpServiceVO.mask(v)));
        vo.setHeaders(masked);
        return vo;
    }

    /** DTO -> Entity: MapStruct 负责同名基础字段, JSON/加密字段在此补齐 */
    private McpServiceEntity apply(McpServiceDTO dto, McpServiceEntity e, Map<String, String> oldHeaders) {
        McpServiceEntity base = converter.toEntity(dto);
        base.setId(e.getId());
        base.setStatus(e.getStatus());
        base.setLastError(e.getLastError());
        base.setToolCount(e.getToolCount());
        base.setLastTestTime(e.getLastTestTime());
        base.setCreateBy(e.getCreateBy());
        base.setCreateTime(e.getCreateTime());
        base.setUpdateTime(e.getUpdateTime());
        if (base.getEnabled() == null) {
            base.setEnabled(e.getEnabled() == null ? 1 : e.getEnabled());
        }
        if (base.getPatrolEnabled() == null) {
            base.setPatrolEnabled(e.getPatrolEnabled() == null ? 1 : e.getPatrolEnabled());
        }
        base.setTimeoutSeconds(dto.getTimeoutSeconds() == null ? 60 : dto.getTimeoutSeconds());
        base.setCommand(dto.getCommand() == null || dto.getCommand().isEmpty()
                ? null : registry.toJson(dto.getCommand()));
        base.setEnvJson(dto.getEnv() == null || dto.getEnv().isEmpty()
                ? null : registry.toJson(dto.getEnv()));
        // 脱敏回传的值(****xxxx)表示用户未改动 -> 保留原明文
        Map<String, String> headers = new LinkedHashMap<>();
        if (dto.getHeaders() != null) {
            dto.getHeaders().forEach((k, v) -> {
                String value = v;
                String old = oldHeaders.get(k);
                if (old != null && McpServiceVO.mask(old).equals(v)) {
                    value = old;
                }
                if (StringUtils.hasText(k) && value != null) {
                    headers.put(k, value);
                }
            });
        }
        base.setHeadersCipher(registry.encryptHeaders(headers.isEmpty() ? null : headers));
        return base;
    }

    private void validateConnectionConfig(McpServiceEntity e) {
        if ("stdio".equals(e.getTransport())) {
            if (!StringUtils.hasText(e.getCommand())) {
                throw new BusinessException("stdio 传输必须配置启动命令(command)");
            }
        } else if (!StringUtils.hasText(e.getUrl())) {
            throw new BusinessException("http/websocket 传输必须配置服务地址(url)");
        }
    }

    private void checkUnique(String name, String code, Long excludeId) {
        long nameCount = mapper.selectCount(new LambdaQueryWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getName, name)
                .ne(excludeId != null, McpServiceEntity::getId, excludeId));
        if (nameCount > 0) {
            throw new BusinessException("服务名称已存在: " + name);
        }
        long codeCount = mapper.selectCount(new LambdaQueryWrapper<McpServiceEntity>()
                .eq(McpServiceEntity::getCode, code)
                .ne(excludeId != null, McpServiceEntity::getId, excludeId));
        if (codeCount > 0) {
            throw new BusinessException("服务编码已存在: " + code);
        }
    }

    private McpServiceEntity require(Long id) {
        McpServiceEntity e = mapper.selectById(id);
        if (e == null) {
            throw new BusinessException("MCP 服务不存在: " + id);
        }
        return e;
    }

    @Override
    public Map<String, Object> sampleArgs(String toolName, String description, Map<String, Object> parameters) {
        Map<String, Object> schema = parameters == null ? Map.of() : parameters;
        String userPrompt = "工具名: " + (toolName == null ? "" : toolName)
                + "\n工具描述: " + (description == null ? "" : description)
                + "\n参数 JSON Schema:\n" + JSONUtil.toJsonStr(schema);

        // 阻塞式调用: begin/end 包住, 让这次生成也落 llm_call_log(与 text2sql 一致)
        String memoryId = "chat:mcp-sample:" + (toolName == null ? "unknown" : toolName);
        LlmCallContext.begin(memoryId);
        try {
            ChatRequest request = ChatRequest.builder()
                    .messages(List.of(
                            new SystemMessage(SAMPLE_ARGS_SYSTEM_PROMPT),
                            new UserMessage(userPrompt)))
                    .build();
            String text = chatModel.chat(request).aiMessage().text();
            log.info("[MCP示例参数] 工具={} LLM 输出: {}", toolName, StringUtils.hasText(text) ? text : "<empty>");
            JSONObject generated = JSONUtil.parseObj(extractJsonObject(text));
            return normalizeSample(schema, generated);
        } catch (Exception ex) {
            log.warn("[MCP示例参数] 生成失败: {}", ex.getMessage());
            throw new BusinessException("AI 生成测试数据失败: " + ex.getMessage());
        } finally {
            LlmCallContext.end(memoryId);
        }
    }

    /** 去掉 ```json 代码块包裹与前后废话, 截取第一个完整 JSON 对象 */
    private static String extractJsonObject(String text) {
        if (!StringUtils.hasText(text)) {
            throw new IllegalArgumentException("模型未返回内容");
        }
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl >= 0) s = s.substring(firstNl + 1);
            int fence = s.lastIndexOf("```");
            if (fence >= 0) s = s.substring(0, fence);
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("模型输出中找不到 JSON 对象");
        }
        return s.substring(start, end + 1);
    }

    /**
     * 只保留 Schema 声明的字段, 并按 type 纠正值类型 —— 避免模型照着中文描述
     * 给 integer 字段返回 "蓝色" 这类值导致 MCP 服务端拒收; required 漏字段时补默认值。
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> normalizeSample(Map<String, Object> schema, JSONObject generated) {
        Map<String, Object> result = new LinkedHashMap<>();
        Object rawProps = schema.get("properties");
        if (!(rawProps instanceof Map<?, ?> props) || props.isEmpty()) {
            result.putAll(generated);
            return result;
        }
        props.forEach((k, v) -> {
            String name = String.valueOf(k);
            if (!generated.containsKey(name)) return;
            Map<String, Object> prop = v instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            result.put(name, castByType(prop, generated.get(name)));
        });
        if (schema.get("required") instanceof List<?> required) {
            for (Object r : required) {
                String name = String.valueOf(r);
                if (result.containsKey(name)) continue;
                Object raw = props.get(name);
                Map<String, Object> prop = raw instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                result.put(name, defaultOf(prop));
            }
        }
        return result;
    }

    private static Object castByType(Map<String, Object> prop, Object value) {
        if (value == null) return defaultOf(prop);
        String type = prop.get("type") == null ? "" : String.valueOf(prop.get("type"));
        return switch (type) {
            case "integer" -> value instanceof Number n ? n.longValue() : parseLong(value);
            case "number" -> value instanceof Number n ? n.doubleValue() : parseDouble(value);
            case "boolean" -> value instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(value));
            case "string" -> value instanceof String s ? s : JSONUtil.toJsonStr(value);
            default -> value; // object / array / 未声明类型: 保留模型已生成的结构
        };
    }

    private static Object defaultOf(Map<String, Object> prop) {
        String type = prop.get("type") == null ? "" : String.valueOf(prop.get("type"));
        return switch (type) {
            case "integer" -> 1L;
            case "number" -> 1.0;
            case "boolean" -> true;
            case "array" -> new ArrayList<>();
            case "object" -> new LinkedHashMap<>();
            default -> "";
        };
    }

    private static long parseLong(Object v) {
        try { return Long.parseLong(String.valueOf(v).trim()); } catch (Exception e) { return 1L; }
    }

    private static double parseDouble(Object v) {
        try { return Double.parseDouble(String.valueOf(v).trim()); } catch (Exception e) { return 1.0; }
    }

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception ex) {
            return null;
        }
    }

    private String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        // 注意回退到最深层异常自身的类名(如 UnresolvedAddressException 的 message 为 null,
        // 之前误取最外层类名, 页面只会显示 "RuntimeException")
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }

    /** 拼接整条 cause 链(类名+消息)用于关键词匹配, 避免只看最深层丢失上层上下文 */
    private String chainText(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        while (cur != null && cur.getCause() != cur) {
            sb.append(cur.getClass().getSimpleName()).append(':').append(cur.getMessage()).append(' ');
            cur = cur.getCause();
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /**
     * 把底层网络/协议异常翻译成可操作的中文提示, 页面不再只显示
     * "Received fatal alert: unrecognized_name" 这类 JVM 黑话。原始文本保留在括号内便于运维对照日志。
     */
    private String friendlyError(Throwable t) {
        String raw = rootMessage(t);
        String lower = chainText(t);
        String hint;
        if (lower.contains("unresolvedaddress") || lower.contains("unknownhost") || lower.contains("name or service not known")) {
            hint = "域名无法解析: 地址里的主机名不存在或本机 DNS 不通, 请从 MCP 平台点「复制」核对完整服务地址";
        } else if (lower.contains("unrecognized_name")) {
            hint = "TLS 握手失败: 服务端不识别客户端请求的域名(SNI)。请确认服务地址是从 MCP 平台复制的完整地址; "
                    + "若经代理/网关接入, 检查域名解析与网关 SNI 配置(应急可加 JVM 参数 -Djsse.enableSNIExtension=false)";
        } else if (lower.contains("pkix") || lower.contains("valid certification path") || lower.contains("certificate")) {
            hint = "TLS 证书校验失败: 服务端证书不受信任或与域名不匹配, 请检查证书链、系统时间与 HTTPS 地址";
        } else if (lower.contains("401") || lower.contains("unauthorized")) {
            hint = "鉴权失败(401): 未配置请求头或 API Key 无效。请在页面「编辑」→ 自定义请求头填 "
                    + "{\"Authorization\": \"Bearer <真实 DASHSCOPE_API_KEY>\"} 并保存(占位符需替换成真实密钥)";
        } else if (lower.contains("403") || lower.contains("forbidden")) {
            hint = "鉴权失败(403): API Key 无权访问该 MCP 服务, 请检查密钥是否已开通对应服务权限";
        } else if (lower.contains("404")) {
            hint = "服务地址不存在(404): 请核对 MCP 端点路径";
        } else if (lower.contains("neither") && lower.contains("protocol")) {
            hint = "MCP 协议握手失败: 服务端不容忍协议自动探测, 请在表单「MCP 协议版本」显式填写 2025-11-25 后重试";
        } else if (lower.contains("connection refused") || lower.contains("connection reset")) {
            hint = "连接被拒绝/重置: 目标服务未启动、端口不通或被防火墙拦截";
        } else if (lower.contains("timed out") || lower.contains("timeout")) {
            hint = "连接超时: 服务无响应, 可调大「超时(秒)」后重试";
        } else {
            return raw;
        }
        return hint + "（原始: " + raw + "）";
    }
}
