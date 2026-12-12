<template>
  <div class="ff-page">
    <!-- ==================== 顶部 ==================== -->
    <section class="ff-head">
      <div class="head-main">
        <h2 class="head-title">
          <el-icon><EditPen /></el-icon>
          智能填表 · 任意表单，一句话或一张图填好
        </h2>
        <p class="head-sub">
          选择表单模板，投喂文本或截图，AI 抽取字段并标注置信度与原文依据；找不到依据的字段会被直接丢弃，确认后写入结果。
        </p>
        <div class="flow-steps">
          <span class="flow-step" :class="stepClass(1)"><i>1</i>选择模板</span>
          <span class="flow-arrow">→</span>
          <span class="flow-step" :class="stepClass(2)"><i>2</i>提供素材</span>
          <span class="flow-arrow">→</span>
          <span class="flow-step" :class="stepClass(3)"><i>3</i>确认结果</span>
        </div>
        <router-link to="/form-fill-data" class="data-entry">
          <el-icon><Files /></el-icon>
          <span>已确认数据</span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </router-link>
      </div>
      <div class="head-stats">
        <div class="stat">
          <span class="stat-num">{{ templates.length }}</span>
          <span class="stat-label">可用模板</span>
        </div>
        <div class="stat">
          <span class="stat-num">{{ result ? result.costMs + 'ms' : '—' }}</span>
          <span class="stat-label">本次耗时</span>
        </div>
        <div class="stat">
          <span class="stat-num">{{ hitText }}</span>
          <span class="stat-label">字段命中</span>
        </div>
        <div class="stat" :class="{ warn: needConfirmCount > 0 }">
          <span class="stat-num">{{ needConfirmCount }}</span>
          <span class="stat-label">待确认</span>
        </div>
      </div>
    </section>

    <div class="ff-grid">
      <!-- ==================== 左: 模板 ==================== -->
      <aside class="panel tpl-panel">
        <div class="panel-head">
          <span class="panel-title">
            <i class="step-badge" :class="stepClass(1)">1</i>选择模板
          </span>
          <div class="panel-actions">
            <button class="link-btn" @click="openHistory">历史</button>
            <button class="link-btn" @click="goTemplateManage">
              管理模板<el-icon><ArrowRight /></el-icon>
            </button>
          </div>
        </div>

        <el-select
          :model-value="activeTemplate?.code"
          placeholder="搜索模板名称 / 编码"
          class="tpl-select"
          clearable
          filterable
          :filter-method="onTplFilter"
          @change="onTemplateSelect"
          @clear="tplKeyword = ''"
        >
          <el-option
            v-for="t in tplOptions"
            :key="t.id"
            :label="t.name"
            :value="t.code"
          >
            <div class="tpl-opt">
              <span class="to-name">{{ t.name }}</span>
              <span class="to-code">{{ t.code }}</span>
            </div>
          </el-option>
          <template #empty>
            <div class="tpl-opt-empty">无匹配模板，可到「管理模板」新建</div>
          </template>
        </el-select>

        <!-- 当前模板概要: 列表收起后仍能看到要填哪些字段 -->
        <div v-if="activeTemplate" class="tpl-current">
          <div class="tc-head">
            <span class="tpi-badge" :class="'cat-' + catIndex(activeTemplate.category)">
              {{ activeTemplate.name.charAt(0) }}
            </span>
            <div class="tc-title">
              <div class="tc-name">{{ activeTemplate.name }}</div>
              <div class="tc-code">{{ activeTemplate.code }}</div>
            </div>
          </div>
          <p class="tc-desc">{{ activeTemplate.description || '自定义表单' }}</p>
          <div class="tc-fields-label">待填字段 · {{ activeTemplate.fieldCount || 0 }}</div>
          <div class="tc-fields">
            <span v-for="f in activeTemplate.fields || []" :key="f.key" class="tc-chip">
              {{ f.label }}<i v-if="f.required">*</i>
            </span>
          </div>
        </div>

        <div v-else class="tpl-idle">
          <el-icon><InfoFilled /></el-icon>
          <p>选择模板后，这里会列出需要提供的字段</p>
        </div>
      </aside>

      <!-- ==================== 中: 素材 ==================== -->
      <section class="panel src-panel">
        <div class="panel-head">
          <span class="panel-title">
            <i class="step-badge" :class="stepClass(2)">2</i>提供素材
          </span>
          <div class="panel-actions">
            <el-radio-group v-model="mode" size="small" :disabled="!activeTemplate" @change="onModeChange">
              <el-radio-button value="text">文本</el-radio-button>
              <el-radio-button value="image">截图</el-radio-button>
            </el-radio-group>
          </div>
        </div>

        <!-- 未选模板: 锁定后续步骤 -->
        <div v-if="!activeTemplate" class="step-hint">
          <el-icon><Lock /></el-icon>
          <span>请先完成第 1 步，在左侧选择表单模板</span>
        </div>

        <!-- 文本 -->
        <div v-show="mode === 'text'" class="src-body">
          <el-input
            v-model="content"
            type="textarea"
            :rows="9"
            resize="none"
            :disabled="!activeTemplate"
            :placeholder="activeTemplate ? '粘贴客户消息、邮件正文、聊天记录或任何含目标信息的文字…' : '请先选择表单模板'"
            @keydown.ctrl.enter.prevent="doExtract"
          />
          <div class="src-foot">
            <span class="char-count" :class="{ over: content.length > 8000 }">
              {{ content.length }} / 8000
            </span>
            <div class="src-ops">
              <button class="link-btn" :disabled="!activeTemplate" @click="fillExample">填入示例</button>
              <button class="link-btn" :disabled="!activeTemplate" @click="content = ''">清空</button>
            </div>
          </div>
        </div>

        <!-- 图片 -->
        <div v-show="mode === 'image'" class="src-body">
          <div
            class="uploader"
            :class="{ dragging, filled: !!image.base64, locked: !activeTemplate }"
            @click="activeTemplate && pickFile()"
            @dragover.prevent="activeTemplate && (dragging = true)"
            @dragleave.prevent="dragging = false"
            @drop.prevent="activeTemplate && onDrop($event)"
          >
            <template v-if="!image.preview">
              <el-icon class="up-icon"><UploadFilled /></el-icon>
              <div class="up-title">点击或拖拽图片到此处</div>
              <div class="up-tip">支持 png / jpg / webp，单张不超过 8MB，上传后自动压缩</div>
            </template>
            <template v-else>
              <img :src="image.preview" class="up-preview" alt="素材预览" />
              <div class="up-mask">点击更换图片</div>
            </template>
          </div>
          <div v-if="image.size" class="src-foot">
            <span class="char-count">已压缩至 {{ formatSize(image.size) }}</span>
            <button class="link-btn" @click="clearImage">移除</button>
          </div>
          <input ref="fileInput" type="file" accept="image/*" hidden @change="onFileChange" />
        </div>

        <button class="extract-btn" :disabled="!canExtract || extracting" @click="doExtract">
          <el-icon v-if="!extracting"><MagicStick /></el-icon>
          <el-icon v-else class="rotating"><Loading /></el-icon>
          {{ extracting ? '正在抽取…' : '开始智能填表' }}
          <span v-if="!extracting" class="kbd">Ctrl + Enter</span>
        </button>

        <div class="tip-card">
          <el-icon><InfoFilled /></el-icon>
          <div>
            <b>抽取规则</b>
            <p>只填充素材中明确出现的信息；每个字段都要能在原文里找到依据，找不到就留空，绝不编造。</p>
          </div>
        </div>
      </section>

      <!-- ==================== 右: 结果 ==================== -->
      <section class="panel res-panel">
        <div class="panel-head">
          <span class="panel-title">
            <i class="step-badge" :class="stepClass(3)">3</i>确认结果
          </span>
          <span v-if="result" class="task-id">#{{ result.taskId }}</span>
        </div>

        <!-- 空态: 未选模板与未抽取给出不同引导 -->
        <div v-if="!result && !extracting" class="res-empty" :class="{ locked: !activeTemplate }">
          <el-icon v-if="!activeTemplate"><Lock /></el-icon>
          <el-icon v-else><DocumentAdd /></el-icon>
          <p v-if="!activeTemplate">请先完成第 1 步：在左侧选择表单模板</p>
          <p v-else>中间投喂素材并开始智能填表，这里会出现逐字段的抽取结果</p>
          <ul v-if="activeTemplate">
            <li><i class="dot ok"></i>绿色：有原文依据，可直接采信</li>
            <li><i class="dot warn"></i>黄色：抽到了但格式或枚举不确定，请核对</li>
            <li><i class="dot bad"></i>红色：未识别，必填项需手工补</li>
          </ul>
        </div>

        <!-- 骨架 -->
        <div v-else-if="extracting" class="res-skeleton">
          <div v-for="i in 4" :key="i" class="sk-row">
            <div class="sk-line w40"></div>
            <div class="sk-line w90"></div>
          </div>
        </div>

        <!-- 结果 -->
        <div v-else class="res-body">
          <div class="res-meta">
            <span class="meta-chip">{{ result.templateName }}</span>
            <span class="meta-chip soft">策略 {{ result.strategy || '—' }}</span>
            <span class="meta-chip soft">{{ result.costMs }}ms</span>
            <span class="meta-chip" :class="result.status === 'CONFIRMED' ? 'success' : 'soft'">
              {{ statusTextOf(result.status) }}
            </span>
            <span v-if="result.missing?.length" class="meta-chip danger">
              缺 {{ result.missing.length }} 个必填
            </span>
          </div>

          <div class="field-list" :class="{ readonly: result.status === 'CONFIRMED' }">
            <div
              v-for="f in result.results"
              :key="f.key"
              class="field-card"
              :class="['st-' + toneOf(f.status), { focused: focusKey === f.key }]"
              @click="focusKey = f.key"
            >
              <div class="fc-head">
                <span class="fc-label">
                  {{ f.label }}<b v-if="f.required" class="req">*</b>
                </span>
                <span class="fc-type">{{ typeText(f) }}</span>
                <span class="fc-pill">{{ statusTextOf(f.status) }}</span>
                <span class="fc-conf" :title="'置信度 ' + pct(f.confidence)">
                  <i class="conf-bar"><i :style="{ width: pct(f.confidence) }"></i></i>
                  {{ pct(f.confidence) }}
                </span>
              </div>

              <div class="fc-input">
                <el-select
                  v-if="f.type === 'enum'"
                  v-model="values[f.key]"
                  size="small"
                  placeholder="请选择"
                  :disabled="readonlyResult"
                  clearable
                >
                  <el-option v-for="o in f.options || []" :key="o" :label="o" :value="o" />
                </el-select>
                <el-date-picker
                  v-else-if="f.type === 'date'"
                  v-model="values[f.key]"
                  size="small"
                  type="date"
                  value-format="YYYY-MM-DD"
                  placeholder="选择日期"
                  :disabled="readonlyResult"
                  style="width: 100%"
                />
                <el-select
                  v-else-if="f.type === 'boolean'"
                  v-model="values[f.key]"
                  size="small"
                  placeholder="请选择"
                  :disabled="readonlyResult"
                  clearable
                >
                  <el-option label="是" value="true" />
                  <el-option label="否" value="false" />
                </el-select>
                <el-input
                  v-else
                  v-model="values[f.key]"
                  size="small"
                  :type="f.type === 'text' ? 'textarea' : 'text'"
                  :rows="2"
                  :disabled="readonlyResult"
                  :placeholder="f.required ? '必填' : '选填'"
                />
              </div>

              <div v-if="f.source || f.message" class="fc-foot">
                <span v-if="f.source" class="fc-source">
                  依据 <mark>{{ f.source }}</mark>
                </span>
                <span v-if="f.message" class="fc-msg">{{ f.message }}</span>
              </div>
            </div>
          </div>

          <div class="res-actions">
            <button class="ghost-btn" :disabled="extracting" @click="doExtract">
              <el-icon><Refresh /></el-icon>重新抽取
            </button>
            <button class="ghost-btn" @click="copyJson">
              <el-icon><DocumentCopy /></el-icon>复制 JSON
            </button>
            <button
              class="primary-btn"
              :disabled="readonlyResult || confirming"
              @click="doConfirm"
            >
              <el-icon v-if="!confirming"><Select /></el-icon>
              <el-icon v-else class="rotating"><Loading /></el-icon>
              {{ readonlyResult ? '已确认' : '确认保存' }}
            </button>
          </div>
        </div>
      </section>
    </div>

    <!-- ==================== 抽屉: 历史 ==================== -->
    <el-drawer v-model="historyOpen" title="抽取历史" size="560px" destroy-on-close>
      <div class="history-body">
        <el-input v-model="historyKeyword" size="small" placeholder="按模板名搜索" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>

        <div v-loading="historyLoading" class="history-list">
          <div
            v-for="t in historyList"
            :key="t.id"
            class="history-item"
            @click="loadHistory(t.id)"
          >
            <div class="hi-top">
              <span class="hi-name">{{ t.templateName }}</span>
              <span class="hi-pill" :class="'hs-' + t.status?.toLowerCase()">{{ statusTextOf(t.status) }}</span>
            </div>
            <div class="hi-preview">{{ t.inputPreview || '（图片素材）' }}</div>
            <div class="hi-meta">
              <span>#{{ t.id }}</span>
              <span>{{ t.filled }}/{{ t.total }} 字段</span>
              <span>{{ t.costMs }}ms</span>
              <span>{{ formatTime(t.createTime) }}</span>
            </div>
          </div>
          <div v-if="!historyLoading && !historyList.length" class="tpl-empty">暂无历史任务</div>
        </div>

        <el-pagination
          v-if="historyTotal > historySize"
          v-model:current-page="historyPage"
          :page-size="historySize"
          :total="historyTotal"
          layout="prev, pager, next"
          small
          class="history-pager"
          @current-change="loadHistoryList"
        />
      </div>
    </el-drawer>

  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  EditPen, Search, UploadFilled, MagicStick, Loading,
  InfoFilled, DocumentAdd, Refresh, DocumentCopy, Select, Files, ArrowRight, Lock
} from '@element-plus/icons-vue'
import {
  listFormTemplates, extractFormFields, confirmFormFill, listFormFillTasks, getFormFillTask
} from '@/api/formFill'

