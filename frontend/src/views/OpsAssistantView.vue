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
          <el-button size="small" :loading="statusLoading" @click="loadStatus" class="header-btn">
            <el-icon><Refresh /></el-icon>&nbsp;刷新
          </el-button>
          <el-button size="small" :disabled="loading" @click="handleClear" class="header-btn">
            <el-icon><Brush /></el-icon>&nbsp;清空会话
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
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Monitor, Brush, User, Lock, Promotion, Warning, DataLine, Document,
  Refresh, Connection, Cpu, PieChart, Right, DocumentCopy, Download
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { opsAsk, clearOps, listOpsServices, getOpsMetrics } from '@/api/ops'

const listRef = ref()
const input = ref('')
const loading = ref(false)
const messages = ref([])
const CURSOR_HTML = '<span class="stream-cursor"></span>'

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

onMounted(loadStatus)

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
  // 关键: 把 markdown 标题(##/###)降级为加粗文本。h2/h3 是块级元素自带 margin,
  // 即使换行压成单个也会渲染出空白行; 降级成 <strong> 后与正文同一个 <p>, 不再空行。
  raw = raw.replace(/^#{1,6}\s+(.+)$/gm, '**$1**')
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
  }

  try {
    // 后端阻塞式一次性返回完整回复(规避流式工具调用缺陷),
    // 逐字打印机效果由前端 pump() 实现。
    const full = await opsAsk(text)
    reply = typeof full === 'string' ? full : String(full || '')
    if (!reply) reply = '（未收到模型回复，请检查后端模型调用或查看日志后重试）'
    pump()
  } catch (e) {
    aiMsg.content = '抱歉, 请求失败: ' + (e.message || '未知错误')
    closeStreaming()
  }
}

async function handleClear() {
  if (loading.value) return
  try {
    await ElMessageBox.confirm('确定清空运维对话上下文吗? 历史对话将被移除。', '提示', {
      type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await clearOps()
  messages.value = []
  ElMessage.success('上下文已清空')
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

/* ============ 运维概览条 ============ */
.overview-bar {
  flex: none; padding: 10px 0;
  background: #fff; border-bottom: 1px solid var(--border);
  overflow-x: auto;
}
.overview-inner {
  display: flex; gap: 10px;
  width: var(--content-w); margin: 0 auto;
}
.metric-card {
  position: relative; flex: 1; min-width: 140px;
  padding: 10px 13px 9px;
  border: 1px solid var(--border-light); border-radius: 10px;
  background: #fff;
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
  overflow: hidden;
}
.metric-card::before {
  content: ''; position: absolute; inset: 0 0 auto 0; height: 3px;
  background: linear-gradient(90deg, #6a8ee8, #2d4a8f);
  opacity: 0; transition: opacity 0.2s ease;
}
.metric-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 10px 24px rgba(45,74,143,0.12);
  border-color: #c9d6ef;
}
.metric-card:hover::before { opacity: 1; }
.service-card { flex: 1.6; min-width: 250px; }
.mc-top { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; }
.mc-icon {
  width: 22px; height: 22px; flex: none;
  display: flex; align-items: center; justify-content: center;
  border-radius: 7px; font-size: 12px;
  background: var(--brand-light); color: var(--brand);
}
.mc-label { font-size: 11px; color: var(--text-secondary); font-weight: 500; }
.mc-value {
  font-size: 22px; font-weight: 700; line-height: 1.1;
  color: var(--text-primary); font-family: Consolas, Monaco, monospace;
}
.mc-value small { font-size: 13px; font-weight: 500; color: var(--text-secondary); margin-left: 2px; }
.metric-card.lvl-warn .mc-value { color: #e6a23c; }
.metric-card.lvl-error .mc-value { color: var(--danger); }
.mc-bar {
  height: 3px; margin: 7px 0 5px;
  background: #eef1f7; border-radius: 4px; overflow: hidden;
}
.mc-bar i {
  display: block; height: 100%; border-radius: 4px;
  background: linear-gradient(90deg, #6a8ee8, #2d4a8f);
  transition: width 0.5s ease;
}
.metric-card.lvl-warn .mc-bar i { background: linear-gradient(90deg, #f3c677, #e6a23c); }
.metric-card.lvl-error .mc-bar i { background: linear-gradient(90deg, #f78989, #d03050); }
.mc-sub { font-size: 11px; color: var(--text-placeholder); }

.ov-services { display: flex; flex-wrap: wrap; gap: 8px 16px; }
.ov-svc { display: flex; align-items: center; gap: 6px; cursor: pointer; font-size: 12px; }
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
/* 兜底: 所有块级元素 margin 压到极小, 避免任何块级结构产生空白行 */
.markdown-body h1, .markdown-body h2, .markdown-body h3,
.markdown-body h4, .markdown-body h5, .markdown-body h6 { margin: 4px 0 2px; color: var(--text-primary); font-size: 14px; }
.markdown-body h1:first-child, .markdown-body h2:first-child, .markdown-body h3:first-child { margin-top: 0; }
.markdown-body p { margin: 2px 0; }
.markdown-body ul, .markdown-body ol { margin: 2px 0; padding-left: 20px; }
.markdown-body li { margin: 1px 0; }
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
</style>
