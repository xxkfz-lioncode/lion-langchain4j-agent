<template>
  <div class="fd-page">
    <!-- ==================== 顶部 ==================== -->
    <section class="fd-head">
      <div class="head-main">
        <h2 class="head-title">
          <el-icon><Files /></el-icon>
          填表数据 · 已确认结果归档
        </h2>
        <p class="head-sub">
          只展示人工确认过的填表结果。选一个模板，表格列会自动变成该模板的字段；来源、置信度等 AI 侧信息在详情里可追溯。
        </p>
      </div>
      <div class="head-stats">
        <div class="stat">
          <span class="stat-num">{{ total }}</span>
          <span class="stat-label">已确认记录</span>
        </div>
        <div class="stat">
          <span class="stat-num">{{ activeTemplate?.fieldCount || 0 }}</span>
          <span class="stat-label">本模板字段</span>
        </div>
        <div class="stat">
          <span class="stat-num">{{ pageSize === 0 ? '—' : rows.length }}</span>
          <span class="stat-label">当前页</span>
        </div>
      </div>
    </section>

    <!-- ==================== 表格卡片 ==================== -->
    <section class="fd-card">
      <div class="fd-toolbar">
        <el-select
          v-model="templateCode"
          class="tpl-select"
          placeholder="选择模板"
          filterable
          @change="onTemplateChange"
        >
          <el-option
            v-for="t in templates"
            :key="t.id"
            :label="t.name"
            :value="t.code"
          >
            <span class="opt-name">{{ t.name }}</span>
            <span class="opt-meta" :class="{ zero: !t.recordCount }">{{ t.recordCount || 0 }} 条数据</span>
          </el-option>
        </el-select>

        <el-input
          v-model="keyword"
          class="kw-input"
          placeholder="搜索任一字段的值，如公司名 / 手机号"
          clearable
          @input="onKeywordInput"
          @clear="reload"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>

        <div class="toolbar-right">
          <button class="ghost-btn" :disabled="loading" @click="reload">
            <el-icon><Refresh /></el-icon>刷新
          </button>
          <button class="ghost-btn" :disabled="!rows.length || exporting" @click="exportCsv">
            <el-icon><Download /></el-icon>{{ exporting ? '导出中…' : '导出 CSV' }}
          </button>
        </div>
      </div>

      <!-- 未选模板 -->
      <div v-if="!templateCode" class="fd-empty">
        <el-icon><Files /></el-icon>
        <p>先选择一个模板，表格列会自动对应它的字段</p>
      </div>

      <!-- 数据表: 列由模板字段动态生成 -->
      <template v-else>
        <el-table
          v-loading="loading"
          :data="rows"
          class="fd-table"
          stripe
          border
          :max-height="tableHeight"
          @row-click="openDetail"
        >
          <el-table-column type="index" label="#" width="56" align="center" fixed :index="indexMethod" />

          <el-table-column
            v-for="f in columns"
            :key="f.key"
            :label="f.label"
            :min-width="colWidth(f)"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span v-if="row.values && row.values[f.key]" class="cell-value">{{ row.values[f.key] }}</span>
              <span v-else class="cell-empty">—</span>
            </template>
          </el-table-column>

          <el-table-column label="确认时间" width="150" fixed="right">
            <template #default="{ row }">
              <span class="cell-time">{{ formatTime(row.confirmedTime) }}</span>
            </template>
          </el-table-column>

          <el-table-column label="操作" width="76" fixed="right" align="center">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click.stop="openDetail(row)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>

        <!-- 空态 -->
        <div v-if="!loading && !rows.length" class="fd-empty">
          <el-icon><DocumentAdd /></el-icon>
          <template v-if="keyword">
            <p>没有匹配「{{ keyword }}」的记录</p>
            <button class="link-btn" @click="keyword = ''; reload()">清空搜索条件</button>
          </template>
          <template v-else>
            <p>「{{ activeTemplate?.name }}」还没有已确认的数据</p>
            <button class="link-btn" @click="goFill">去智能填表确认一条</button>
          </template>
        </div>

        <!-- 分页 -->
        <div v-if="total > 0" class="fd-pager">
          <span class="pager-tip">共 {{ total }} 条</span>
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="pageSize"
            :total="total"
            :page-sizes="[10, 20, 50, 100]"
            layout="sizes, prev, pager, next, jumper"
            background
            small
            @current-change="loadRecords"
            @size-change="onSizeChange"
          />
        </div>
      </template>
    </section>

    <!-- ==================== 详情抽屉 ==================== -->
    <el-drawer v-model="detailOpen" title="记录详情" size="620px" destroy-on-close>
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <div class="detail-meta">
            <span class="meta-chip">{{ detail.templateName }}</span>
            <span class="meta-chip soft">{{ statusTextOf(detail.status) }}</span>
            <span class="meta-chip soft">{{ detail.costMs }}ms</span>
            <span class="meta-chip soft">#{{ detail.taskId }}</span>
          </div>

          <div class="detail-fields">
            <div v-for="r in detail.results" :key="r.key" class="detail-field">
              <div class="df-head">
                <span class="df-label">{{ r.label }}</span>
                <span class="df-pill" :class="'st-' + toneOf(r.status)">{{ statusTextOf(r.status) }}</span>
              </div>
              <div class="df-value" :class="{ muted: !r.value }">{{ r.value || '（空）' }}</div>
              <div v-if="r.source" class="df-source">依据：<mark>{{ r.source }}</mark></div>
            </div>
          </div>

          <div v-if="detail.inputText" class="detail-source-text">
            <div class="dst-title">原始素材</div>
            <pre class="dst-body">{{ detail.inputText }}</pre>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Files, Search, Refresh, Download, DocumentAdd } from '@element-plus/icons-vue'