const route = useRoute()
const router = useRouter()

// ====================== 模板 ======================
const templates = ref([])
const activeTemplate = ref(null)
const tplKeyword = ref('')
const filteredTemplates = computed(() => {
  const k = tplKeyword.value.trim().toLowerCase()
  if (!k) return templates.value
  return templates.value.filter((t) =>
    (t.name || '').toLowerCase().includes(k) || (t.code || '').toLowerCase().includes(k))
})

/**
 * 下拉选项: 搜索过滤后仍保留当前选中项。
 * <p>
 * 否则按关键字过滤时当前模板不在选项里, el-select 只能回退显示 code, 造成误解。
 */
const tplOptions = computed(() => {
  const list = filteredTemplates.value
  const cur = activeTemplate.value
  return cur && !list.some((t) => t.id === cur.id) ? [cur, ...list] : list
})

/** 可搜索下拉的过滤: 同步关键字到 tplKeyword, 由 filteredTemplates 统一按名称/编码过滤 */
function onTplFilter(query) {
  tplKeyword.value = query
}

/** 类型/格式徽标文案: 有格式约束时优先显示格式(手机号/邮箱), 比 "string" 更有信息量 */
const TYPE_LABELS = {
  string: '文本', text: '长文本', number: '数字', decimal: '小数',
  date: '日期', boolean: '是否', enum: '枚举'
}
const FORMAT_LABELS = {
  phone: '手机号', email: '邮箱', url: '网址', idcard: '身份证号', creditcode: '信用代码'
}
function typeText(f) {
  const fmt = f.format
  if (fmt) return FORMAT_LABELS[fmt] || fmt
  return TYPE_LABELS[f.type] || f.type || ''
}

