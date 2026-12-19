<template>
  <div class="page">
    <el-card shadow="never">
      <!-- 工具栏 -->
      <div class="toolbar">
        <el-input
          v-model="keywordInput"
          placeholder="关键字搜索(不区分大小写)"
          clearable
          style="width: 260px"
          @keyup.enter="applyFilter"
          @clear="applyFilter"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-select v-model="level" style="width: 120px" @change="load(true)">
          <el-option label="全部级别" value="" />
          <el-option label="ERROR" value="ERROR" />
          <el-option label="WARN" value="WARN" />
          <el-option label="INFO" value="INFO" />
          <el-option label="DEBUG" value="DEBUG" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 240px"
          @change="load(true)"
        />
        <el-select v-model="lines" style="width: 130px" @change="load(true)">
          <el-option label="100 行" :value="100" />
          <el-option label="200 行" :value="200" />
          <el-option label="500 行" :value="500" />
          <el-option label="1000 行" :value="1000" />
          <el-option label="2000 行" :value="2000" />
        </el-select>
        <el-button type="primary" @click="applyFilter"><el-icon><Search /></el-icon>查询</el-button>
        <el-button @click="load(true)"><el-icon><Refresh /></el-icon>刷新</el-button>
        <div class="spacer" />
        <el-tooltip :content="autoRefresh ? '关闭自动刷新' : '每 5 秒自动刷新'">
          <el-switch v-model="autoRefresh" active-text="自动" @change="toggleAutoRefresh" />
        </el-tooltip>
        <el-button @click="download"><el-icon><Download /></el-icon>下载</el-button>
      </div>

      <!-- 状态栏 -->
      <div class="status-bar">
        <span class="stat"><el-icon><Document /></el-icon> 文件: <b>{{ data.file || '—' }}</b></span>
        <el-divider direction="vertical" />
        <span class="stat">总行数: <b>{{ data.totalLines ?? '—' }}</b></span>
        <el-divider direction="vertical" />
        <span class="stat">匹配: <b class="accent">{{ data.matchedCount ?? '—' }}</b></span>
        <el-divider direction="vertical" />
        <span class="stat">显示: <b>{{ data.lines?.length || 0 }}</b> 行</span>
        <span v-if="data.truncated" class="truncated-hint">仅显示最近 {{ lines }} 行匹配</span>
      </div>

      <!-- 无日志文件提示 -->
      <el-alert
        v-if="data.exists === false"
        :title="data.message"
        type="warning"
        show-icon
        :closable="false"
        class="log-alert"
      />

      <!-- 日志内容 -->
      <div ref="logViewerRef" v-loading="loading" class="log-viewer" @scroll="handleScroll">
        <div v-if="data.exists !== false" class="log-line" v-for="(line, i) in data.lines" :key="i">
          <span class="line-no">{{ i + 1 }}</span>
          <span class="line-text" :class="levelClass(line)">{{ line }}</span>
        </div>
        <div v-if="data.exists !== false && !data.lines?.length" class="log-empty">
          没有匹配的日志{{ keyword || level ? '，试试调整过滤条件' : '' }}
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, onActivated, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, Refresh, Download, Document } from '@element-plus/icons-vue'
import { queryOpsLogs } from '@/api/ops'

const logViewerRef = ref()
const keywordInput = ref('')
const keyword = ref('')
const level = ref('')
const dateRange = ref(null) // [startDate, endDate], 格式 yyyy-MM-dd
const lines = ref(200)
const data = ref({ file: '', totalLines: null, matchedCount: null, lines: [], exists: true, truncated: false, message: '' })
const loading = ref(false)
const autoRefresh = ref(false)
const stickToBottom = ref(true) // 是否贴底跟随最新(用户手动上翻看历史时置 false)
let timer = null

/** 滚动到底部(最新日志) */
function scrollToBottom() {
  nextTick(() => {
    const el = logViewerRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

/** 用户手动滚动: 距底部 <40px 视为贴底 */
function handleScroll() {
  const el = logViewerRef.value
  if (!el) return
  stickToBottom.value = el.scrollHeight - el.scrollTop - el.clientHeight < 40
}

function applyFilter() {
  keyword.value = keywordInput.value?.trim() || ''
  load(true)
}

/**
 * @param {boolean} forceScroll 主动操作(查询/刷新/切回)强制滚到底; 自动刷新时遵循用户位置
 */
async function load(forceScroll = true) {
  loading.value = true
  try {
    data.value = await queryOpsLogs({
      keyword: keyword.value,
      level: level.value,
      lines: lines.value,
      startDate: dateRange.value?.[0] || '',
      endDate: dateRange.value?.[1] || ''
    })
    if (forceScroll || stickToBottom.value) scrollToBottom()
  } catch (e) {
    ElMessage.error('查询日志失败: ' + (e.message || '未知错误'))
  } finally {
    loading.value = false
  }
}

function toggleAutoRefresh(on) {
  if (timer) { clearInterval(timer); timer = null }
  if (on) timer = setInterval(() => load(false), 5000)
}

function levelClass(line) {
  if (/\bERROR\b/.test(line)) return 'lv-error'
  if (/\bWARN\b/.test(line)) return 'lv-warn'
  if (/\bINFO\b/.test(line)) return 'lv-info'
  if (/\bDEBUG\b/.test(line)) return 'lv-debug'
  return ''
}

function download() {
  const text = (data.value.lines || []).join('\n')
  if (!text) { ElMessage.warning('没有可下载的日志'); return }
  const blob = new Blob([text], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `lion-agent-${new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')}.log`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(() => load(true))
// keep-alive 切回该页时重新加载并滚到底部(用户看到最新日志)
onActivated(() => load(true))
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>

<style scoped>
.page { height: 100%; }
.page :deep(.el-card) { height: 100%; display: flex; flex-direction: column; }
.page :deep(.el-card__body) { flex: 1; display: flex; flex-direction: column; min-height: 0; }

.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.spacer { flex: 1; }

.status-bar {
  display: flex; align-items: center; flex-wrap: wrap; gap: 6px;
  padding: 8px 12px; margin-bottom: 10px;
  background: var(--bg-page); border: 1px solid var(--border-light); border-radius: 8px;
  font-size: 12px; color: var(--text-secondary);
}
.stat { display: inline-flex; align-items: center; gap: 4px; }
.stat b { color: var(--text-primary); font-weight: 600; }
.stat b.accent { color: var(--brand); }
.truncated-hint { margin-left: auto; color: #e6a23c; }

.log-alert { margin-bottom: 10px; }

.log-viewer {
  flex: 1; min-height: 0; overflow: auto;
  background: #1b2a4a; border-radius: 8px;
  padding: 10px 0;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px; line-height: 1.7;
}
.log-line { display: flex; padding: 0 12px; white-space: pre; }
.log-line:hover { background: rgba(255, 255, 255, 0.06); }
.line-no {
  flex: none; width: 48px; text-align: right;
  padding-right: 12px; margin-right: 12px;
  color: #6b7fa8; user-select: none;
  border-right: 1px solid #33436a;
}
.line-text { color: #d6deef; }
.lv-error { color: #ff8080; }
.lv-warn { color: #ffcf6b; }
.lv-info { color: #8fd0ff; }
.lv-debug { color: #9aa8c4; }
.log-empty { padding: 40px; text-align: center; color: var(--text-placeholder); }
</style>
