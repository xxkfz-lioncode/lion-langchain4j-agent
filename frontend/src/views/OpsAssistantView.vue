<template>
  <div class="ops-page">
    <!-- ============ 顶部标题栏 ============ -->
    <header class="ops-header">
      <div class="header-inner">
        <div class="header-left">
          <span class="header-ico"><el-icon><Monitor /></el-icon></span>
          <div>
            <h1 class="header-title">智能运维</h1>
            <p class="header-sub">基于真实运维数据的诊断分析 · 只读模式</p>
          </div>
          <span class="live-tag"><i></i> LIVE</span>
        </div>
        <div class="header-right">
          <el-button size="small" @click="historyVisible = true" class="header-btn">
            <el-icon><Clock /></el-icon>&nbsp;历史
            <span v-if="sessions.length" class="history-count">{{ sessions.length }}</span>
          </el-button>
          <el-button size="small" @click="handleNew" :disabled="loading" class="header-btn">
            <el-icon><Plus /></el-icon>&nbsp;新对话
          </el-button>
          <el-button size="small" :loading="statusLoading" @click="loadStatus" class="header-btn">
            <el-icon><Refresh /></el-icon>&nbsp;刷新
          </el-button>
          <el-button size="small" :disabled="loading" @click="handleClear" class="header-btn">
            <el-icon><Brush /></el-icon>&nbsp;清空
          </el-button>
        </div>
      </div>
    </header>

    <!-- ============ 运维概览: 指标卡(带可视化进度) ============ -->
    <div class="overview-bar" :class="{ 'is-loading': statusLoading }">
      <div class="overview-inner">
      <div class="metric-card service-card">
        <div class="mc-head">
          <span class="mc-icon"><el-icon><Connection /></el-icon></span>
          <span class="mc-label">服务状态</span>
        </div>
        <div class="ov-services">
          <div v-for="s in serviceOverview" :key="s.name" class="ov-svc" @click="askAbout(s.name)">
            <span class="ov-dot" :class="s.level"></span>
            <span class="ov-svc-name">{{ s.name }}</span>
            <span class="ov-svc-status" :class="s.level">{{ s.status || '…' }}</span>
          </div>
          <div v-if="!serviceOverview.length && !statusLoading" class="ov-empty">未配置监控服务</div>
        </div>
      </div>

      <div class="metric-card" v-for="mc in metricCards" :key="mc.label" :class="'lvl-' + mc.level">
        <div class="mc-top">
          <span class="mc-icon"><el-icon><component :is="mc.icon" /></el-icon></span>
          <span class="mc-label">{{ mc.label }}</span>
        </div>
        <div class="mc-value">{{ mc.value }}<small>{{ mc.unit }}</small></div>
        <div class="mc-bar"><i :style="{ width: mc.percent + '%' }"></i></div>
        <div class="mc-sub">{{ mc.sub }}</div>
      </div>
      </div>
    </div>

    <!-- ============ 对话区 ============ -->
    <main ref="listRef" class="ops-body">
      <div class="dialog-inner">
        <div v-for="(item, index) in messages" :key="index" class="msg-row" :class="item.role">
          <div class="msg-avatar">
            <el-icon v-if="item.role === 'user'"><User /></el-icon>
            <el-icon v-else><Monitor /></el-icon>
          </div>
          <div class="msg-content">
            <div v-if="item.role === 'assistant' && item.streaming && !item.content" class="msg-bubble">
              <span class="thinking-dots"><i></i><i></i><i></i></span>
            </div>
            <div
              v-else-if="item.role === 'assistant'"
              class="msg-bubble markdown-body"
              v-html="renderMd(item.content) + (item.streaming ? CURSOR_HTML : '')"
            ></div>
            <div v-else class="msg-bubble">{{ item.content }}</div>
            <!-- AI 回复操作条: 复制 / 导出 -->
            <div v-if="item.role === 'assistant' && !item.streaming && item.content" class="msg-actions">
              <button class="msg-act" @click="copyMessage(item.content)">
                <el-icon><DocumentCopy /></el-icon>复制
              </button>
              <button class="msg-act" @click="exportMessage(item.content)">
                <el-icon><Download /></el-icon>导出
              </button>
            </div>
          </div>
        </div>

        <!-- 欢迎引导: 能力矩阵 -->
        <div v-if="!messages.length && !loading" class="hero">
          <div class="hero-glow hero-glow-1"></div>
          <div class="hero-glow hero-glow-2"></div>
          <div class="hero-badge"><span class="pulse"></span> SRE COPILOT · 实时诊断</div>
          <h2 class="hero-title">你好，需要我做点什么？</h2>
          <p class="hero-desc">查看服务状态、分析指标、排查告警、检索日志 —— 一切基于真实探测数据。</p>
          <div class="feature-grid">
            <button v-for="f in features" :key="f.title" class="feature-card" @click="sendQuick(f.prompt)">
              <span class="feature-ico" :class="f.tone"><el-icon><component :is="f.icon" /></el-icon></span>
              <span class="feature-text">
                <b>{{ f.title }}</b>
                <small>{{ f.desc }}</small>
              </span>
              <el-icon class="feature-arrow"><Right /></el-icon>
            </button>
          </div>
          <div class="hero-note"><el-icon><Lock /></el-icon> 只读模式 · 不会执行重启、扩缩容等变更操作</div>
        </div>
      </div>
    </main>

    <!-- ============ 输入区 ============ -->
    <footer class="ops-footer">
      <div class="footer-inner">
        <div class="quick-row">
          <button v-for="q in quickPrompts" :key="q.text" class="quick-chip" @click="sendQuick(q.text)">
            <el-icon><component :is="q.icon" /></el-icon>{{ q.text }}
          </button>
        </div>
        <div class="input-wrap">
          <el-input
            v-model="input"
            type="textarea"
            :rows="2"
            resize="none"
            :disabled="loading"
            placeholder="输入运维问题，例如：现在有哪些告警？Enter 发送"
            @keydown.enter.exact.prevent="handleSend"
          />
          <el-button type="primary" class="send-btn" :loading="loading" :disabled="!input.trim()" @click="handleSend">
            <el-icon><Promotion /></el-icon>&nbsp;发送
          </el-button>
        </div>
        <div class="input-hint">
          <el-icon><Lock /></el-icon>
          只读模式 · 数据来自真实健康探测与本机指标 · Enter 发送 / Shift+Enter 换行
        </div>
      </div>
    </footer>

    <!-- ============ 历史会话抽屉 ============ -->
    <el-drawer v-model="historyVisible" title="运维会话历史" direction="ltr" size="340px" class="ops-history-drawer">
      <div class="hist-top">
        <el-button type="primary" size="small" class="hist-new" @click="handleNew()">
          <el-icon><Plus /></el-icon> 新建会话
        </el-button>
      </div>
      <el-scrollbar class="hist-list">
        <div
          v-for="s in sessions"
          :key="s.id"
          class="hist-item"
          :class="{ active: s.id === currentId }"
          @click="switchSession(s.id)"
        >
          <div class="hist-ico"><el-icon><ChatDotRound /></el-icon></div>
          <div class="hist-info">
            <div class="hist-title">{{ s.title }}</div>
            <div class="hist-time">{{ formatTime(s.updateTime) }}</div>
          </div>
          <el-icon class="hist-del" @click.stop="handleDeleteSession(s)"><Delete /></el-icon>
        </div>
        <div v-if="!sessions.length" class="hist-empty">暂无会话</div>
      </el-scrollbar>
      <div class="hist-foot">共 {{ sessions.length }} 个会话 · 数据已持久化到数据库</div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Monitor, Brush, User, Lock, Promotion, Warning, DataLine, Document,
  Refresh, Connection, Cpu, PieChart, Right, DocumentCopy, Download,
  Clock, Plus, Delete, ChatDotRound
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import {
  opsAsk, clearOps, listOpsServices, getOpsMetrics,
  listOpsConversations, createOpsConversation, deleteOpsConversation, listOpsMessages
} from '@/api/ops'