function catIndex(cat) {
  const list = ['售后', '财务', '人事', '通用']
  const i = list.indexOf(cat)
  return i < 0 ? 0 : i
}

async function loadTemplates() {
  try {
    templates.value = (await listFormTemplates(false)) || []
    // 只有 URL 明确指定模板时才自动选中; 否则停留在「未选择」,
    // 让第 1 步成为真实的动作, 后续步骤的锁定态才有意义
    const wanted = templates.value.find((t) => t.code === route.query.templateCode)
    if (!activeTemplate.value && wanted) selectTemplate(wanted)
  } catch (e) {
    // 拦截器已提示
  }
}

/**
 * 步骤徽标状态。
 * <p>
 * current 当前可操作 / done 已完成 / wait 待开始 / locked 上一步未完成。
 * 未选模板时第 2、3 步一律 locked, 对应区域禁用输入, 避免用户白填一遍再被清空。
 */
function stepClass(step) {
  if (!activeTemplate.value) {
    return step === 1 ? 'current' : 'locked'
  }
  if (step === 1) return 'done'
  if (step === 2) return result.value ? 'done' : 'current'
  if (!result.value) return 'wait'
  return result.value.status === 'CONFIRMED' ? 'done' : 'current'
}

/** 下拉选择: 按 code 定位模板; 清空时回到第 1 步, 后续步骤重新锁定 */
function onTemplateSelect(code) {
  if (!code) {
    activeTemplate.value = null
    result.value = null
    values.value = {}
    focusKey.value = ''
    return
  }
  const t = templates.value.find((x) => x.code === code)
  if (t) selectTemplate(t)
}