import { listFormTemplates, listFormFillRecords, getFormFillTask } from '@/api/formFill'

const route = useRoute()
const router = useRouter()

// ====================== 模板与列 ======================
const templates = ref([])
const templateCode = ref('')
const activeTemplate = computed(() => templates.value.find((t) => t.code === templateCode.value) || null)
/** 表格列 = 模板字段（顺序与模板定义一致） */
const columns = computed(() => activeTemplate.value?.fields || [])

/** 列宽按类型/格式估算: 长文本给宽, 邮箱网址次之, 短值给窄, 避免表格过度横向滚动 */
function colWidth(field) {
  if (field.type === 'text') return 260
  if (field.format === 'email' || field.format === 'url') return 200
  if (field.type === 'string') return 160
  return 130
}

async function loadTemplates() {
  try {
    templates.value = (await listFormTemplates(false)) || []
    if (templates.value.length && !templateCode.value) {
      // 从工作台卡片跳转时带上 templateCode, 直接进入对应模板的数据
      const wanted = route.query.templateCode
      const valid = templates.value.some((t) => t.code === wanted)
      templateCode.value = valid ? wanted : templates.value[0].code
      loadRecords()
    }
  } catch (e) { /* 拦截器已提示 */ }
}

function onTemplateChange() {
  // 同步到 URL: 刷新页面或复制链接时仍停留在同一模板
  router.replace({ query: { ...route.query, templateCode: templateCode.value } })
  page.value = 1
  keyword.value = ''
  rows.value = []
  total.value = 0
  loadRecords()
}

// ====================== 列表 ======================
const rows = ref([])
const loading = ref(false)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const keyword = ref('')
const tableHeight = 'calc(100vh - 330px)'

