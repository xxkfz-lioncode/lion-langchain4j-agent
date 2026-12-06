import request from './request'
import { useAuthStore } from '@/stores/auth'

/**
 * MCP 调试联调 API。
 * <p>
 * 后端 controller: {@code com.lion.agent.controller.McpController}(路径 {@code /api/mcp/**}),
 * 需登录, 鉴权由 Sa-Token 拦截器统一处理。
 */

// ====================== 连接信息 ======================

/**
 * 读取 MCP 连接信息: enabled / url / clientKey / instructions / toolCount。
 * <p>
 * 用于页面顶部状态栏; 即使 MCP 未启用也能调通(返回 toolCount=-1)。
 */
export const getMcpInfo = () => request.get('/api/mcp/info')

// ====================== 工具列表 ======================

/**
 * 列出 MCP 服务端暴露的全部工具: [{ name, description, parameters }, ...]。
 * <p>
 * parameters 字段是完整的 JSON Schema 对象(由 Hutool 在后端还原), 可直接喂给 JSON Viewer。
 */
export const listMcpTools = () => request.get('/api/mcp/tools')

/**
 * 单个工具的参数 Schema, 按名查询。name 需要 URL 编码(浏览器 fetch 会自动处理)。
 */
export const getMcpTool = (name) => request.get(`/api/mcp/tools/${encodeURIComponent(name)}`)

// ====================== 对话(模型侧) ======================

/**
 * 阻塞对话: 让 ManualAssistant 处理消息, 模型可同时调用编程式工具 / Skills / MCP 工具。
 * <p>
 * 响应: {@code { memoryId, reply }}
 *
 * @param {string} message 用户消息
 * @param {string} [memoryId] 上下文隔离 id, 留空按登录用户隔离
 */
export const mcpChat = (message, memoryId) =>
  request.post('/api/mcp/chat', { message, memoryId })

/**
 * SSE 流式对话: 返回原生 axios response, 由调用方处理 ReadableStream。
 * <p>
 * 与 {@code /api/chat/stream} 用法一致: 每行一个 {@code data: <token>}, 结束发 {@code data: [DONE]}。
 *
 * @param {string} message 用户消息(URL 编码后放在 query)
 * @param {string} [memoryId] 上下文隔离 id
 * @param {object} callbacks { onToken, onDone, onError }
 */
export function mcpChatStream(message, memoryId, { onToken, onDone, onError } = {}) {
  const url = `/api/mcp/chat/stream?message=${encodeURIComponent(message)}` +
    (memoryId ? `&memoryId=${encodeURIComponent(memoryId)}` : '')
  // 用原生 fetch 走 SSE: axios 的 fetch adapter 对流式响应处理繁琐,
  // 这里手动读 ReadableStream, 由 token-by-token 的 callback 推给上层
  const baseURL = request.defaults.baseURL || ''
  const auth = useAuthStore()
  const headers = { Accept: 'text/event-stream' }
  if (auth.token) headers.satoken = auth.token
  return fetch(baseURL + url, { method: 'GET', headers }).then(async (resp) => {
    if (!resp.ok || !resp.body) {
      const txt = await resp.text().catch(() => '')
      throw new Error(`SSE 连接失败: ${resp.status} ${txt}`)
    }
    const reader = resp.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buf = ''
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      buf += decoder.decode(value, { stream: true })
      // SSE 事件按 \n\n 分隔; 同一事件内多行 data: 按 SSE 规范用 \n 拼接。
      // Spring 的 SseEmitter 会把 token 里的换行拆成多行 data: 写出,
      // 若把每行 data: 当成独立 token, 换行就丢了(表现为回复不换行)。
      // 注意: Spring 写出格式是 "data:" + token(冒号后无空格), 所以直接 slice(5),
      // 不能 trim/去前导空格 —— 模型会把空格单独切成一个 token, 一去空格就丢了,
      // markdown 列表的 "- 文字" 会退化成 "-文字" 而不被识别为列表。
      let idx
      while ((idx = buf.indexOf('\n\n')) >= 0) {
        const event = buf.slice(0, idx)
        buf = buf.slice(idx + 2)
        const data = event.split('\n')
          .filter((l) => l.startsWith('data:'))
          .map((l) => l.slice(5))
          .join('\n')
        if (data.trim() === '[DONE]') {
          onDone && onDone()
          return
        }
        if (data) onToken && onToken(data)
      }
    }
    // 流自然结束但没收到 [DONE], 兜底触发 onDone
    onDone && onDone()
  }).catch((e) => {
    onError && onError(e)
    throw e
  })
}

// ====================== 服务注册管理(/api/mcp-services) ======================
// 读接口所有登录用户可用; 写接口(注册/编辑/启停/删除/测试/直调)仅 admin。
// 服务注册后由后端 DynamicMcpToolProvider 在下一次对话时动态聚合进工具集, 无需重启。

/** 服务列表(市场页): 关键字/分类/状态 + 分页 */
export const listMcpServices = (params) => request.get('/api/mcp-services', { params })

/** 分类导航(带服务数) */
export const listMcpCategories = () => request.get('/api/mcp-services/categories')

/** 服务详情 */
export const getMcpService = (id) => request.get(`/api/mcp-services/${id}`)

/** 注册服务 */
export const createMcpService = (data) => request.post('/api/mcp-services', data)

/** 编辑服务 */
export const updateMcpService = (id, data) => request.put(`/api/mcp-services/${id}`, data)

/** 删除服务 */
export const deleteMcpService = (id) => request.delete(`/api/mcp-services/${id}`)

/** 启用/停用(停用即刻从对话工具集摘除) */
export const toggleMcpService = (id) => request.post(`/api/mcp-services/${id}/toggle`)

/** 连通测试: 临时握手 + 工具发现, 返回 { success, toolCount, durationMs, tools?, error? } */
export const testMcpService = (id) => request.post(`/api/mcp-services/${id}/test`)

/** 立即巡检: 同步探测一次(ping/临时握手), 返回 { status, consecutiveFailures, error }, 结果已落库 */
export const patrolMcpService = (id) => request.post(`/api/mcp-services/${id}/patrol`)

/** 工具列表(含完整 JSON Schema) */
export const listMcpServiceTools = (id) => request.get(`/api/mcp-services/${id}/tools`)

/** 直调工具(调试用): arguments 为参数对象 */
export const callMcpServiceTool = (id, name, args) =>
  request.post(`/api/mcp-services/${id}/tools/${encodeURIComponent(name)}/call`, args || {})

/**
 * AI 生成调试用示例参数: 把工具的 name / description / parameters(JSON Schema)
 * 交给大模型, 返回一组语义合理、类型合法的参数对象, 填入调试框即可执行。
 * 仅 admin 可调用, 不改变任何服务状态。
 */
export const generateSampleArgs = (payload) =>
  request.post('/api/mcp-services/sample-args', payload)