function selectTemplate(t) {
  if (activeTemplate.value?.id === t.id) return
  activeTemplate.value = t
  result.value = null
  values.value = {}
  focusKey.value = ''
  content.value = ''
  clearImage()
}

/** 模板管理已独立成页, 工作台只保留选择 */
function goTemplateManage() {
  router.push('/form-template')
}

// ====================== 素材 ======================
const mode = ref('text')
const content = ref('')
const dragging = ref(false)
const fileInput = ref(null)
const image = reactive({ base64: '', mime: 'image/png', name: '', size: 0, preview: '' })

const EXAMPLES = {
  after_sale_ticket: '你好，我是张伟，电话 138-0013-8000。昨天买的空气炸锅（订单号 20261208001）到现在还没发货，客服也不回我，太气人了，今天必须给我一个说法！',
  invoice_claim: '电子发票 发票号码：25312000000123456789 开票日期：2026年12月03日 销售方：杭州云栖商贸有限公司 纳税人识别号：91330100MA2XXXXX1K 价税合计：¥1,280.00 税额：¥147.61',
  customer_profile: '名片：李娜 杭州深蓝科技有限公司 商务总监 手机：139-0571-8888 邮箱：lina@deepblue-tech.com'
}

function fillExample() {
  if (!activeTemplate.value) return ElMessage.warning('请先选择表单模板')
  content.value = EXAMPLES[activeTemplate.value.code] || '把包含目标信息的文字粘贴到这里'
}

function onModeChange() {
  if (mode.value === 'text') clearImage()
}

function pickFile() {
  fileInput.value?.click()
}

function onDrop(e) {
  dragging.value = false
  const file = e.dataTransfer?.files?.[0]
  if (file) handleFile(file)
}

function onFileChange(e) {
  const file = e.target.files?.[0]
  if (file) handleFile(file)
  e.target.value = ''
}

async function handleFile(file) {
  if (!file.type.startsWith('image/')) return ElMessage.warning('请选择图片文件')
  if (file.size > 12 * 1024 * 1024) return ElMessage.warning('原图超过 12MB，请压缩后再上传')
  try {
    const out = await compressImage(file)
    image.base64 = out.base64
    image.mime = out.mime
    image.name = file.name
    image.size = out.size
    image.preview = `data:${out.mime};base64,${out.base64}`
  } catch (e) {
    ElMessage.error('图片处理失败，请换一张重试')
  }
}

function clearImage() {
  image.base64 = ''
  image.preview = ''
  image.size = 0
  image.name = ''
}

/** 前端压缩: 长边 ≤1600、JPEG 0.85 —— 控制 base64 体积, 避免请求体过大与识别变慢 */
function compressImage(file, maxSide = 1600, quality = 0.85) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => {
      const img = new Image()
      img.onload = () => {
        let { width, height } = img
        const scale = Math.min(1, maxSide / Math.max(width, height))
        width = Math.round(width * scale)
        height = Math.round(height * scale)
        const canvas = document.createElement('canvas')
        canvas.width = width
        canvas.height = height
        const ctx = canvas.getContext('2d')
        ctx.fillStyle = '#fff'
        ctx.fillRect(0, 0, width, height)
        ctx.drawImage(img, 0, 0, width, height)
        const dataUrl = canvas.toDataURL('image/jpeg', quality)
        const base64 = dataUrl.split(',')[1]
        const size = Math.round((base64.length * 3) / 4)
        resolve({ base64, mime: 'image/jpeg', size })
      }
      img.onerror = reject
      img.src = reader.result
    }
    reader.onerror = reject
    reader.readAsDataURL(file)
  })
}

function formatSize(bytes) {
  if (!bytes) return '0 KB'
  return bytes > 1024 * 1024 ? (bytes / 1024 / 1024).toFixed(1) + ' MB' : Math.round(bytes / 1024) + ' KB'
}

const canExtract = computed(() => {
  if (!activeTemplate.value) return false
  return mode.value === 'text' ? !!content.value.trim() : !!image.base64
})