const listRef = ref()
const input = ref('')
const loading = ref(false)
const messages = ref([])
const CURSOR_HTML = '<span class="stream-cursor"></span>'

// ---- 会话历史 ----
const sessions = ref([])
const currentId = ref(null)
const historyVisible = ref(false)
const CURRENT_KEY = 'lion-current-ops-conv'

const serviceOverview = ref([])
const hostMetrics = ref({})
const statusLoading = ref(false)

const quickPrompts = [
  { text: '现在有哪些告警?', icon: Warning },
  { text: '本机指标怎么样?', icon: DataLine },
  { text: '看看最近的日志', icon: Document },
  { text: '列出所有服务状态', icon: Refresh }
]

// 欢迎页能力矩阵
const features = [
  { title: '服务健康巡检', desc: '真实探测运行状态', icon: Connection, tone: 'blue', prompt: '列出所有服务状态' },
  { title: '性能指标分析', desc: 'CPU / 内存 / JVM', icon: Cpu, tone: 'purple', prompt: '本机指标怎么样?' },
  { title: '告警智能排查', desc: '基于阈值的真实告警', icon: Warning, tone: 'orange', prompt: '现在有哪些告警?' },
  { title: '日志快速检索', desc: '读取应用真实日志', icon: Document, tone: 'green', prompt: '看看最近的日志' }
]