async function loadRecords() {
  if (!templateCode.value) return
  loading.value = true
  try {
    const res = await listFormFillRecords({
      templateCode: templateCode.value,
      keyword: keyword.value.trim() || undefined,
      page: page.value,
      size: pageSize.value
    })
    rows.value = res.records || []
    total.value = res.total || 0
  } catch (e) {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reload() {
  page.value = 1
  loadRecords()
}

function onSizeChange() {
  page.value = 1
  loadRecords()
}

/** 序号跨页连续(第 2 页从 21 开始), 而非每页都从 1 重排 */
function indexMethod(index) {
  return (page.value - 1) * pageSize.value + index + 1
}

/** 关键字防抖: 避免每敲一个字符打一次库 */
let searchTimer = null
function onKeywordInput() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(reload, 350)
}

/** 回到工作台并自动选中同一模板, 形成闭环 */
function goFill() {
  router.push({
    path: '/form-fill',
    query: templateCode.value ? { templateCode: templateCode.value } : {}
  })
}

// ====================== 导出 CSV ======================
const exporting = ref(false)

/** 拉取当前筛选下的全部记录(上限 2000 条, 防止误操作把库拖垮) */
async function fetchAllForExport() {
  const all = []
  const size = 100
  let current = 1
  while (all.length < 2000) {
    const res = await listFormFillRecords({
      templateCode: templateCode.value,
      keyword: keyword.value.trim() || undefined,
      page: current,
      size
    })
    const list = res.records || []
    all.push(...list)
    if (!list.length || all.length >= (res.total || 0)) break
    current++
  }
  return all.slice(0, 2000)
}

function escapeCsv(value) {
  const text = value == null ? '' : String(value)
  return /[",\n\r]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}

async function exportCsv() {
  exporting.value = true
  try {
    const list = await fetchAllForExport()
    if (!list.length) return ElMessage.warning('没有可导出的数据')
    const header = [...columns.value.map((f) => f.label), '确认时间']
    const lines = [header.map(escapeCsv).join(',')]
    for (const row of list) {
      const cells = columns.value.map((f) => escapeCsv(row.values?.[f.key]))
      cells.push(escapeCsv(formatTime(row.confirmedTime)))
      lines.push(cells.join(','))
    }
    // BOM: 避免 Excel 打开中文乱码
    const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `${activeTemplate.value?.name || '填表数据'}_${today()}.csv`
    link.click()
    URL.revokeObjectURL(url)
    ElMessage.success(`已导出 ${list.length} 条记录`)
  } catch (e) {
    ElMessage.error('导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

// ====================== 详情 ======================
const detailOpen = ref(false)
const detailLoading = ref(false)
const detail = ref(null)

async function openDetail(row) {
  if (!row?.taskId) return
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getFormFillTask(row.taskId)
  } catch (e) {
    detailOpen.value = false
  } finally {
    detailLoading.value = false
  }
}

// ====================== 展示工具 ======================
const STATUS_TEXT = {
  AUTO: 'AI 已填',
  NEED_CONFIRM: '待确认',
  EMPTY: '未识别',
  DROPPED: '已丢弃',
  MODIFIED: '已修正',
  PENDING: '处理中',
  EXTRACTED: '待确认',
  CONFIRMED: '已确认',
  CANCELLED: '已取消',
  FAILED: '失败'
}

function statusTextOf(status) {
  return STATUS_TEXT[status] || status || '—'
}

function toneOf(status) {
  if (status === 'AUTO') return 'ok'
  if (status === 'NEED_CONFIRM') return 'warn'
  if (status === 'EMPTY') return 'bad'
  if (status === 'DROPPED') return 'drop'
  return 'mod'
}

function formatTime(time) {
  if (!time) return '—'
  return String(time).replace('T', ' ').slice(0, 16)
}

function today() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`
}

onMounted(loadTemplates)
</script>

<style scoped>
.fd-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 4px 2px 18px;
  min-height: 100%;
}

/* ---------- 顶部 ---------- */
.fd-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  padding: 20px 24px;
  border-radius: 14px;
  background: linear-gradient(120deg, #f6f8ff 0%, #eef2ff 55%, #f9fbff 100%);
  border: 1px solid #e6ebff;
}
.head-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 19px;
  font-weight: 700;
  color: #1f2a44;
}
.head-title .el-icon { color: var(--brand, #4f46e5); }
.head-sub {
  margin: 8px 0 0;
  max-width: 760px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #6b7488;
}
.head-stats { display: flex; gap: 8px; flex: none; }
.stat {
  min-width: 84px;
  padding: 10px 14px;
  border-radius: 11px;
  background: #fff;
  border: 1px solid #e9edf9;
  text-align: center;
}
.stat-num {
  display: block;
  font-size: 17px;
  font-weight: 700;
  color: #2b3550;
  line-height: 1.2;
}
.stat-label {
  display: block;
  margin-top: 3px;
  font-size: 11px;
  color: #98a1b3;
}

/* ---------- 卡片与工具条 ---------- */
.fd-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  padding: 14px 16px 10px;
  border-radius: 14px;
  background: #fff;
  border: 1px solid var(--line, #e8ecf5);
}
.fd-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.tpl-select { width: 200px; }
.kw-input { width: 320px; }
.toolbar-right { margin-left: auto; display: flex; gap: 8px; }
.opt-name { float: left; }
.opt-meta { float: right; margin-left: 16px; font-size: 11px; color: #5b8def; }
.opt-meta.zero { color: #c3c9d8; }
.ghost-btn {
  display: flex;
  align-items: center;
  gap: 5px;
  height: 32px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #e4e8f2;
  background: #fff;
  color: #4b5568;
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.15s;
}
.ghost-btn:hover:not(:disabled) { border-color: #c3ccff; color: var(--brand, #4f46e5); }
.ghost-btn:disabled { opacity: 0.5; cursor: not-allowed; }

/* ---------- 表格 ---------- */
.fd-table { width: 100%; }
.fd-table :deep(.el-table__row) { cursor: pointer; }
.cell-value { color: #2b3550; }
.cell-empty { color: #c9cede; }
.cell-time { color: #8c93a6; font-size: 12px; }

/* ---------- 空态 ---------- */
.fd-empty {
  flex: 1;
  min-height: 300px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #a3a9ba;
}
.fd-empty .el-icon { font-size: 40px; color: #d6ddf0; }
.fd-empty p { margin: 0; font-size: 12.5px; }
.link-btn {
  border: 0;
  background: transparent;
  color: var(--brand, #4f46e5);
  font-size: 12.5px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
}
.link-btn:hover { background: #eef2ff; }

/* ---------- 分页 ---------- */
.fd-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 2px 4px;
}
.pager-tip { font-size: 12px; color: #98a1b3; }

/* ---------- 详情 ---------- */
.detail-body { display: flex; flex-direction: column; gap: 14px; }
.detail-meta { display: flex; flex-wrap: wrap; gap: 6px; }
.meta-chip {
  font-size: 11px;
  padding: 3px 8px;
  border-radius: 6px;
  background: #eef2ff;
  color: #4f46e5;
  font-weight: 600;
}
.meta-chip.soft { background: #f2f4f9; color: #7b83a8; font-weight: 500; }
.detail-fields { display: flex; flex-direction: column; gap: 8px; }
.detail-field {
  padding: 10px 12px;
  border: 1px solid #edf0f7;
  border-radius: 10px;
  background: #fcfdff;
}
.df-head { display: flex; align-items: center; gap: 8px; margin-bottom: 5px; }
.df-label { font-size: 12.5px; font-weight: 600; color: #2b3550; }
.df-pill {
  font-size: 10.5px;
  padding: 1px 7px;
  border-radius: 5px;
  background: #f2f4f9;
  color: #7b83a8;
}
.df-pill.st-ok { background: #e8f8f0; color: #0f9d68; }
.df-pill.st-warn { background: #fef4e2; color: #b45309; }
.df-pill.st-bad { background: #fdeeeb; color: #d9503f; }
.df-pill.st-mod { background: #eef2ff; color: #4f46e5; }
.df-value { font-size: 12.5px; color: #2b3550; word-break: break-all; }
.df-value.muted { color: #c9cede; }
.df-source { margin-top: 5px; font-size: 11px; color: #98a1b3; }
.df-source mark {
  background: #fff4d6;
  color: #7a5b12;
  padding: 1px 4px;
  border-radius: 3px;
}
.detail-source-text { border-top: 1px solid #f1f3f9; padding-top: 12px; }
.dst-title { font-size: 12px; font-weight: 600; color: #4b5568; margin-bottom: 6px; }
.dst-body {
  margin: 0;
  max-height: 220px;
  overflow: auto;
  padding: 10px 12px;
  border-radius: 9px;
  background: #f8faff;
  border: 1px solid #eef2fc;
  font-size: 11.5px;
  line-height: 1.75;
  color: #6b7488;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
}

/* ---------- 响应式 ---------- */
@media (max-width: 1180px) {
  .head-stats { display: none; }
  .kw-input { width: 220px; }
}
@media (max-width: 860px) {
  .fd-head { flex-direction: column; align-items: flex-start; }
  .tpl-select, .kw-input { width: 100%; }
  .toolbar-right { margin-left: 0; }
}
</style>
