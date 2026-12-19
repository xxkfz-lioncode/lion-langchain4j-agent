import request from './request'

const TOKEN_KEY = 'lion-satoken'

// ==================== 会话历史 ====================

/** 运维会话列表(按更新时间倒序) */
export const listOpsConversations = () => request.get('/api/ops/conversations')

/** 新建运维会话 */
export const createOpsConversation = () => request.post('/api/ops/conversations')

/** 删除运维会话 */
export const deleteOpsConversation = (id) => request.delete(`/api/ops/conversations/${id}`)

/** 运维会话历史消息 */
export const listOpsMessages = (conversationId) =>
  request.get('/api/ops/messages', { params: { conversationId } })

/**
 * 运维助手问答(非流式): 一次性返回完整回复。
 * 逐字打印机效果由前端 pump() 实现, 无需后端流式, 从而彻底规避
 * DashScope 流式 + 工具调用时"第二轮正文漏推"的缺陷。
 */
export const opsAsk = (message, conversationId) =>
  request.get('/api/ops/ask', { params: { message, conversationId } })

/**
 * 运维助手流式问答(SSE): 读取 /api/ops/stream 事件流。
 * 解析逻辑与 chat.js 一致: 按 \n\n 拆事件, 多行 data: 用 \n 拼接,
 * [DONE] 结束。token 不做 trim 以保留空格。
 */
export async function opsStream(message, conversationId, { onToken, onDone } = {}) {
  const params = new URLSearchParams({ message })
  if (conversationId != null) params.set('conversationId', conversationId)
  const res = await fetch(
    `/api/ops/stream?${params.toString()}`,
    { headers: { satoken: localStorage.getItem(TOKEN_KEY) || '' } }
  )
  if (res.status === 401) {
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem('lion-nickname')
    window.location.href = '/auth/login'
    throw new Error('登录已过期, 请重新登录')
  }
  if (!res.ok || !res.body) throw new Error('请求失败(' + res.status + ')')

  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    let idx
    while ((idx = buf.indexOf('\n\n')) >= 0) {
      const event = buf.slice(0, idx)
      buf = buf.slice(idx + 2)
      const data = event.split('\n')
        .filter((l) => l.startsWith('data:'))
        .map((l) => l.slice(5))
        .join('\n')
      if (data.trim() === '[DONE]') {
        onDone?.()
        return
      }
      if (data) onToken?.(data)
    }
  }
  onDone?.()
}

/** 真实服务状态列表(后端 HTTP 健康探测) */
export const listOpsServices = () => request.get('/api/ops/services')

/** 本机真实性能指标(OSHI + JVM) */
export const getOpsMetrics = () => request.get('/api/ops/metrics')

/** 查询真实日志(关键字/级别/行数) */
export const queryOpsLogs = (params) => request.get('/api/ops/logs', { params })

/** 清空运维会话上下文 */
export const clearOps = (conversationId) => request.post('/api/ops/clear', null, { params: { conversationId } })