/** 顶部概览指标卡(真实数据) */
const metricCards = computed(() => {
  const m = hostMetrics.value
  if (!m || !Object.keys(m).length) return []
  const level = (v) => v >= 85 ? 'error' : v >= 70 ? 'warn' : 'ok'
  return [
    { label: 'CPU 使用率', value: m.cpuUsage, unit: '%', level: level(m.cpuUsage), sub: m.cpuCores + ' 核', icon: Cpu, percent: Math.min(m.cpuUsage, 100) },
    { label: '系统内存', value: m.memUsage, unit: '%', level: level(m.memUsage), sub: '已用 ' + m.memUsedMB + 'MB', icon: PieChart, percent: Math.min(m.memUsage, 100) },
    { label: 'JVM 堆内存', value: m.jvmHeapUsage, unit: '%', level: level(m.jvmHeapUsage), sub: '最大 ' + m.jvmHeapMaxMB + 'MB', icon: DataLine, percent: Math.min(m.jvmHeapUsage, 100) },
    { label: 'JVM 线程', value: m.jvmThreads, unit: '', level: 'ok', sub: 'PID ' + m.pid, icon: Connection, percent: Math.min(m.jvmThreads / 2, 100) }
  ]
})

function levelOf(status) {
  if (status === '运行中') return 'ok'
  if (status === '异常' || status === '不可达') return 'error'
  return 'warn'
}

async function loadStatus() {
  statusLoading.value = true
  const [svcRes, metricRes] = await Promise.all([
    listOpsServices().catch(() => []),
    getOpsMetrics().catch(() => null)
  ])
  serviceOverview.value = (svcRes || []).map((s) => ({
    name: s.name, status: s.status, level: levelOf(s.status)
  }))
  if (metricRes) hostMetrics.value = metricRes
  statusLoading.value = false
}

onMounted(async () => {
  loadStatus()
  await initSessions()
})

/** 初始化: 加载会话列表, 恢复上次会话或取第一个; 没有则新建 */
async function initSessions() {
  try {
    sessions.value = (await listOpsConversations()) || []
  } catch {
    sessions.value = []
  }
  if (!sessions.value.length) {
    await handleNew(true)
    return
  }
  const saved = Number(localStorage.getItem(CURRENT_KEY))
  const target = sessions.value.find((s) => s.id === saved) || sessions.value[0]
  currentId.value = target.id
  localStorage.setItem(CURRENT_KEY, String(target.id))
  await loadMessages(target.id)
}

/**
 * 判断 assistant 消息是否有实质内容。
 * 工具调用过程中模型会产生 "-"/"."/"- " 等占位消息(渲染成空列表点), 需过滤掉。
 */