// ====================== 抽取 ======================
const extracting = ref(false)
const confirming = ref(false)
const result = ref(null)
const values = ref({})
const focusKey = ref('')
const readonlyResult = computed(() => result.value?.status === 'CONFIRMED')

const hitCount = computed(() =>
  (result.value?.results || []).filter((r) => r.value && String(r.value).trim()).length)
const hitText = computed(() =>
  (result.value ? `${hitCount.value}/${(result.value.results || []).length}` : '—'))
const needConfirmCount = computed(() =>
  (result.value?.results || []).filter((r) => r.status === 'NEED_CONFIRM').length)

async function doExtract() {
  if (extracting.value) return
  if (!activeTemplate.value) return ElMessage.warning('请先选择表单模板')
  if (mode.value === 'text' && !content.value.trim()) return ElMessage.warning('请先粘贴素材文本')
  if (mode.value === 'image' && !image.base64) return ElMessage.warning('请先上传素材图片')

  extracting.value = true
  focusKey.value = ''
  try {
    const payload = mode.value === 'text'
      ? { templateCode: activeTemplate.value.code, inputType: 'TEXT', content: content.value }
      : {
          templateCode: activeTemplate.value.code,
          inputType: 'IMAGE',
          imageBase64: image.base64,
          imageMime: image.mime,
          imageName: image.name
        }
    const data = await extractFormFields(payload)
    result.value = data
    const v = {}
    for (const r of data.results || []) v[r.key] = r.value || ''
    values.value = v
    if (data.failures?.length) {
      ElMessage.warning('已自动降级到其它结构化方式，结果可能略有差异')
    } else if (!hitCount.value) {
      ElMessage.warning('未抽取到任何字段，请确认素材内容或模板字段定义')
    } else {
      ElMessage.success(`抽取完成，命中 ${hitCount.value}/${(data.results || []).length} 个字段`)
    }
  } catch (e) {
    // 拦截器已提示
  } finally {
    extracting.value = false
  }
}

async function doConfirm() {
  if (!result.value || confirming.value) return
  const missing = (result.value.results || []).filter(
    (r) => r.required && !String(values.value[r.key] || '').trim())
  if (missing.length) {
    focusKey.value = missing[0].key
    return ElMessage.warning(`请先填写必填字段：${missing.map((m) => m.label).join('、')}`)
  }
  confirming.value = true
  try {
    const data = await confirmFormFill(result.value.taskId, values.value)
    result.value = { ...result.value, status: data.status || 'CONFIRMED', results: data.results || result.value.results }
    ElMessage.success('已确认保存')
    if (historyOpen.value) loadHistoryList()
  } catch (e) {
    // 拦截器已提示
  } finally {
    confirming.value = false
  }
}

function copyJson() {
  if (!result.value) return
  const payload = {}
  for (const r of result.value.results || []) payload[r.key] = values.value[r.key] || ''
  navigator.clipboard.writeText(JSON.stringify(payload, null, 2))
    .then(() => ElMessage.success('已复制到剪贴板'))
    .catch(() => ElMessage.error('复制失败，请检查浏览器权限'))
}

// ====================== 历史 ======================
const historyOpen = ref(false)
const historyLoading = ref(false)
const historyList = ref([])
const historyKeyword = ref('')
const historyPage = ref(1)
const historySize = 10
const historyTotal = ref(0)

function openHistory() {
  historyOpen.value = true
  historyPage.value = 1
  loadHistoryList()
}

async function loadHistoryList() {
  historyLoading.value = true
  try {
    const page = await listFormFillTasks({
      page: historyPage.value,
      size: historySize,
      keyword: historyKeyword.value || undefined
    })
    historyList.value = page.records || []
    historyTotal.value = page.total || 0
  } finally {
    historyLoading.value = false
  }
}

async function loadHistory(taskId) {
  try {
    const data = await getFormFillTask(taskId)
    historyOpen.value = false
    mode.value = data.inputType === 'IMAGE' ? 'image' : 'text'
    content.value = data.inputType === 'TEXT' ? (data.inputText || '') : ''
    result.value = data
    const v = {}
    for (const r of data.results || []) v[r.key] = r.value || ''
    values.value = v
    const tpl = templates.value.find((t) => t.code === data.templateCode)
    if (tpl) activeTemplate.value = tpl
  } catch (e) { /* ignore */ }
}

watch(historyKeyword, () => {
  historyPage.value = 1
  loadHistoryList()
})

// ====================== 模板编辑 ======================
// ====================== 展示工具 ======================
const STATUS_TEXT = {
  AUTO: 'AI 已填',
  NEED_CONFIRM: '待确认',
  EMPTY: '未识别',
  DROPPED: '已丢弃',
  MODIFIED: '已修正',
  EXTRACTED: '待确认',
  CONFIRMED: '已确认',
  CANCELLED: '已取消',
  FAILED: '失败'
}

function statusTextOf(s) {
  return STATUS_TEXT[s] || s || '—'
}

function toneOf(s) {
  if (s === 'AUTO') return 'ok'
  if (s === 'NEED_CONFIRM') return 'warn'
  if (s === 'EMPTY') return 'bad'
  if (s === 'DROPPED') return 'drop'
  return 'mod'
}

function pct(c) {
  return Math.round((Number(c) || 0) * 100) + '%'
}

function formatTime(t) {
  if (!t) return '—'
  return String(t).replace('T', ' ').slice(0, 16)
}

onMounted(loadTemplates)
</script>

<style scoped>
.ff-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 4px 2px 18px;
  min-height: 100%;
}

