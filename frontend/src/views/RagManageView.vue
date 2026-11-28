<template>
  <div class="rag-manage-page">
    <div class="page-card">
      <!-- 顶部工具条: 上传 / 搜索 / 统计 / 刷新 -->
      <div class="toolbar">
        <div class="toolbar-left">
          <el-upload
            action="#"
            :http-request="handleUpload"
            :show-file-list="false"
            :before-upload="beforeUpload"
            accept=".txt,.md,.markdown,.pdf,.docx,.xlsx,.xls,.pptx"
            multiple
            :disabled="uploading"
          >
            <el-button type="primary" :icon="UploadFilled" :loading="uploading"
                       title="支持 PDF / DOCX / XLSX / XLS / MD / TXT, 单个 ≤ 20MB">
              上传文档
            </el-button>
          </el-upload>
          <el-input
            v-model="keyword"
            class="search-input"
            placeholder="搜索文件名"
            clearable
            :prefix-icon="Search"
            @clear="onFilterChange"
            @keyup.enter="onFilterChange"
          />
          <el-select
            v-model="filters.status"
            class="filter-select"
            placeholder="状态"
            clearable
            @change="onFilterChange"
          >
            <el-option label="待解析" :value="0" />
            <el-option label="已解析" :value="1" />
            <el-option label="解析中" :value="2" />
            <el-option label="失败" :value="3" />
          </el-select>
          <el-select
            v-model="filters.fileType"
            class="filter-select"
            placeholder="格式"
            clearable
            @change="onFilterChange"
          >
            <el-option v-for="t in FILE_TYPES" :key="t" :label="t.toUpperCase()" :value="t" />
          </el-select>
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="上传起"
            end-placeholder="上传止"
            class="filter-date"
            @change="onFilterChange"
          />
        </div>
        <div class="toolbar-right">
          <span class="stat-chip" :title="'满足当前筛选条件的文档总数'">文档 {{ total }}</span>
          <span class="stat-chip">片段 {{ segments }}</span>
          <el-button circle :icon="Refresh" :disabled="loadingDocs" @click="loadDocuments" />
        </div>
      </div>

      <!-- 上传能力提示: 支持格式 / 大小限制 / 增强能力与明确边界, 与上传校验保持一致 -->
      <div class="upload-hint">
        <span class="hint-label">支持格式</span>
        <span class="fmt-chip fmt-pdf">PDF</span>
        <span class="fmt-chip fmt-docx">DOCX</span>
        <span class="fmt-chip fmt-xlsx">XLSX / XLS</span>
        <span class="fmt-chip fmt-pptx">PPTX</span>
        <span class="fmt-chip fmt-md">MD</span>
        <span class="fmt-chip fmt-txt">TXT</span>
        <span class="hint-divider">·</span>
        <span>单个文件 ≤ 20MB</span>
        <span class="hint-divider">·</span>
        <span class="hint-note">PDF/PPT 可提取表格与内嵌图片；扫描件、.ppt/.doc 老格式暂不支持</span>
      </div>

      <!-- 批量操作栏: 勾选文档后出现 -->
      <div v-if="selection.length" class="batch-bar">
        <span class="batch-count">已选 {{ selection.length }} 项</span>
        <div class="batch-ops">
          <el-button size="small" type="primary" @click="openParseDialog(selectionDocs)">
            解析所选
          </el-button>
          <el-button size="small" type="danger" plain @click="handleBatchDelete">
            删除所选
          </el-button>
        </div>
      </div>

      <!-- 全宽文档表格 -->
      <el-table
        :data="files"
        v-loading="loadingDocs"
        class="doc-table"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <!-- 展开行: 次要元数据(存储/摘要/切分参数/重试/错误详情), 避免主表格列过多 -->
        <el-table-column type="expand" width="36">
          <template #default="{ row }">
            <div class="doc-detail">
              <div><span>存储方式</span>{{ row.storageType || '-' }}</div>
              <div><span>内容摘要</span><code :title="row.fileHash">{{ row.hashShort }}</code></div>
              <div><span>切分参数</span>{{ row.segmentSize ?? '-' }} 字 / 重叠 {{ row.overlapSize ?? '-' }} 字</div>
              <div><span>解析触发次数</span>{{ row.retryCount ?? 0 }}</div>
              <div><span>最近更新</span>{{ row.updateTimeText || '-' }}</div>
              <div><span>错误原因</span>{{ row.errorMsg || '-' }}</div>
            </div>
          </template>
        </el-table-column>
        <!-- 编号列: 生产管理页惯例放第一列(rag_document 主键, 引用溯源/向量片段/日志排错都以它为键) -->
        <el-table-column label="编号" width="80" align="center" prop="id" sortable>
          <template #default="{ row }">
            <span class="doc-id" :title="'文档编号(rag_document 主键 docId, 引用溯源/日志排错用)'">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column label="文档" min-width="280">
          <template #default="{ row }">
            <div class="doc-cell">
              <el-icon class="doc-icon" :class="'type-' + (row.fileType || 'txt')">
                <Document />
              </el-icon>
              <div class="doc-text">
                <div class="doc-name">{{ row.fileName }}</div>
                <div v-if="row.splitterPattern" class="doc-sub">正则 {{ row.splitterPattern }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 0" type="warning" effect="light" round>待解析</el-tag>
            <el-tooltip v-else-if="row.status === 2" content="后台解析中, 进度自动刷新" placement="top">
              <el-tag type="primary" effect="light" round>解析中 {{ row.progress ?? 0 }}%</el-tag>
            </el-tooltip>
            <el-tooltip v-else-if="row.status === 3" :content="row.errorMsg || '解析失败'" placement="top">
              <el-tag type="danger" effect="light" round>解析失败</el-tag>
            </el-tooltip>
            <el-tag v-else type="success" effect="light" round>已解析</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="片段数" width="90" align="center" prop="segmentCount" sortable>
          <template #default="{ row }">
            <!-- 已解析: 片段数可点击打开片段抽屉; 其余显示 '-' -->
            <span
              v-if="row.status === 1"
              class="seg-link"
              title="点击查看片段明细(切分结果)"
              @click="openSegments(row)"
            >{{ row.segmentCount }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="大小" width="100" align="center" prop="fileSize" sortable>
          <template #default="{ row }">{{ row.sizeText }}</template>
        </el-table-column>
        <el-table-column label="版本" width="72" align="center" prop="versionNo">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" round>v{{ row.versionNo || 1 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="切分方式" width="150" align="center">
          <template #default="{ row }">
            <span v-if="row.splitterText" class="split-text" :title="row.splitterTitle">
              {{ row.splitterText }}
            </span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="上传人" width="110" align="center" prop="uploadBy">
          <template #default="{ row }">{{ row.uploadBy || '-' }}</template>
        </el-table-column>
        <!-- prop 用原始 createTime(字典序即时间序); 展示走格式化的 timeText -->
        <el-table-column label="上传时间" width="160" align="center" prop="createTime" sortable>
          <template #default="{ row }">{{ row.timeText }}</template>
        </el-table-column>
        <el-table-column label="解析时间" width="160" align="center" prop="parseTime" sortable>
          <template #default="{ row }">{{ row.parseTimeText || '-' }}</template>
        </el-table-column>
        <el-table-column label="解析耗时" width="105" align="center" prop="parseDurationMs" sortable>
          <template #default="{ row }">{{ row.durationText }}</template>
        </el-table-column>
        <el-table-column label="最近操作" width="170" align="center">
          <template #default="{ row }">
            <div>{{ row.updateBy || '-' }}</div>
            <div v-if="row.updateTimeText" class="cell-sub">{{ row.updateTimeText }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.filePath" link type="info" @click="openPreview(row)">
              预览
            </el-button>
            <el-button link type="info" @click="openVersions(row)">版本</el-button>
            <el-button
              link
              type="primary"
              :disabled="row.status === 2"
              @click="openParseDialog([row])"
            >
              {{ row.status === 3 ? '重试解析' : row.status === 0 ? '解析' : '重新解析' }}
            </el-button>
            <el-button link type="danger" :disabled="row.status === 2" @click="handleDelete(row)">
              删除
            </el-button>
            <el-button v-if="row.filePath" link @click="handleDownload(row)">
              下载
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty
            description="暂无文档 — 上传后勾选并点「解析」入库, 再到「知识问答」提问"
            :image-size="90"
          />
        </template>
      </el-table>

      <!-- 服务端分页: 筛选/翻页都走后端, 前端不再全量捞列表 -->
      <div class="table-footer">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          background
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="loadDocuments"
          @size-change="onSizeChange"
        />
      </div>
    </div>

    <!-- 解析弹窗: 切分参数在此选择(替代原来常驻左栏的表单) -->
    <el-dialog v-model="parseDialog.visible" title="解析入库" width="540px" :close-on-click-modal="false">
      <div class="parse-targets">
        <template v-if="parseDialog.targets.length === 1">
          将解析 <b>{{ parseDialog.targets[0].fileName }}</b>
          <el-tag v-if="parseDialog.targets[0].status === 1" type="warning" size="small" effect="light">
            重新解析, 现有 {{ parseDialog.targets[0].segmentCount || 0 }} 个片段将被清除
          </el-tag>
        </template>
        <template v-else>
          将解析 <b>{{ parseDialog.targets.length }} 个文档</b>
          <el-tag v-if="reParseCountInDialog" type="warning" size="small" effect="light">
            含 {{ reParseCountInDialog }} 个已解析(旧片段将被清除重建)
          </el-tag>
        </template>
      </div>

      <div v-if="splitters.length" class="split-box">
        <div class="split-row">
          <span class="split-label">切分方式</span>
          <el-select v-model="splitForm.type" class="split-select" @change="onSplitterChange">
            <el-option v-for="s in splitters" :key="s.code" :label="s.label" :value="s.code" />
          </el-select>
        </div>
        <div class="split-desc">{{ currentSplitter && currentSplitter.description }}</div>

        <div class="split-row split-row-adv">
          <el-switch v-model="advanced" />
          <span class="split-adv-label">自定义参数</span>
          <span class="split-adv-tip">默认 {{ currentSplitter?.defaultSegmentSize ?? '-' }}/{{ currentSplitter?.defaultOverlap ?? '-' }}</span>
        </div>
        <template v-if="advanced">
          <div class="split-row">
            <span class="split-label">块大小</span>
            <el-input-number
              v-model="splitForm.segmentSize"
              size="small"
              class="split-num"
              :min="minSize"
              :max="maxSize"
            />
            <span class="split-label">重叠</span>
            <el-input-number
              v-model="splitForm.overlap"
              size="small"
              class="split-num"
              :min="0"
              :max="maxSize"
            />
          </div>
          <el-input
            v-if="currentSplitter && currentSplitter.patternSupported"
            v-model="splitForm.pattern"
            class="split-pattern"
            size="small"
            :placeholder="currentSplitter.defaultPattern"
          />
          <div v-if="currentSplitter && currentSplitter.patternHint" class="split-desc">
            {{ currentSplitter.patternHint }}
          </div>
        </template>
      </div>

      <template #footer>
        <el-button @click="parseDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="triggering" @click="confirmParse">
          开始解析
        </el-button>
      </template>
    </el-dialog>

    <!-- 文档预览弹窗: PDF 原生查看器 / Markdown 渲染 / 纯文本, 按后端返回的 mode 切换 -->
    <el-dialog
      v-model="previewDlg.visible"
      :title="`预览 · ${previewDlg.doc?.fileName || ''}`"
      width="82%"
      top="4vh"
      destroy-on-close
      @closed="cleanupPreview"
    >
      <div v-if="!previewDlg.loading" class="preview-meta">
        <el-tag size="small" effect="plain">{{ (previewDlg.fileType || '').toUpperCase() }}</el-tag>
        <span v-if="previewDlg.mode === 'native'">
          {{
            {
              pdf: 'PDF 原文预览', docx: 'Word 原文预览', pptx: 'PPT 原文预览',
              xls: 'Excel 原文预览', xlsx: 'Excel 原文预览'
            }[previewDlg.fileType] || '原文预览'
          }}
        </span>
        <span v-else-if="previewDlg.mode === 'markdown'">Markdown 原文预览</span>
        <span v-else>纯文本原文</span>
        <span v-if="previewDlg.imageCount" class="preview-img-hint">
          · 含 {{ previewDlg.imageCount }} 张内嵌图片，可在「图片资源」页查看
        </span>
        <span v-if="previewDlg.truncated" class="preview-truncated">内容过长已截断</span>
      </div>
      <div v-loading="previewDlg.loading" class="preview-body">
        <iframe v-if="previewDlg.pdfUrl" :src="previewDlg.pdfUrl" class="preview-pdf" title="PDF 原文预览"></iframe>
        <div v-else-if="previewDlg.docxReady" ref="previewDocxRef" class="preview-docx"></div>
        <div v-else-if="previewDlg.pptxReady" ref="previewPptxRef" class="preview-pptx"></div>
        <div v-else-if="previewDlg.sheets.length" class="preview-xlsx">
          <el-tabs v-model="previewDlg.activeSheet" class="xlsx-tabs">
            <el-tab-pane
              v-for="sheet in previewDlg.sheets"
              :key="sheet.name"
              :name="sheet.name"
            >
              <template #label>
                {{ sheet.name }}
                <span v-if="sheet.truncated" class="xlsx-truncated" title="行数过多仅渲染前 2000 行">截断</span>
              </template>
              <div class="xlsx-sheet" v-html="sheet.html"></div>
            </el-tab-pane>
          </el-tabs>
        </div>
        <div v-else-if="previewDlg.html" class="preview-md" v-html="previewDlg.html"></div>
        <pre v-else-if="previewDlg.text" class="preview-text">{{ previewDlg.text }}</pre>
        <el-empty v-else-if="!previewDlg.loading" description="暂无可预览内容" />
      </div>
      <template #footer>
        <el-button @click="previewDlg.visible = false">关闭</el-button>
        <el-button v-if="previewDlg.doc?.filePath" type="primary" @click="handleDownload(previewDlg.doc)">
          下载原文
        </el-button>
      </template>
    </el-dialog>

    <!-- 版本历史抽屉: 同名覆盖更新归档的旧版本(可下载原文副本) -->
    <el-drawer
      v-model="versionDrawer.visible"
      :title="`版本历史 · ${versionDrawer.doc?.fileName || ''}`"
      size="620px"
    >
      <div class="version-current">
        当前 <b>v{{ versionDrawer.doc?.versionNo || 1 }}</b> · 向量库始终以当前版本为准；
        同名文档上传新内容会自动归档旧版本，并重新解析替换向量
      </div>
      <el-table
        v-loading="versionDrawer.loading"
        :data="versionDrawer.list"
        empty-text="暂无历史版本（同名文档上传新内容后自动归档）"
      >
        <el-table-column label="版本" width="72" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" round>v{{ row.versionNo }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="版本信息" min-width="300">
          <template #default="{ row }">
            <div>上传：{{ row.uploadBy || '-' }} · {{ formatTimeText(row.createTime) || '-' }}</div>
            <div class="cell-sub">
              归档：{{ row.archivedBy || '-' }} · {{ formatTimeText(row.archivedTime) || '-' }}
              · {{ formatSize(row.fileSize) }} · {{ row.segmentCount ?? 0 }} 片段
            </div>
            <div class="cell-sub" :title="row.fileHash">
              摘要 {{ row.fileHash ? `${row.fileHash.slice(0, 12)}…` : '-' }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="downloadVersion(row)">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 片段明细抽屉: 查看切分结果(rag_segment), 支持搜索/复制/跳转向量库 -->
    <RagSegmentDrawer v-model="segDrawer.visible" :document="segDrawer.doc" />
  </div>
</template>

<script setup>
import { ref, computed, nextTick, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { UploadFilled, Document, Refresh, Search } from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { init as initPptxPreview } from 'pptx-preview'
import { renderAsync as renderDocxPreview } from 'docx-preview'
import * as XLSX from 'xlsx'
import {
  uploadRagFiles,
  parseRagDocument,
  getRagDocuments,
  deleteRagDocument,
  batchDeleteRagDocuments,
  downloadRagDocument,
  getRagPreview,
  getRagVersions,
  downloadRagVersion,
  getRagSplitters
} from '@/api/rag'
import RagSegmentDrawer from '@/components/RagSegmentDrawer.vue'

// ---------------- 数据 ----------------

const files = ref([])
const segments = ref(0)
const keyword = ref('')
const loadingDocs = ref(false)
const uploading = ref(false)

/** 格式筛选选项(与上传白名单一致) */
const FILE_TYPES = ['pdf', 'docx', 'pptx', 'xlsx', 'xls', 'md', 'txt']

/** 筛选条件: 状态/格式/上传时间范围(空 = 不筛) */
const filters = ref({ status: null, fileType: '', dateRange: null })
/** 服务端分页状态 */
const page = ref(1)
const size = ref(10)
const total = ref(0)

/** 片段明细抽屉: v-model 开关 + 目标文档 */
const segDrawer = ref({ visible: false, doc: null })

/** 打开片段抽屉(仅已解析文档; 片段数列点击入口) */
function openSegments(row) {
  if (row.status !== 1) return
  segDrawer.value = { visible: true, doc: row }
}

/** 筛选变化: 回到第 1 页重新拉取 */
function onFilterChange() {
  page.value = 1
  loadDocuments()
}

/** 每页条数变化: 回到第 1 页重新拉取 */
function onSizeChange() {
  page.value = 1
  loadDocuments()
}

/** 增删后刷新; 若当前页已空且不是第 1 页, 回退一页(避免停在空页) */
async function refreshAfterChange() {
  await loadDocuments(true)
  if (!files.value.length && page.value > 1) {
    page.value -= 1
    await loadDocuments(true)
  }
}

// ---------------- 切分方式(解析弹窗参数) ----------------

/** 后端支持的切分方式(由 SplitterType 枚举下发); 接口不可用时为空, 解析走后端默认切分 */
const splitters = ref([])
/** 解析使用的切分方式; 记住上次选择, 刷新页面不丢(仅前端偏好) */
const SPLIT_STORE_KEY = 'rag-split-preference'
const splitForm = ref({ type: 'recursive', segmentSize: null, overlap: null, pattern: '' })
/** 是否展开自定义参数(块大小 / 重叠 / 正则); 不展开时由后端取该方式默认值 */
const advanced = ref(false)
const currentSplitter = computed(() => splitters.value.find((s) => s.code === splitForm.value.type))
const minSize = computed(() => currentSplitter.value?.minSegmentSize ?? 50)
const maxSize = computed(() => currentSplitter.value?.maxSegmentSize ?? 4000)

/** 切换切分方式: 回填该方式的默认参数并记住选择 */
function onSplitterChange() {
  applySplitterDefaults()
  saveSplitPreference()
}

/** 把当前方式的默认参数回填到表单 */
function applySplitterDefaults() {
  const s = currentSplitter.value
  if (!s) return
  splitForm.value.segmentSize = s.defaultSegmentSize
  splitForm.value.overlap = s.defaultOverlap
  splitForm.value.pattern = s.patternSupported ? s.defaultPattern || '' : ''
}

/** 记住本次选择(仅前端偏好, 失败不影响解析) */
function saveSplitPreference() {
  try {
    localStorage.setItem(
      SPLIT_STORE_KEY,
      JSON.stringify({
        type: splitForm.value.type,
        advanced: advanced.value,
        segmentSize: splitForm.value.segmentSize,
        overlap: splitForm.value.overlap,
        pattern: splitForm.value.pattern
      })
    )
  } catch (e) {
    // 隐私模式等场景 localStorage 不可用, 忽略
  }
}

/** 恢复上次选择; 方式已不存在(后端下线)返回 false, 由调用方回填默认值 */
function restoreSplitPreference() {
  try {
    const raw = localStorage.getItem(SPLIT_STORE_KEY)
    if (!raw) return false
    const saved = JSON.parse(raw)
    if (!saved || !splitters.value.some((s) => s.code === saved.type)) return false
    const target = splitters.value.find((s) => s.code === saved.type)
    splitForm.value.type = saved.type
    advanced.value = !!saved.advanced
    splitForm.value.segmentSize = saved.segmentSize ?? target.defaultSegmentSize
    splitForm.value.overlap = saved.overlap ?? target.defaultOverlap
    splitForm.value.pattern =
      saved.pattern || (target.patternSupported ? target.defaultPattern || '' : '')
    return true
  } catch (e) {
    return false
  }
}

/** 组装解析参数: 未展开自定义参数时只传方式, 其余由后端取该方式默认值 */
function splitOptions() {
  const options = { splitterType: splitForm.value.type }
  if (advanced.value) {
    options.segmentSize = splitForm.value.segmentSize
    options.overlap = splitForm.value.overlap
    if (currentSplitter.value?.patternSupported) options.pattern = splitForm.value.pattern
  }
  return options
}

/** 拉取后端支持的切分方式并恢复上次选择(接口不可用则隐藏选择区, 解析走后端默认切分) */
async function loadSplitters() {
  try {
    splitters.value = (await getRagSplitters()) || []
  } catch (e) {
    splitters.value = []
    return
  }
  if (!splitters.value.length) return
  if (!restoreSplitPreference()) applySplitterDefaults()
}

// ---------------- 上传(仅保存) ----------------

const MAX_SIZE = 20 * 1024 * 1024

/** 上传前校验: 扩展名 + 大小(与后端保持一致, 尽早拦截) */
function beforeUpload(file) {
  const name = file.name || ''
  const lower = name.toLowerCase()
  const supported = /\.(txt|md|markdown|pdf|docx|xlsx|xls|pptx)$/.test(lower)
  if (!supported) {
    ElMessage.error('仅支持 .txt / .md / .markdown / .pdf / .docx / .xlsx / .xls / .pptx 格式的知识文档')
    return false
  }
  if (file.size > MAX_SIZE) {
    ElMessage.error('文件大小不能超过 20MB')
    return false
  }
  return true
}

/** 待聚合的上传队列 + 防抖定时器: el-upload 对多选的每个文件都会触发一次 http-request, 聚合成一次批量请求 */
let pendingUploads = []
let uploadTimer = null

/** 自定义上传钩子: 文件先入队, 200ms 防抖后一次批量提交(仅保存, 不解析) */
function handleUpload({ file, onSuccess, onError }) {
  pendingUploads.push({ file, onSuccess, onError })
  uploading.value = true
  clearTimeout(uploadTimer)
  uploadTimer = setTimeout(flushUploads, 200)
}

/** 批量提交: 单文件失败在后端结果里以明细返回, 不影响其余文件 */
async function flushUploads() {
  const batch = pendingUploads.splice(0)
  pendingUploads = []
  if (!batch.length) {
    uploading.value = false
    return
  }
  try {
    const res = await uploadRagFiles(batch.map((b) => b.file))
    batch.forEach((b) => b.onSuccess(res))
    await loadDocuments()
    const overwrites = (res.items || []).filter((i) => i.overwritten)
    let msg = `已上传 ${res.success} 个文档`
    if (overwrites.length) {
      msg += `, 其中 ${overwrites.length} 个覆盖更新(旧版本已归档)`
    }
    if (res.fail > 0) {
      const detail = (res.failures || [])
        .map((f) => `「${f.fileName}」${f.message}`)
        .join('；')
      ElMessage({ type: 'warning', duration: 8000,
        message: `${msg}; ${res.fail} 个失败: ${detail}` })
    } else {
      ElMessage.success(msg)
    }
  } catch (e) {
    batch.forEach((b) => b.onError(e))
    ElMessage.error('批量上传失败: ' + (e.message || '未知错误'))
  } finally {
    uploading.value = false
  }
}

// ---------------- 解析(异步触发 + 轮询进度) ----------------

/** 解析任务提交中(弹窗按钮 loading) */
const triggering = ref(false)

/** 解析弹窗: targets = 待解析文档列表 */
const parseDialog = ref({ visible: false, targets: [] })

const reParseCountInDialog = computed(
  () => parseDialog.value.targets.filter((f) => f.status === 1).length
)

/** 打开解析弹窗(单条或批量入口统一走这里); 解析中的文档不可重复触发 */
function openParseDialog(targets) {
  const usable = targets.filter((f) => f.status !== 2)
  if (!usable.length) {
    ElMessage.warning('所选文档都在解析中, 请等待完成')
    return
  }
  parseDialog.value = { visible: true, targets: usable }
}

/** 弹窗确认: 逐个提交解析任务(触发即返回), 提交后启动轮询看进度 */
async function confirmParse() {
  const targets = parseDialog.value.targets
  parseDialog.value.visible = false
  saveSplitPreference()
  triggering.value = true
  let ok = 0
  let fail = 0
  try {
    for (const f of targets) {
      try {
        await parseRagDocument(f.id, splitOptions())
        ok++
      } catch (e) {
        fail++
        ElMessage.error(`「${f.fileName}」解析触发失败: ${e.message || '未知错误'}`)
      }
    }
  } finally {
    triggering.value = false
  }
  if (ok > 0) {
    ElMessage.success(`已提交 ${ok} 个解析任务, 进度将自动刷新`)
    await loadDocuments(true)
    startParsePolling()
  }
  if (fail > 0 && ok === 0) {
    ElMessage.warning('解析任务未能启动, 请稍后重试')
  }
}

// ---------------- 解析进度轮询 ----------------

/** 轮询定时器(存在"解析中"文档时每 1.5s 刷列表) */
let pollTimer = null

/** 刷新前的状态快照(用于"解析完成/失败"一次性提示) */
let statusSnapshot = {}

function startParsePolling() {
  if (pollTimer) return
  pollTimer = setInterval(async () => {
    if (!files.value.some((f) => f.status === 2)) {
      stopParsePolling()
      return
    }
    // 记录刷新前状态 → 静默刷新 → 对状态发生迁移的文档给一次性提示
    statusSnapshot = Object.fromEntries(files.value.map((f) => [f.id, f.status]))
    await loadDocuments(true)
    for (const f of files.value) {
      const prev = statusSnapshot[f.id]
      if (prev === 2 && f.status === 1) {
        ElMessage.success(`「${f.fileName}」解析完成, 入库 ${f.segmentCount} 个片段`)
      } else if (prev === 2 && f.status === 3) {
        ElMessage.error(`「${f.fileName}」解析失败: ${f.errorMsg || '未知错误'}`)
      }
    }
  }, 1500)
}

function stopParsePolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
  statusSnapshot = {}
}

// ---------------- 删除 ----------------

/** 删除文档(含其向量), 带确认弹窗 */
async function handleDelete(f) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${f.fileName}」吗? 该文件的 ${f.segmentCount || 0} 个片段将从知识库一并移除。`,
      '删除文档',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch (e) {
    return // 用户取消
  }
  try {
    await deleteRagDocument(f.id)
    ElMessage.success(`「${f.fileName}」已删除`)
    await refreshAfterChange()
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  }
}

/** 批量删除勾选文档(含其向量): 一次请求, 后端逐个清理并返回部分失败明细 */
async function handleBatchDelete() {
  const targets = [...selectionDocs.value]
  if (!targets.length) return
  try {
    await ElMessageBox.confirm(
      `确定删除所选 ${targets.length} 个文档吗? 共 ${targets.reduce((s, f) => s + (f.segmentCount || 0), 0)} 个片段将从知识库一并移除。`,
      '批量删除',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch (e) {
    return // 用户取消
  }
  loadingDocs.value = true
  try {
    const res = await batchDeleteRagDocuments(targets.map((f) => f.id))
    if (res.fail > 0) {
      const detail = (res.failures || [])
        .map((f) => `「${f.fileName}」${f.message}`)
        .join('；')
      ElMessage({ type: 'warning', duration: 8000,
        message: `已删除 ${res.success} 个, ${res.fail} 个失败: ${detail}` })
    } else {
      ElMessage.success(`已删除 ${res.success} 个文档`)
    }
  } catch (e) {
    ElMessage.error('批量删除失败: ' + (e.message || '未知错误'))
  } finally {
    loadingDocs.value = false
    await refreshAfterChange()
  }
}

/** 下载文档原文: blob → 临时 URL 触发浏览器保存(文件名用原始文件名) */
async function handleDownload(row) {
  try {
    const res = await downloadRagDocument(row.id)
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    a.href = url
    a.download = row.fileName
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error('下载失败: ' + (e.message || '未知错误'))
  }
}

// ---------------- 文档预览 ----------------

/** 预览弹窗状态: mode 由后端按格式决定(native=PDF/PPTX/Excel 原文 / markdown / text) */
const previewDlg = ref({
  visible: false,
  doc: null,
  loading: false,
  fileType: '',
  mode: '',
  html: '',
  text: '',
  pdfUrl: null,
  docxReady: false,
  pptxReady: false,
  sheets: [],
  activeSheet: '',
  imageCount: 0,
  truncated: false
})

/** 原文渲染容器(docx-preview / pptx-preview 需要 DOM ref) */
const previewDocxRef = ref(null)
const previewPptxRef = ref(null)

/**
 * 打开预览: 先取后端预览内容, 再按 mode 渲染。
 * PDF 用下载接口的 blob 交给浏览器原生查看器; PPTX 用 pptx-preview 前端库渲染原文
 * (浏览器没有 pptx 引擎, 该库把 .pptx 解析成幻灯片样式 HTML);
 * markdown 用 marked + DOMPurify(防文档内容里的 XSS); txt 用 pre 原样展示。
 */
async function openPreview(row) {
  cleanupPreview()
  previewDlg.value = {
    visible: true,
    doc: row,
    loading: true,
    fileType: row.fileType || '',
    mode: '',
    html: '',
    text: '',
    pdfUrl: null,
    docxReady: false,
    pptxReady: false,
    sheets: [],
    activeSheet: '',
    imageCount: 0,
    truncated: false
  }
  try {
    const data = await getRagPreview(row.id)
    const s = previewDlg.value
    s.fileType = data.fileType || s.fileType
    s.mode = data.mode || 'text'
    s.imageCount = data.imageCount || 0
    s.truncated = !!data.truncated
    if (s.mode === 'native') {
      const res = await downloadRagDocument(row.id)
      const t = (s.fileType || '').toLowerCase()
      if (t === 'docx') {
        await renderDocxPreviewAsync(res.data)
      } else if (t === 'pptx') {
        await renderPptxPreview(res.data)
      } else if (t === 'xls' || t === 'xlsx') {
        renderXlsxPreview(res.data)
      } else {
        s.pdfUrl = URL.createObjectURL(new Blob([res.data], { type: 'application/pdf' }))
      }
    } else if (s.mode === 'markdown') {
      s.html = DOMPurify.sanitize(
        marked.parse(String(data.content || ''), { breaks: true, gfm: true })
      )
    } else {
      s.text = String(data.content || '')
    }
  } catch (e) {
    ElMessage.error('预览失败: ' + (e.message || '未知错误'))
  } finally {
    previewDlg.value.loading = false
  }
}

/**
 * DOCX 原文渲染: blob → ArrayBuffer → docx-preview 渲染出接近 Word 的版式(页面/表格/图片/页眉页脚)。
 * 库会自行注入样式到容器; 渲染失败给出明确提示可下载查看。
 */
async function renderDocxPreviewAsync(blob) {
  const buffer = await blob.arrayBuffer()
  previewDlg.value.docxReady = true
  await nextTick()
  const el = previewDocxRef.value
  if (!el) return
  try {
    await renderDocxPreview(buffer, el, el, {
      className: 'docx',
      inWrapper: true,
      ignoreWidth: false,
      ignoreHeight: false,
      renderHeaders: true,
      renderFooters: true
    })
  } catch (e) {
    previewDlg.value.docxReady = false
    ElMessage.warning('Word 原文渲染失败(可能含不支持的元素), 请下载原文查看')
  }
}

/**
 * PPTX 原文渲染: blob → ArrayBuffer → pptx-preview 逐页渲染。
 * 复杂动画/切换效果不还原(预览以看内容为主); 渲染失败给出明确提示可下载查看。
 */
async function renderPptxPreview(blob) {
  const buffer = await blob.arrayBuffer()
  previewDlg.value.pptxReady = true
  await nextTick() // 等 v-else-if 容器挂载, 才能拿 ref
  const el = previewPptxRef.value
  if (!el) return
  el.innerHTML = ''
  try {
    const previewer = initPptxPreview(el, { width: el.clientWidth })
    await previewer.preview(buffer)
  } catch (e) {
    previewDlg.value.pptxReady = false
    ElMessage.warning('PPT 原文渲染失败(可能含不支持的元素), 请下载原文查看')
  }
}

/**
 * Excel 原文渲染: SheetJS 解析 workbook → 每个 Sheet 转 HTML 表格(合并单元格保留),
 * 标签页切换。单 Sheet 超 2000 行截断渲染(超大表全量渲染 DOM 会卡死弹窗)。
 */
function renderXlsxPreview(blob) {
  const MAX_ROWS = 2000
  blob.arrayBuffer().then((buffer) => {
    try {
      const wb = XLSX.read(buffer, { type: 'array' })
      const sheets = wb.SheetNames.map((name) => {
        let ws = wb.Sheets[name]
        let truncated = false
        const ref = ws['!ref']
        if (ref) {
          const range = XLSX.utils.decode_range(ref)
          if (range.e.r - range.s.r + 1 > MAX_ROWS) {
            range.e.r = range.s.r + MAX_ROWS - 1
            ws = Object.assign({}, ws, { '!ref': XLSX.utils.encode_range(range) })
            truncated = true
          }
        }
        return {
          name,
          truncated,
          html: XLSX.utils.sheet_to_html(ws, { header: '', footer: '' })
        }
      })
      previewDlg.value.sheets = sheets
      previewDlg.value.activeSheet = sheets.length ? sheets[0].name : ''
    } catch (e) {
      ElMessage.warning('Excel 原文渲染失败(可能含不支持的元素), 请下载原文查看')
    }
  })
}

/** 关闭弹窗时释放 PDF blob URL, 避免内存泄漏 */
function cleanupPreview() {
  if (previewDlg.value.pdfUrl) {
    URL.revokeObjectURL(previewDlg.value.pdfUrl)
    previewDlg.value.pdfUrl = null
  }
  previewDlg.value.docxReady = false
  previewDlg.value.pptxReady = false
  previewDlg.value.sheets = []
  previewDlg.value.activeSheet = ''
}

// ---------------- 版本历史 ----------------

/** 版本历史抽屉状态: 列表由 GET /documents/{id}/versions 拉取(归档的旧版本) */
const versionDrawer = ref({ visible: false, doc: null, loading: false, list: [] })

async function openVersions(row) {
  versionDrawer.value = { visible: true, doc: row, loading: true, list: [] }
  try {
    versionDrawer.value.list = await getRagVersions(row.id)
  } catch (e) {
    ElMessage.error('版本历史加载失败: ' + (e.message || '未知错误'))
  } finally {
    versionDrawer.value.loading = false
  }
}

/** 下载归档版本原文(blob → 浏览器保存, 文件名带版本号前缀) */
async function downloadVersion(v) {
  const doc = versionDrawer.value.doc
  if (!doc) return
  try {
    const res = await downloadRagVersion(doc.id, v.id)
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    a.href = url
    a.download = `v${v.versionNo}_${v.fileName}`
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error('版本下载失败: ' + (e.message || '未知错误'))
  }
}

// ---------------- 表格勾选 ----------------

/** 当前勾选行(el-table selection 事件) */
const selection = ref([])
const selectionDocs = computed(() => selection.value)

function onSelectionChange(rows) {
  selection.value = rows
}

// ---------------- 展示辅助 ----------------

/** 切分方式编码 → 短名(优先用后端下发的短名, 接口不可用退回编码) */
function splitterShort(code) {
  return splitters.value.find((s) => s.code === code)?.shortLabel || code || '默认'
}

/**
 * 文档 → "递归 300/50": 仅已解析(status=1)才展示。
 * 待解析时 DB 列默认值(recursive/300/50)会带出来, 但那是解析时才会真正指定的参数, 显示了会误导。
 */
function splitterLabel(item) {
  if (!item || item.status !== 1 || !item.splitterType) return ''
  return `${splitterShort(item.splitterType)} ${item.segmentSize}/${item.overlapSize}`
}

/** 字节 → 可读大小(B/KB/MB) */
function formatSize(bytes) {
  if (bytes == null) return '-'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / (1024 * 1024)).toFixed(2) + ' MB'
}

/** ISO 时间 → yyyy-MM-dd HH:mm */
function formatTimeText(t) {
  if (!t) return ''
  const d = new Date(t)
  if (Number.isNaN(d.getTime())) return String(t).replace('T', ' ').slice(0, 16)
  const pad = (n) => String(n).padStart(2, '0')
  return (
    `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}` +
    ` ${pad(d.getHours())}:${pad(d.getMinutes())}`
  )
}

/** 毫秒 → 人类可读耗时 */
function formatDuration(ms) {
  if (ms == null || ms < 0) return '-'
  if (ms < 1000) return `${ms}ms`
  if (ms < 60000) return `${(ms / 1000).toFixed(1)}s`
  const m = Math.floor(ms / 60000)
  const s = Math.round((ms % 60000) / 1000)
  return s ? `${m}m${s}s` : `${m}m`
}

/** el-select clearable 清空后值可能为 undefined/''/null, 统一成"不传" */
function norm(v) {
  return v === null || v === undefined || v === '' ? undefined : v
}

/** 拉取文档列表(服务端分页+筛选)并补充展示字段; silent=true 用于轮询(不闪 loading) */
async function loadDocuments(silent = false) {
  if (!silent) loadingDocs.value = true
  try {
    const data = await getRagDocuments({
      page: page.value,
      size: size.value,
      keyword: norm(keyword.value.trim()) || undefined,
      status: norm(filters.value.status),
      fileType: norm(filters.value.fileType),
      startDate: norm(filters.value.dateRange?.[0]),
      endDate: norm(filters.value.dateRange?.[1])
    })
    files.value = (data.records || []).map((d) => ({
      ...d,
      sizeText: formatSize(d.fileSize),
      timeText: formatTimeText(d.createTime),
      parseTimeText: formatTimeText(d.parseTime),
      updateTimeText: formatTimeText(d.updateTime),
      durationText: formatDuration(d.parseDurationMs),
      hashShort: d.fileHash ? `${d.fileHash.slice(0, 12)}…` : '-',
      splitterText: splitterLabel(d),
      splitterTitle: `切分方式: ${splitterLabel(d)}${d.splitterPattern ? ` · 正则 ${d.splitterPattern}` : ''}`
    }))
    total.value = data.total || 0
    segments.value = data.segmentTotal || 0
    // 页面加载/刷新时若已有解析中的任务(如后台刚重启), 自动接续轮询
    if (files.value.some((d) => d.status === 2)) startParsePolling()
  } catch (e) {
    // 拉取失败不阻断页面
  } finally {
    if (!silent) loadingDocs.value = false
  }
}

onUnmounted(() => {
  stopParsePolling()
  cleanupPreview()
})

onMounted(async () => {
  await loadSplitters()
  await loadDocuments()
})
</script>

<style scoped>
.rag-manage-page {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.page-card {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 10px;
  box-shadow: 0 1px 6px rgba(0, 0, 0, 0.05);
  padding: 16px 20px;
}

/* ---------- 工具条 ---------- */
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-shrink: 0;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.search-input {
  width: 220px;
}
.filter-select { width: 110px; }
.filter-date { width: 240px; }
.table-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.cell-sub {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.4;
}
.doc-detail {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px 24px;
  padding: 10px 24px 12px 92px;
  font-size: 12px;
  color: #303133;
  background: #fafcff;
}
.doc-detail > div {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.doc-detail span {
  display: inline-block;
  width: 96px;
  color: #909399;
}
.doc-detail code { font-family: Consolas, Monaco, monospace; }
.version-current {
  margin-bottom: 14px;
  padding: 10px 14px;
  border-radius: 6px;
  background: #f4f8ff;
  border: 1px solid #d9e8ff;
  font-size: 12px;
  line-height: 1.7;
  color: #606266;
}
.version-current b { color: #409eff; }

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.stat-chip {
  font-size: 13px;
  color: #606266;
  background: #f4f7fd;
  border: 1px solid #e3ecfb;
  border-radius: 14px;
  padding: 4px 12px;
}

/* ---------- 文档预览弹窗 ---------- */
.preview-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 12px;
  color: #909399;
}
.preview-img-hint { color: #b8860b; }
.preview-truncated { color: #e6a23c; }
.preview-body {
  height: 70vh;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  overflow: auto;
  background: #fff;
}
.preview-pdf {
  display: block;
  width: 100%;
  height: 100%;
  border: 0;
}
.preview-pptx {
  height: 100%;
  overflow: auto;
  padding: 16px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.preview-xlsx {
  height: 100%;
  display: flex;
  flex-direction: column;
}
.preview-xlsx .xlsx-tabs {
  height: 100%;
  display: flex;
  flex-direction: column;
}
.preview-xlsx .xlsx-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: auto;
}
.preview-xlsx .xlsx-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 16px;
  background: #f5f7fa;
}
.xlsx-truncated {
  margin-left: 4px;
  font-size: 10px;
  color: #e6a23c;
}
.xlsx-sheet { padding: 16px; }
/* v-html 动态插入的 DOM 不带 scoped 属性, 内部元素一律用 :deep() 才能命中(否则表格线不显示) */
.xlsx-sheet :deep(table) {
  border-collapse: collapse;
  font-size: 13px;
}
.xlsx-sheet :deep(td) {
  border: 1px solid #dcdfe6;
  padding: 4px 10px;
  min-width: 60px;
  max-width: 420px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #303133;
}
.preview-text {
  margin: 0;
  padding: 20px 28px;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.75;
  color: #303133;
}
.preview-md {
  padding: 20px 28px;
  font-size: 14px;
  line-height: 1.75;
  color: #303133;
}
.preview-docx {
  height: 100%;
  overflow: auto;
  background: #f5f7fa;
}
/*
 * docx-preview 可读性兜底: POI/简易工具生成的 docx 常缺 sectPr.pgSz 与段落间距,
 * 库默认样式会把页面压成内容高度、p 的 margin 为 0, 文字挤成一小块。
 * 这里的 width/min-height/padding 是"默认值": 文档自带页面尺寸/页边距时以内联样式优先。
 */
.preview-docx :deep(.docx-wrapper) { padding: 24px; background: #e8eaed; }
.preview-docx :deep(section.docx) {
  width: 794px;           /* A4 @96dpi */
  min-height: 1123px;
  padding: 72px 90px;     /* 约 2.5cm 页边距 */
  margin: 0 auto 24px;
}
.preview-docx :deep(section.docx p) {
  margin: 0 0 6px;
  min-height: 0;
  line-height: 1.65;
}
.preview-docx :deep(section.docx table) { margin: 8px 0; }
.preview-docx :deep(section.docx td),
.preview-docx :deep(section.docx th) {
  border: 1px solid #d9d9d9;
  padding: 4px 8px;
}
.preview-md :deep(h1) { font-size: 24px; border-bottom: 1px solid #ebeef5; padding-bottom: 8px; }
.preview-md :deep(h2) { font-size: 20px; }
.preview-md :deep(h3) { font-size: 17px; }
.preview-md :deep(p) { margin: 8px 0; }
.preview-md :deep(table) { border-collapse: collapse; width: 100%; margin: 12px 0; font-size: 13px; }
.preview-md :deep(th),
.preview-md :deep(td) { border: 1px solid #dcdfe6; padding: 6px 10px; text-align: left; }
.preview-md :deep(th) { background: #f5f7fa; }
.preview-md :deep(blockquote) {
  margin: 10px 0;
  padding: 8px 12px;
  border-left: 3px solid #409eff;
  background: #f4f8ff;
  color: #606266;
}
.preview-md :deep(code) { background: #f5f7fa; padding: 1px 4px; border-radius: 3px; }
.preview-md :deep(pre) { background: #f5f7fa; padding: 12px; border-radius: 4px; overflow: auto; }
.preview-md :deep(img) { max-width: 100%; }

/* ---------- 上传能力提示条 ---------- */
.upload-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  flex-shrink: 0;
  margin: 10px 0 12px;
  padding: 7px 12px;
  font-size: 12px;
  color: #606266;
  background: #f7f9fc;
  border-left: 3px solid #2d6cdf;
  border-radius: 4px;
}
.hint-label {
  font-weight: 600;
  color: #303133;
}
.fmt-chip {
  font-size: 11px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 3px;
}
.fmt-pdf  { color: #f56c6c; background: #fef0f0; }
.fmt-docx { color: #185abd; background: #ecf2fe; }
.fmt-xlsx { color: #1d8a4e; background: #eaf7ef; }
.fmt-pptx { color: #e97132; background: #fdf1e7; }
.fmt-md   { color: #2d6cdf; background: #ecf2fe; }
.fmt-txt  { color: #67c23a; background: #f0f9eb; }
.hint-divider { color: #c0c4cc; }
.hint-note { color: #909399; }

/* ---------- 批量操作栏 ---------- */
.batch-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  margin-top: 12px;
  border-radius: 8px;
  background: #eef4ff;
  border: 1px solid #d3e3fd;
}

.batch-count {
  font-size: 13px;
  color: #2d6cdf;
  font-weight: 600;
}

.batch-ops {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ---------- 表格 ---------- */
.doc-table {
  margin-top: 14px;
  flex: 1;
}

.doc-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.doc-icon {
  font-size: 18px;
  flex-shrink: 0;
}

/* 编号列: 纯数字 + 等宽字体, 弱化颜色不与文件名抢视觉 */
.doc-id {
  font-size: 13px;
  color: #909399;
  font-family: monospace;
  white-space: nowrap;
}

/* 片段数链接(已解析文档可点击打开片段抽屉) */
.seg-link {
  color: #2d6cdf;
  cursor: pointer;
  text-decoration: underline dotted;
  text-underline-offset: 3px;
}
.seg-link:hover {
  color: #1d4fb8;
}

.doc-text {
  min-width: 0;
}

.doc-name {
  font-size: 13px;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.doc-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}

.split-text {
  color: #2d6cdf;
}

/* 文件类型图标配色: pdf 红 / txt 绿 / md 蓝 / docx 蓝 / xlsx 绿 / pptx 橙 */
.doc-icon.type-pdf {
  color: #f56c6c;
}
.doc-icon.type-txt {
  color: #67c23a;
}
.doc-icon.type-md {
  color: #2d6cdf;
}
.doc-icon.type-docx {
  color: #185abd;
}
.doc-icon.type-xlsx {
  color: #1d8a4e;
}
.doc-icon.type-pptx {
  color: #e97132;
}

/* ---------- 解析弹窗 ---------- */
.parse-targets {
  font-size: 14px;
  color: #303133;
  line-height: 1.8;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.split-box {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: 8px;
  background: #f8f9fb;
  border: 1px solid #e8eaee;
}

.split-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.split-row-adv {
  margin-top: 10px;
}

.split-label {
  flex-shrink: 0;
  font-size: 13px;
  color: #606266;
}

.split-select {
  flex: 1;
  min-width: 0;
}

.split-desc {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}

.split-adv-label {
  font-size: 13px;
  color: #606266;
}

.split-adv-tip {
  margin-left: auto;
  font-size: 12px;
  color: #c0c4cc;
}

.split-num {
  width: 100px;
}

.split-pattern {
  margin-top: 8px;
}
</style>