function hasSubstance(text) {
  const cleaned = String(text || '')
    .replace(/[\s#*>`_+\-]/g, '')                                  // 空白 + markdown 结构符
    .replace(/[.,，。、;；:：!！?？·•'"“”‘’（）()\[\]【】]/g, '') // 标点
  return cleaned.length > 0
}

/** 加载某会话的历史消息(过滤 system/tool、占位消息与工具调用过渡话术) */
async function loadMessages(id) {
  if (id == null) { messages.value = []; return }
  try {
    const list = (await listOpsMessages(id)) || []
    // 1. 过滤 tool 消息与工具调用期间的占位消息("-"/"."等)
    const cleaned = list
      .filter((m) => m.role === 'user' || (m.role === 'assistant' && hasSubstance(m.content)))
      .map((m) => ({ role: m.role, content: m.content }))
    // 2. 一轮问答里模型常先输出过渡话术(如"我来读取应用日志。")再调工具,
    //    过滤掉 tool 后会出现连续多条 assistant; 只保留每组连续 assistant 的最后一条(最终回答)
    const merged = []
    for (const m of cleaned) {
      if (m.role === 'assistant' && merged.length && merged[merged.length - 1].role === 'assistant') {
        merged[merged.length - 1] = m
      } else {
        merged.push(m)
      }
    }
    messages.value = merged
  } catch {
    messages.value = []
  }
  scrollToBottom()
}

/** 切换会话 */
async function switchSession(id) {
  if (loading.value || id === currentId.value) return
  currentId.value = id
  localStorage.setItem(CURRENT_KEY, String(id))
  historyVisible.value = false
  await loadMessages(id)
}

/** 新建会话(silent=初始化时不提示) */
async function handleNew(silent = false) {
  if (loading.value) return
  try {
    const conv = await createOpsConversation()
    sessions.value.unshift(conv)
    currentId.value = conv.id
    localStorage.setItem(CURRENT_KEY, String(conv.id))
    messages.value = []
    historyVisible.value = false
    scrollToBottom()
    if (!silent) ElMessage.success('已新建运维会话')
  } catch (e) {
    ElMessage.error('新建会话失败: ' + (e.message || '未知错误'))
  }
}

/** 删除会话(需确认) */
async function handleDeleteSession(sess) {
  if (loading.value) return
  try {
    await ElMessageBox.confirm(`确定删除会话「${sess.title}」吗? 删除后不可恢复。`, '提示', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteOpsConversation(sess.id)
    sessions.value = sessions.value.filter((s) => s.id !== sess.id)
    ElMessage.success('会话已删除')
    if (sess.id === currentId.value) {
      if (sessions.value.length) {
        currentId.value = sessions.value[0].id
        localStorage.setItem(CURRENT_KEY, String(currentId.value))
        await loadMessages(currentId.value)
      } else {
        await handleNew(true)
      }
    }
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  }
}

function renderMd(text = '') {
  let raw = String(text || '')
  // 1) 先保护 fenced 代码块(内部换行有意义, 不能被压缩), 用占位符暂存
  const codeBlocks = []
  raw = raw.replace(/```[\s\S]*?```/g, (m) => {
    codeBlocks.push(m)
    return `\u0000CODE${codeBlocks.length - 1}\u0000`
  })
  // 2) 统一换行符(CRLF/CR -> LF), 否则 \r\n\r\n 压不到会渲染成多个 <p> 产生空行
  raw = raw.replace(/\r\n?/g, '\n')
  // 去行尾空白 + 把所有连续换行(含段落间的 2 个)压成单个, 消除大段空白
  raw = raw.replace(/[ \t]+\n/g, '\n').replace(/\n{2,}/g, '\n')
  // 3) 还原代码块(函数形式避免块内 $& 被当作替换模式)
  codeBlocks.forEach((block, i) => {
    raw = raw.replace(`\u0000CODE${i}\u0000`, () => block)
  })
  try {
    return DOMPurify.sanitize(marked.parse(raw, { breaks: true, gfm: true })).trim()
  } catch {
    return raw
  }
}

/** 复制 AI 回复(markdown 原文)到剪贴板 */
async function copyMessage(text) {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.opacity = '0'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
    }
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.error('复制失败, 请手动选择文本复制')
  }
}

/** 导出 AI 回复为 .md 文件 */
function exportMessage(text) {
  try {
    const blob = new Blob(['# 智能运维诊断报告\n\n> 导出时间: ' + new Date().toLocaleString('zh-CN') + '\n\n' + text],
      { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = '运维诊断-' + new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-') + '.md'
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
    ElMessage.success('已导出为 Markdown 文件')
  } catch {
    ElMessage.error('导出失败')
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (listRef.value) listRef.value.scrollTop = listRef.value.scrollHeight
  })
}

function askAbout(serviceName) {
  sendQuick(`${serviceName} 当前状态怎么样?`)
}

function sendQuick(text) {
  if (loading.value) return
  input.value = text
  handleSend()
}

async function handleSend() {
  const text = input.value.trim()
  if (!text || loading.value) return

  // 无会话时先建一个, 保证消息归属到具体会话
  if (currentId.value == null) {
    try {
      const conv = await createOpsConversation()
      sessions.value.unshift(conv)
      currentId.value = conv.id
      localStorage.setItem(CURRENT_KEY, String(conv.id))
    } catch { /* 后端会在 ask 时用 convId=0 兜底 */ }
  }

  messages.value.push({ role: 'user', content: text })
  input.value = ''
  loading.value = true
  const aiMsg = { role: 'assistant', content: '', streaming: true }
  messages.value.push(aiMsg)
  scrollToBottom()

  let reply = ''
  let shown = ''
  let timer = null

  // 前端打字机效果: 把完整文本逐字累加显示, 与后端是否流式无关。
  // 每帧固定显示少量字符, 长文本也不会拖太久(剩余越多单次步长越大)。
  function pump() {
    if (shown.length < reply.length) {
      const remain = reply.length - shown.length
      const step = Math.max(2, Math.ceil(remain / 45)) // 约 45 帧打完, 保持稳定的打字速度
      shown += reply.slice(shown.length, shown.length + step)
      aiMsg.content = shown
      scrollToBottom()
      timer = setTimeout(pump, 18)
    } else {
      if (reply) aiMsg.content = reply
      finish()
    }
  }

  function closeStreaming() {
    if (timer) clearTimeout(timer)
    timer = null
    aiMsg.streaming = false
    loading.value = false
    scrollToBottom()
  }

  function finish() {
    closeStreaming()
    refreshSessionsQuiet()
  }

  try {
    // 后端阻塞式一次性返回完整回复(规避流式工具调用缺陷),
    // 逐字打印机效果由前端 pump() 实现。
    const full = await opsAsk(text, currentId.value)
    reply = typeof full === 'string' ? full : String(full || '')
    if (!reply) reply = '（未收到模型回复，请检查后端模型调用或查看日志后重试）'
    pump()
  } catch (e) {
    aiMsg.content = '抱歉, 请求失败: ' + (e.message || '未知错误')
    closeStreaming()
  }
}

/** 会话时间格式化: 今天显示 HH:mm, 否则 MM-DD HH:mm */
function formatTime(t) {
  if (!t) return ''
  const d = new Date(t)
  if (Number.isNaN(d.getTime())) return ''
  const pad = (n) => String(n).padStart(2, '0')
  const hm = `${pad(d.getHours())}:${pad(d.getMinutes())}`
  const today = new Date()
  if (d.toDateString() === today.toDateString()) return hm
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${hm}`
}

/** 静默刷新会话列表(首条消息后更新标题与排序) */
async function refreshSessionsQuiet() {
  try {
    sessions.value = (await listOpsConversations()) || []
  } catch { /* 忽略 */ }
}

async function handleClear() {
  if (loading.value) return
  try {
    await ElMessageBox.confirm('确定清空当前会话上下文吗? 历史消息将被移除。', '提示', {
      type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await clearOps(currentId.value)
  messages.value = []
  ElMessage.success('当前会话已清空')
}
</script>

<style scoped>
.ops-page {
  display: flex; flex-direction: column; height: 100%;
  background: var(--bg-page);
  --content-w: min(1180px, calc(100% - 56px)); /* 统一内容宽度, 各区块共用中轴线 */
}

/* ============ 顶部标题栏 ============ */
.ops-header {
  height: 56px; flex: none;
  background: #fff; border-bottom: 1px solid var(--border);
}
.header-inner {
  height: 100%; width: var(--content-w); margin: 0 auto;
  display: flex; align-items: center; justify-content: space-between;
}
.header-left { display: flex; align-items: center; gap: 10px; }
.header-ico {
  width: 32px; height: 32px;
  display: flex; align-items: center; justify-content: center;
  border-radius: 9px; font-size: 17px; color: #fff;
  background: linear-gradient(135deg, #6a8ee8, #2d4a8f);
  box-shadow: 0 4px 12px rgba(45,74,143,0.3);
}
.header-title { margin: 0; font-size: 15px; font-weight: 600; color: var(--text-primary); line-height: 1.2; }
.header-sub { margin: 1px 0 0; font-size: 11px; color: var(--text-secondary); }
.live-tag {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 3px 9px; border-radius: 12px;
  background: #eaf7ee; color: #2f9e5c;
  font-size: 10px; font-weight: 700; letter-spacing: 0.6px;
}
.live-tag i {
  width: 6px; height: 6px; border-radius: 50%; background: #2f9e5c;
  animation: pulse 1.8s infinite;
}
.header-right { display: flex; gap: 8px; }

/* ============ 运维概览条(紧凑单行) ============ */
.overview-bar {
  flex: none; padding: 7px 0;
  background: #fff; border-bottom: 1px solid var(--border);
  overflow-x: auto;
}
.overview-inner {
  display: flex; gap: 8px;
  width: var(--content-w); margin: 0 auto;
}
.metric-card {
  position: relative; flex: 1; min-width: 0;
  display: flex; align-items: center; gap: 8px;
  padding: 7px 12px 9px; min-height: 40px;
  border: 1px solid var(--border-light); border-radius: 8px;
  background: #fff; overflow: hidden;
}
.service-card { flex: 1.5; min-width: 220px; }
.mc-top, .mc-head { display: flex; align-items: center; gap: 5px; flex: none; }
.mc-icon {
  width: 18px; height: 18px; flex: none;
  display: flex; align-items: center; justify-content: center;
  border-radius: 5px; font-size: 11px;
  background: var(--brand-light); color: var(--brand);
}
.mc-label { font-size: 11px; color: var(--text-secondary); font-weight: 500; white-space: nowrap; }
.mc-value {
  margin-left: auto; font-size: 17px; font-weight: 700; line-height: 1;
  color: var(--text-primary); font-family: Consolas, Monaco, monospace; white-space: nowrap;
}
.mc-value small { font-size: 11px; font-weight: 500; color: var(--text-secondary); margin-left: 1px; }
.metric-card.lvl-warn .mc-value { color: #e6a23c; }
.metric-card.lvl-error .mc-value { color: var(--danger); }
/* 进度条压成卡片底部 2px 细线, 不占垂直空间 */
.mc-bar {
  position: absolute; left: 0; right: 0; bottom: 0; height: 2px;
  background: #eef1f7; overflow: hidden;
}
.mc-bar i {
  display: block; height: 100%;
  background: linear-gradient(90deg, #6a8ee8, #2d4a8f);
  transition: width 0.5s ease;
}
.metric-card.lvl-warn .mc-bar i { background: #e6a23c; }
.metric-card.lvl-error .mc-bar i { background: var(--danger); }
.mc-sub { display: none; }

.ov-services { display: flex; align-items: center; gap: 10px; overflow: hidden; }
.ov-svc { display: flex; align-items: center; gap: 5px; cursor: pointer; font-size: 11px; white-space: nowrap; }
.ov-svc:hover .ov-svc-name { color: var(--brand); }
.ov-dot {
  width: 8px; height: 8px; border-radius: 50%; flex: none;
  position: relative;
}
.ov-dot.ok { background: #67c23a; box-shadow: 0 0 0 3px rgba(103,194,58,0.15); }
.ov-dot.warn { background: #e6a23c; box-shadow: 0 0 0 3px rgba(230,162,60,0.15); }
.ov-dot.error { background: #f56c6c; box-shadow: 0 0 0 3px rgba(245,108,108,0.15); }
.ov-svc-name { color: var(--text-regular); font-family: Consolas, Monaco, monospace; }
.ov-svc-status { font-size: 11px; }
.ov-svc-status.ok { color: #67c23a; }
.ov-svc-status.warn { color: #e6a23c; }
.ov-svc-status.error { color: #f56c6c; }
.ov-empty { font-size: 12px; color: var(--text-placeholder); }

/* ============ 对话区 ============ */
.ops-body { flex: 1; overflow-y: auto; padding: 20px 0; background: var(--bg-page); }
.dialog-inner { width: var(--content-w); margin: 0 auto; }

.msg-row { display: flex; gap: 12px; margin-bottom: 24px; align-items: flex-start; }
.msg-row.user { flex-direction: row-reverse; }
.msg-avatar {
  width: 36px; height: 36px; flex: none;
  display: flex; align-items: center; justify-content: center;
  border-radius: 10px; font-size: 18px; color: #fff;
  background: linear-gradient(135deg, #6a8ee8, #2d4a8f);
  box-shadow: 0 3px 10px rgba(45,74,143,0.25);
}
.msg-row.user .msg-avatar { background: linear-gradient(135deg, #8fa8d8, #5a78b8); }
/* AI 回复占满剩余宽度(表格/代码块不再挤窄); 用户消息右对齐且限宽 */
.msg-content { flex: 1; min-width: 0; }
.msg-row.user .msg-content { flex: none; max-width: 72%; }
.msg-bubble {
  position: relative;
  padding: 13px 17px;
  border-radius: 4px 16px 16px 16px;
  background: #fff; border: 1px solid var(--border-light);
  box-shadow: 0 3px 14px rgba(30,50,90,0.06);
  font-size: 14px; line-height: 1.7;
  white-space: pre-wrap; word-break: break-word;
  color: var(--text-regular);
}
.msg-row.assistant .msg-bubble::before {
  content: ''; position: absolute; left: 0; top: 12px; bottom: 12px;
  width: 3px; border-radius: 3px;
  background: linear-gradient(180deg, #6a8ee8, #2d4a8f);
}
.msg-row.user .msg-bubble {
  background: linear-gradient(135deg, #4a74c9, #2d4a8f);
  border-color: transparent; color: #fff;
  border-radius: 16px 4px 16px 16px;
  box-shadow: 0 3px 12px rgba(45,74,143,0.2);
}

/* AI 回复操作条 */
.msg-actions { display: flex; gap: 6px; margin-top: 7px; }
.msg-act {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 3px 9px; border: 1px solid transparent; border-radius: 6px;
  background: transparent; color: var(--text-placeholder);
  font-size: 11px; cursor: pointer; transition: all 0.16s ease;
}
.msg-act .el-icon { font-size: 13px; }
.msg-act:hover { background: var(--brand-light); color: var(--brand); border-color: var(--border-light); }

.thinking-dots { display: inline-flex; gap: 5px; padding: 4px 2px; }
.thinking-dots i {
  width: 6px; height: 6px; border-radius: 50%;
  background: var(--brand); opacity: 0.4;
  animation: blink 1.2s infinite ease-in-out;
}
.thinking-dots i:nth-child(2) { animation-delay: 0.2s; }
.thinking-dots i:nth-child(3) { animation-delay: 0.4s; }
@keyframes blink { 0%, 60%, 100% { opacity: 0.25; } 30% { opacity: 1; } }

/* ============ 欢迎 Hero ============ */
.hero { position: relative; text-align: center; padding: 44px 20px 40px; overflow: hidden; }
.hero-glow {
  position: absolute; border-radius: 50%; filter: blur(60px);
  pointer-events: none; opacity: 0.5;
}
.hero-glow-1 { width: 260px; height: 260px; top: -80px; left: 50%; transform: translateX(-70%); background: #cddcf8; }
.hero-glow-2 { width: 220px; height: 220px; top: 20px; left: 50%; transform: translateX(10%); background: #e0d4f7; }
.hero-badge {
  position: relative; display: inline-flex; align-items: center; gap: 7px;
  padding: 5px 14px; margin-bottom: 18px;
  border: 1px solid #cfdaf0; border-radius: 20px;
  background: rgba(255,255,255,0.8); backdrop-filter: blur(4px);
  font-size: 11px; font-weight: 600; letter-spacing: 0.8px; color: var(--brand);
}
.pulse {
  width: 7px; height: 7px; border-radius: 50%; background: #67c23a;
  box-shadow: 0 0 0 0 rgba(103,194,58,0.6);
  animation: pulse 1.8s infinite;
}
@keyframes pulse {
  0% { box-shadow: 0 0 0 0 rgba(103,194,58,0.6); }
  70% { box-shadow: 0 0 0 8px rgba(103,194,58,0); }
  100% { box-shadow: 0 0 0 0 rgba(103,194,58,0); }
}
.hero-title {
  position: relative; margin: 0 0 10px;
  font-size: 26px; font-weight: 700; letter-spacing: 0.5px;
  background: linear-gradient(135deg, #2d4a8f, #6a8ee8);
  -webkit-background-clip: text; background-clip: text;
  -webkit-text-fill-color: transparent;
}
.hero-desc { position: relative; margin: 0 auto 30px; font-size: 13px; color: var(--text-secondary); max-width: 480px; line-height: 1.7; }

.feature-grid {
  position: relative; display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px; max-width: 620px; margin: 0 auto;
}
.feature-card {
  display: flex; align-items: center; gap: 12px;
  padding: 14px 16px; text-align: left;
  border: 1px solid var(--border-light); border-radius: 12px;
  background: rgba(255,255,255,0.9); backdrop-filter: blur(4px);
  cursor: pointer; transition: all 0.2s ease;
}
.feature-card:hover {
  transform: translateY(-3px);
  border-color: #c9d6ef;
  box-shadow: 0 10px 24px rgba(45,74,143,0.12);
}
.feature-ico {
  width: 38px; height: 38px; flex: none;
  display: flex; align-items: center; justify-content: center;
  border-radius: 10px; font-size: 18px;
}
.feature-ico.blue { background: #eaf1fd; color: #3e6cc7; }
.feature-ico.purple { background: #f0eafc; color: #8e5fc7; }
.feature-ico.orange { background: #fdf1e3; color: #d98a2b; }
.feature-ico.green { background: #e7f6ec; color: #3a9d5d; }
.feature-text { display: flex; flex-direction: column; gap: 3px; flex: 1; min-width: 0; }
.feature-text b { font-size: 13px; color: var(--text-primary); font-weight: 600; }
.feature-text small { font-size: 11px; color: var(--text-placeholder); }
.feature-arrow { font-size: 13px; color: var(--text-placeholder); transition: transform 0.2s ease, color 0.2s ease; }
.feature-card:hover .feature-arrow { transform: translateX(3px); color: var(--brand); }
.hero-note {
  position: relative; margin-top: 28px;
  display: inline-flex; align-items: center; gap: 6px;
  font-size: 11px; color: var(--text-placeholder);
}
.hero-note .el-icon { color: var(--success); }

/* ============ 输入区 ============ */
.ops-footer {
  flex: none; padding: 12px 0 14px;
  background: #fff; border-top: 1px solid var(--border);
}
.footer-inner { width: var(--content-w); margin: 0 auto; }
.quick-row { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.quick-chip {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 6px 13px; border: 1px solid var(--border-light);
  border-radius: 16px; background: #fff;
  font-size: 12px; color: var(--text-secondary); cursor: pointer; transition: all 0.18s ease;
}
.quick-chip .el-icon { font-size: 13px; }
.quick-chip:hover { border-color: var(--brand); color: var(--brand); background: var(--brand-light); transform: translateY(-1px); }
.input-wrap { display: flex; gap: 10px; align-items: flex-end; }
.input-wrap :deep(.el-textarea__inner) {
  border-radius: 12px; padding: 12px 15px;
  box-shadow: 0 0 0 1px var(--border) inset; font-size: 14px;
  transition: box-shadow 0.2s ease;
}
.input-wrap :deep(.el-textarea__inner:focus) {
  box-shadow: 0 0 0 1px var(--brand) inset, 0 0 0 4px rgba(90,120,184,0.12);
}
.send-btn {
  height: 44px; padding: 0 22px; flex: none;
  border: 0; border-radius: 12px; font-size: 14px; font-weight: 500;
  background: linear-gradient(135deg, #4a74c9, #2d4a8f);
  box-shadow: 0 4px 12px rgba(45,74,143,0.25);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.send-btn:hover:not(.is-disabled) { transform: translateY(-2px); box-shadow: 0 6px 16px rgba(45,74,143,0.35); }
.input-hint {
  margin-top: 9px; display: flex; align-items: center; gap: 5px;
  font-size: 11px; color: var(--text-placeholder);
}
.input-hint .el-icon { color: var(--success); }
</style>

<!-- markdown 全局样式(v-html 注入内容 scoped 不生效) -->
<style>
.markdown-body { line-height: 1.5; }
/* 章节标题: 显式层级样式(带左侧色条), 与正文拉开层次 */
.markdown-body h1, .markdown-body h2, .markdown-body h3,
.markdown-body h4, .markdown-body h5, .markdown-body h6 {
  margin: 12px 0 6px; padding-left: 10px; line-height: 1.4;
  color: var(--text-primary); font-weight: 700;
  border-left: 3px solid var(--brand);
}
.markdown-body h1 { font-size: 16px; }
.markdown-body h2 { font-size: 15px; }
.markdown-body h3 { font-size: 14px; }
.markdown-body h4, .markdown-body h5, .markdown-body h6 { font-size: 13.5px; }
.markdown-body h1:first-child, .markdown-body h2:first-child,
.markdown-body h3:first-child { margin-top: 0; }
.markdown-body p { margin: 4px 0; }
.markdown-body ul, .markdown-body ol { margin: 4px 0; padding-left: 22px; }
.markdown-body li { margin: 2px 0; }
.markdown-body strong { color: var(--text-primary); font-weight: 600; }
.markdown-body code {
  padding: 1px 5px; border-radius: 4px;
  background: var(--bg-page); font-family: Consolas, Monaco, monospace; font-size: 12px;
}
.markdown-body pre { background: #1b2a4a; color: #e8ecf5; padding: 12px; border-radius: 8px; overflow-x: auto; }
.markdown-body pre code { background: transparent; color: inherit; padding: 0; }
/* 表格(诊断结果常见): 斑马纹 + 圆角表头, 撑满气泡宽度 */
.markdown-body table {
  width: 100%; border-collapse: collapse; margin: 4px 0;
  font-size: 13px; border: 1px solid var(--border-light); border-radius: 8px; overflow: hidden;
}
.markdown-body th, .markdown-body td {
  padding: 7px 12px; text-align: left;
  border-bottom: 1px solid var(--border-light);
}
.markdown-body th { background: #f4f7fd; color: var(--text-primary); font-weight: 600; white-space: nowrap; }
.markdown-body tr:last-child td { border-bottom: none; }
.markdown-body tbody tr:hover { background: #fafbfe; }
.markdown-body hr { border: none; border-top: 1px solid var(--border-light); margin: 12px 0; }
.markdown-body blockquote {
  margin: 8px 0; padding: 6px 14px;
  border-left: 3px solid var(--brand); background: var(--brand-light);
  color: var(--text-secondary); border-radius: 0 6px 6px 0;
}
.stream-cursor {
  display: inline-block; width: 2px; height: 1em;
  background: var(--brand); vertical-align: text-bottom;
  margin-left: 2px; animation: cursor-blink 0.8s infinite;
}
@keyframes cursor-blink { 0%, 50% { opacity: 1; } 51%, 100% { opacity: 0; } }

/* ============ 历史会话抽屉(header 按钮徽章 + 抽屉内容) ============ */
.history-count {
  display: inline-flex; align-items: center; justify-content: center;
  min-width: 16px; height: 16px; padding: 0 4px; margin-left: 5px;
  border-radius: 8px; background: #3e6cc7; color: #fff;
  font-size: 10px; line-height: 1;
}
.ops-history-drawer .el-drawer__header { margin-bottom: 12px; font-weight: 600; color: var(--text-primary); }
.ops-history-drawer .el-drawer__body { padding: 0 16px 16px; display: flex; flex-direction: column; }
.hist-top { padding-bottom: 12px; }
.hist-new { width: 100%; }
.hist-list { flex: 1; }
.hist-item {
  display: flex; align-items: center; gap: 9px;
  padding: 10px; margin-bottom: 6px; border-radius: 9px;
  border: 1px solid transparent; cursor: pointer; transition: background 0.15s, border-color 0.15s;
}
.hist-item:hover { background: #f4f7fd; }
.hist-item.active { background: #eaf0fc; border-color: #cddaf3; }
.hist-ico {
  flex: none; width: 30px; height: 30px; display: flex; align-items: center; justify-content: center;
  border-radius: 8px; font-size: 15px; color: #3e6cc7; background: #eef3fd;
}
.hist-info { flex: 1; min-width: 0; }
.hist-title {
  font-size: 12.5px; color: var(--text-primary); font-weight: 500;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.hist-item.active .hist-title { color: #2d4a8f; font-weight: 600; }
.hist-time { font-size: 10.5px; color: var(--text-placeholder); margin-top: 3px; }
.hist-del { flex: none; font-size: 15px; color: var(--text-placeholder); cursor: pointer; }
.hist-del:hover { color: #e74c3c; }
.hist-empty { text-align: center; color: var(--text-placeholder); font-size: 12px; padding: 40px 0; }
.hist-foot {
  padding-top: 12px; margin-top: 8px; border-top: 1px solid var(--border-light);
  font-size: 10.5px; color: var(--text-placeholder); text-align: center;
}
</style>