/* ---------- 顶部 ---------- */
.ff-head {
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
  max-width: 720px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #6b7488;
}
.flow-steps {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}
.flow-step {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: #a3a9ba;
  transition: color 0.15s;
}
.flow-step i {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 17px;
  height: 17px;
  border-radius: 50%;
  background: #eef1f8;
  color: #9aa2b6;
  font-style: normal;
  font-size: 10.5px;
  font-weight: 700;
}
.flow-step.current { color: #4f46e5; font-weight: 600; }
.flow-step.current i { background: #4f46e5; color: #fff; }
.flow-step.done { color: #1f9d63; }
.flow-step.done i { background: #e7f8f0; color: #1f9d63; }
.flow-step.wait, .flow-step.locked { color: #b6bccb; }
.flow-arrow { color: #cdd3e1; font-size: 11px; }
.data-entry {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  padding: 6px 11px;
  border: 1px solid #dfe5fa;
  border-radius: 8px;
  background: #fff;
  color: #4f46e5;
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  transition: all 0.15s;
}
.data-entry:hover {
  border-color: #b9c4ff;
  background: #f6f8ff;
  transform: translateY(-1px);
}
.data-entry .entry-arrow { font-size: 11px; opacity: 0.7; }
.head-stats {
  display: flex;
  gap: 8px;
  flex: none;
}
.stat {
  min-width: 82px;
  padding: 10px 14px;
  border-radius: 11px;
  background: #fff;
  border: 1px solid #e9edf9;
  text-align: center;
}
.stat.warn { border-color: #fde3ad; background: #fffdf5; }
.stat-num {
  display: block;
  font-size: 17px;
  font-weight: 700;
  color: #2b3550;
  line-height: 1.2;
}
.stat.warn .stat-num { color: #b45309; }
.stat-label {
  display: block;
  margin-top: 3px;
  font-size: 11px;
  color: #98a1b3;
}

/* ---------- 三栏 ---------- */
.ff-grid {
  display: grid;
  grid-template-columns: 252px minmax(320px, 1fr) minmax(420px, 1.15fr);
  gap: 14px;
  align-items: start;
}
.panel {
  display: flex;
  flex-direction: column;
  min-height: 560px;
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  border: 1px solid var(--line, #e8ecf5);
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: nowrap;
  margin-bottom: 12px;
}
.panel-title {
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 7px;
  font-size: 13px;
  font-weight: 700;
  color: #2b3550;
  white-space: nowrap;
}
/* 步骤徽标: 当前/已完成/待开始/锁定 四种状态 */
.step-badge {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 19px;
  height: 19px;
  border-radius: 50%;
  background: #eef1f8;
  color: #9aa2b6;
  font-size: 11px;
  font-style: normal;
  font-weight: 700;
}
.step-badge.current {
  background: var(--brand, #4f46e5);
  color: #fff;
  box-shadow: 0 2px 8px rgba(79, 70, 229, 0.25);
}
.step-badge.done { background: #e7f8f0; color: #1f9d63; }
.step-badge.wait { background: #eef1f8; color: #9aa2b6; }
.step-badge.locked { background: #f4f5f9; color: #c4cad8; }
.step-hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  padding: 8px 10px;
  border: 1px solid #f6e3c6;
  border-radius: 8px;
  background: #fff9ef;
  font-size: 11.5px;
  line-height: 1.5;
  color: #a9752c;
}
.step-hint .el-icon { flex: none; }
.panel-actions { display: flex; align-items: center; flex: none; gap: 8px; white-space: nowrap; }
.link-btn {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border: 0;
  background: transparent;
  color: var(--brand, #4f46e5);
  font-size: 12px;
  padding: 3px 6px;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
}
.link-btn:hover:not(:disabled) { background: #eef2ff; }
.link-btn:disabled { color: #c2c8d6; cursor: not-allowed; }

/* ---------- 模板选择 ---------- */
.tpl-panel { min-height: 560px; }
.tpl-select { width: 100%; margin-bottom: 9px; }
.tpl-opt { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.to-name { font-size: 13px; color: #2b3550; }
.to-code { font-size: 10.5px; color: #a3a9ba; font-family: monospace; }
.tpl-opt-empty { padding: 8px 0; font-size: 12px; color: #98a1b3; }
.tpl-idle {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  margin-top: 14px;
  padding: 18px 12px;
  border: 1px dashed #e4e9f5;
  border-radius: 9px;
  background: #fafbff;
  text-align: center;
  color: #a8afc0;
}
.tpl-idle .el-icon { font-size: 20px; color: #c8d0e4; }
.tpl-idle p { margin: 7px 0 0; font-size: 11.5px; line-height: 1.6; }
.tpl-current {
  margin-top: 14px;
  padding-top: 13px;
  border-top: 1px dashed #e8ecf5;
}
.tc-head { display: flex; align-items: center; gap: 8px; }
.tpi-badge {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12.5px;
  font-weight: 700;
  color: #fff;
  background: #7c8cf8;
}
.tpi-badge.cat-0 { background: linear-gradient(135deg, #f0846c, #e2604a); }
.tpi-badge.cat-1 { background: linear-gradient(135deg, #5fb7f0, #3d8fd6); }
.tpi-badge.cat-2 { background: linear-gradient(135deg, #6fc79a, #3fa877); }
.tpi-badge.cat-3 { background: linear-gradient(135deg, #9c8cf7, #7a63e8); }
.tc-title { min-width: 0; }
.tc-name {
  font-size: 12.5px;
  font-weight: 700;
  color: #2b3550;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tc-code {
  margin-top: 1px;
  font-size: 10.5px;
  color: #a3a9ba;
  font-family: monospace;
}
.tc-desc {
  margin: 9px 0 0;
  font-size: 11.5px;
  line-height: 1.65;
  color: #8c93a6;
}
.tc-fields-label {
  margin-top: 11px;
  font-size: 11px;
  font-weight: 600;
  color: #7b83a8;
}
.tc-fields {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 7px;
}
.tc-chip {
  padding: 2px 7px;
  border-radius: 5px;
  background: #f2f5fc;
  border: 1px solid #e8edfa;
  font-size: 10.5px;
  color: #5c6780;
}
.tc-chip i { color: #e2604a; font-style: normal; margin-left: 2px; }
.tpl-empty {
  padding: 26px 10px;
  text-align: center;
  font-size: 12px;
  color: #a3a9ba;
}

/* ---------- 素材 ---------- */
.src-body { display: flex; flex-direction: column; gap: 8px; }
.src-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11.5px;
  color: #a3a9ba;
}
.src-ops { display: flex; gap: 4px; }
.char-count.over { color: #e2604a; font-weight: 600; }
.uploader {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 250px;
  border: 1.5px dashed #d6ddf0;
  border-radius: 12px;
  background: #fbfcff;
  cursor: pointer;
  overflow: hidden;
  transition: all 0.16s;
}
.uploader:hover, .uploader.dragging { border-color: #a9b6f5; background: #f6f8ff; }
.uploader.locked {
  cursor: not-allowed;
  opacity: 0.55;
  background: #fafbfe;
}
.uploader.locked:hover { border-color: #d6ddf0; background: #fafbfe; }
.up-icon { font-size: 34px; color: #b3bde0; }
.up-title { margin-top: 10px; font-size: 13px; font-weight: 600; color: #4b5568; }
.up-tip { margin-top: 5px; font-size: 11.5px; color: #a3a9ba; }
.up-preview { width: 100%; height: 100%; object-fit: contain; }
.up-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(27, 34, 56, 0.45);
  color: #fff;
  font-size: 13px;
  opacity: 0;
  transition: opacity 0.16s;
}
.uploader:hover .up-mask { opacity: 1; }
.extract-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 14px;
  height: 42px;
  border: 0;
  border-radius: 10px;
  background: linear-gradient(120deg, #5b6cf0, #4f46e5);
  color: #fff;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 5px 14px rgba(79, 70, 229, 0.24);
  transition: all 0.16s;
}
.extract-btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 7px 18px rgba(79, 70, 229, 0.3); }
.extract-btn:disabled { opacity: 0.55; cursor: not-allowed; box-shadow: none; }
.kbd {
  font-size: 10.5px;
  font-weight: 400;
  padding: 2px 6px;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.18);
}
.tip-card {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  padding: 11px 12px;
  border-radius: 10px;
  background: #f7f9ff;
  border: 1px solid #e9eefc;
  font-size: 11.5px;
  color: #7b83a8;
  line-height: 1.6;
}
.tip-card .el-icon { flex: none; color: #7c8cf8; margin-top: 1px; }
.tip-card b { display: block; color: #4b5568; font-size: 12px; margin-bottom: 2px; }
.tip-card p { margin: 0; }

/* ---------- 结果 ---------- */
.task-id { font-size: 11px; color: #a3a9ba; }
.res-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 40px 24px;
  text-align: center;
  color: #a3a9ba;
}
.res-empty .el-icon { font-size: 42px; color: #d6ddf0; }
.res-empty.locked { color: #b6bccb; }
.res-empty.locked .el-icon { color: #dfe3ee; }
.res-empty p { margin: 0; font-size: 12.5px; max-width: 320px; line-height: 1.7; }
.res-empty ul {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
  text-align: left;
  font-size: 11.5px;
  line-height: 2;
}
.res-empty li { display: flex; align-items: center; gap: 7px; }
.dot { width: 7px; height: 7px; border-radius: 50%; flex: none; }
.dot.ok { background: #10b981; }
.dot.warn { background: #f59e0b; }
.dot.bad { background: #ef4444; }
.res-skeleton { display: flex; flex-direction: column; gap: 16px; padding: 12px 4px; }
.sk-row { display: flex; flex-direction: column; gap: 9px; }
.sk-line {
  height: 12px;
  border-radius: 6px;
  background: linear-gradient(90deg, #f1f3f9 25%, #e8ecf7 37%, #f1f3f9 63%);
  background-size: 400% 100%;
  animation: shimmer 1.4s infinite;
}
.sk-line.w40 { width: 40%; }
.sk-line.w90 { width: 90%; height: 30px; }
@keyframes shimmer { 0% { background-position: 100% 0; } 100% { background-position: 0 0; } }
.res-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}
.res-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 12px;
}
.meta-chip {
  font-size: 11px;
  padding: 3px 8px;
  border-radius: 6px;
  background: #eef2ff;
  color: #4f46e5;
  font-weight: 600;
}
.meta-chip.soft { background: #f2f4f9; color: #7b83a8; font-weight: 500; }
.meta-chip.success { background: #e8f8f0; color: #0f9d68; }
.meta-chip.danger { background: #fdeeeb; color: #d9503f; }
.field-list {
  display: flex;
  flex-direction: column;
  gap: 9px;
  overflow-y: auto;
  max-height: calc(100vh - 400px);
  padding-right: 2px;
}
.field-card {
  padding: 10px 12px;
  border: 1px solid #edf0f7;
  border-left-width: 3px;
  border-radius: 10px;
  background: #fcfdff;
  transition: all 0.15s;
}
.field-card.focused { border-color: #c3ccff; background: #f8faff; }
.field-card.st-ok { border-left-color: #10b981; }
.field-card.st-warn { border-left-color: #f59e0b; background: #fffdf6; }
.field-card.st-bad { border-left-color: #ef4444; background: #fffbfa; }
.field-card.st-drop { border-left-color: #c4cad6; opacity: 0.72; }
.field-card.st-mod { border-left-color: #5b6cf0; }
.fc-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 7px;
}
.fc-label { font-size: 12.5px; font-weight: 600; color: #2b3550; }
.req { color: #e2604a; margin-left: 2px; }
.fc-type {
  font-size: 10px;
  color: #98a1b3;
  background: #f2f4f9;
  padding: 1px 5px;
  border-radius: 4px;
}
.fc-pill {
  font-size: 10.5px;
  padding: 1px 7px;
  border-radius: 5px;
  font-weight: 600;
}
.st-ok .fc-pill { background: #e8f8f0; color: #0f9d68; }
.st-warn .fc-pill { background: #fef4e2; color: #b45309; }
.st-bad .fc-pill { background: #fdeeeb; color: #d9503f; }
.st-drop .fc-pill { background: #f2f4f9; color: #8c93a6; }
.st-mod .fc-pill { background: #eef2ff; color: #4f46e5; }
.fc-conf {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 10.5px;
  color: #98a1b3;
}
.conf-bar {
  display: block;
  width: 42px;
  height: 4px;
  border-radius: 3px;
  background: #eef0f7;
  overflow: hidden;
}
.conf-bar i { display: block; height: 100%; border-radius: 3px; background: #10b981; }
.st-warn .conf-bar i { background: #f59e0b; }
.st-bad .conf-bar i, .st-drop .conf-bar i { background: #d5dae5; }
.fc-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 7px;
  font-size: 11px;
  color: #98a1b3;
}
.fc-source { color: #8c93a6; }
.fc-source mark {
  background: #fff4d6;
  color: #7a5b12;
  padding: 1px 4px;
  border-radius: 3px;
  font-style: normal;
}
.fc-msg { color: #b45309; }
.st-drop .fc-msg { color: #8c93a6; }
.res-actions {
  display: flex;
  gap: 8px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid #f1f3f9;
}
.ghost-btn, .primary-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 34px;
  padding: 0 14px;
  border-radius: 8px;
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.15s;
}
.ghost-btn {
  border: 1px solid #e4e8f2;
  background: #fff;
  color: #4b5568;
}
.ghost-btn:hover:not(:disabled) { border-color: #c3ccff; color: var(--brand, #4f46e5); }
.primary-btn {
  flex: 1;
  border: 0;
  background: linear-gradient(120deg, #5b6cf0, #4f46e5);
  color: #fff;
  font-weight: 600;
  box-shadow: 0 4px 12px rgba(79, 70, 229, 0.22);
}
.primary-btn:hover:not(:disabled) { transform: translateY(-1px); }
.ghost-btn:disabled, .primary-btn:disabled { opacity: 0.5; cursor: not-allowed; box-shadow: none; transform: none; }
.rotating { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

/* ---------- 历史 ---------- */
.history-body { display: flex; flex-direction: column; gap: 12px; height: 100%; }
.history-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 120px;
  overflow-y: auto;
}
.history-item {
  padding: 10px 12px;
  border: 1px solid #edf0f7;
  border-radius: 10px;
  background: #fcfdff;
  cursor: pointer;
  transition: all 0.15s;
}
.history-item:hover { border-color: #cfd8ff; background: #f8faff; }
.hi-top { display: flex; align-items: center; justify-content: space-between; }
.hi-name { font-size: 12.5px; font-weight: 600; color: #2b3550; }
.hi-pill {
  font-size: 10.5px;
  padding: 1px 7px;
  border-radius: 5px;
  background: #f2f4f9;
  color: #7b83a8;
}
.hi-pill.hs-confirmed { background: #e8f8f0; color: #0f9d68; }
.hi-pill.hs-extracted { background: #fef4e2; color: #b45309; }
.hi-pill.hs-failed { background: #fdeeeb; color: #d9503f; }
.hi-preview {
  margin-top: 5px;
  font-size: 11.5px;
  color: #8c93a6;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hi-meta {
  display: flex;
  gap: 10px;
  margin-top: 6px;
  font-size: 10.5px;
  color: #a3a9ba;
}
.history-pager { justify-content: center; }

/* ---------- 响应式 ---------- */
@media (max-width: 1420px) {
  .ff-grid { grid-template-columns: 236px minmax(280px, 1fr) minmax(360px, 1fr); }
  .head-stats .stat:nth-child(3) { display: none; }
}
@media (max-width: 1180px) {
  .ff-grid { grid-template-columns: 1fr 1fr; }
  .tpl-panel { grid-column: 1 / -1; min-height: auto; }
  .tpl-select { max-width: 320px; }
  .head-stats { display: none; }
  .field-list { max-height: none; }
}
@media (max-width: 860px) {
  .ff-grid { grid-template-columns: 1fr; }
  .ff-head { flex-direction: column; align-items: flex-start; }
  .panel { min-height: auto; }
}
</style>
