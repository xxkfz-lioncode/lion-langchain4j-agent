<template>
  <div class="ft-page">
    <!-- ==================== 顶部 ==================== -->
    <section class="ft-head">
      <div class="head-main">
        <h2 class="head-title">
          <el-icon><Files /></el-icon>
          表单模板 · 字段定义中心
        </h2>
        <p class="head-sub">
          模板即「一份字段定义」，新增表单无需改代码。所有模板均可自由编辑、复制、删除；填表与数据查询请从卡片上的快捷入口进入。
        </p>
      </div>
      <div class="head-stats">
        <div class="stat"><span class="stat-num">{{ templates.length }}</span><span class="stat-label">全部模板</span></div>
        <div class="stat"><span class="stat-num">{{ enabledCount }}</span><span class="stat-label">启用中</span></div>
        <div class="stat"><span class="stat-num">{{ fieldTotal }}</span><span class="stat-label">字段总数</span></div>
      </div>
    </section>

    <!-- ==================== 模板卡片 ==================== -->
    <section class="ft-card">
      <div class="ft-toolbar">
        <el-input v-model="keyword" class="kw-input" placeholder="搜索模板名称 / 编码 / 分类" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <div class="toolbar-right">
          <button class="ghost-btn" @click="loadTemplates">
            <el-icon><Refresh /></el-icon>刷新
          </button>
          <button v-if="isAdmin" class="primary-btn" @click="openEditor()">
            <el-icon><Plus /></el-icon>新建模板
          </button>
        </div>
      </div>

      <div v-loading="loading" class="tpl-grid">
        <div v-for="t in filtered" :key="t.id" class="tpl-card">
          <div class="tc-top">
            <span class="tc-badge" :class="'cat-' + catIndex(t.category)">{{ t.name.charAt(0) }}</span>
            <div class="tc-title">
              <div class="tc-name">{{ t.name }}</div>
              <div class="tc-code">{{ t.code }}</div>
            </div>
          </div>

          <p class="tc-desc">{{ t.description || '暂无用途说明' }}</p>

          <div class="tc-meta">
            <span>{{ t.fieldCount }} 个字段</span>
            <span class="dot"></span>
            <span>{{ t.category || '通用' }}</span>
            <span class="dot"></span>
            <span>{{ t.enabled === 0 ? '已停用' : '启用中' }}</span>
          </div>

          <!-- 字段预览: 展开后可看完整定义 -->
          <div class="tc-fields">
            <span
              v-for="f in visibleFields(t)"
              :key="f.key"
              class="fchip"
              :title="f.hint || f.label"
            >
              {{ f.label }}<i v-if="f.required">*</i>
            </span>
            <button v-if="(t.fields || []).length > 8" class="fmore" @click="toggleExpand(t)">
              {{ expanded.has(t.id) ? '收起' : `+${(t.fields || []).length - 8}` }}
            </button>
          </div>

          <div class="tc-bottom">
            <span class="tc-time" :title="formatTime(t.updateTime || t.createTime)">
              更新 {{ shortTime(t.updateTime || t.createTime) }}
            </span>
            <div class="tc-ops">
              <button class="op primary" @click="goFill(t)">去填表</button>
              <button class="op secondary" @click="goData(t)">数据</button>
              <template v-if="isAdmin">
                <span class="op-sep"></span>
                <button class="op ghost" @click="onCopy(t)">复制</button>
                <button class="op ghost" @click="openEditor(t)">编辑</button>
                <button class="op danger" @click="onDelete(t)">删除</button>
              </template>
            </div>
          </div>
        </div>

        <div v-if="!loading && !filtered.length" class="tpl-empty">
          <el-icon><Files /></el-icon>
          <p>{{ keyword ? '没有匹配的模板' : '还没有模板' }}</p>
          <button v-if="isAdmin && keyword" class="link-btn" @click="keyword = ''">清空搜索</button>
          <button v-else-if="isAdmin" class="link-btn" @click="openEditor()">新建第一个模板</button>
        </div>
      </div>
    </section>

    <!-- ==================== 字段定义说明 ==================== -->
    <section class="ft-guide">
      <div class="guide-title">字段定义说明</div>
      <div class="guide-grid">
        <div><b>key</b><span>英文标识，字母开头，仅字母数字下划线；抽取结果的 JSON 键</span></div>
        <div><b>type</b><span>string / text / number / decimal / date / phone / email / enum / boolean</span></div>
        <div><b>必填</b><span>确认时强制校验，未识别会被前端拦住</span></div>
        <div><b>hint</b><span>字段说明会写进提示词，直接决定抽取准确率，建议写具体</span></div>
        <div><b>enum</b><span>枚举字段必须填至少 2 个可选值，标准化时会做同义归一</span></div>
        <div><b>上限</b><span>单表单最多 30 个字段，超出会显著降低抽取完整率</span></div>
      </div>
    </section>

    <!-- ==================== 抽屉: 模板编辑 ==================== -->
    <el-drawer
      v-model="editorOpen"
      :title="editorTitle"
      size="min(1180px, 94vw)"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="editor-body">
        <!-- 基本信息两列并排: 宽抽屉下不必每行只放一个输入框 -->
        <div class="ed-row two">
          <div>
            <label>模板编码</label>
            <el-input v-model="form.code" size="small" :disabled="!!form.id" placeholder="小写字母/数字/下划线，如 after_sale_ticket" />
          </div>
          <div>
            <label>模板名称</label>
            <el-input v-model="form.name" size="small" placeholder="如 售后工单" />
          </div>
        </div>
        <div class="ed-row two">
          <div>
            <label>分类</label>
            <el-input v-model="form.category" size="small" placeholder="售后 / 财务 / 人事" />
          </div>
          <div>
            <label>用途说明</label>
            <el-input v-model="form.description" size="small" placeholder="一句话说明这个表单用来做什么" />
          </div>
        </div>

        <div class="ed-fields-head">
          <span>字段定义 <b>{{ form.fields.length }}</b> / 30</span>
          <button class="link-btn" @click="addField">+ 添加字段</button>
        </div>

        <div class="ed-fields">
          <!-- 表头: 折叠态只显示高频列, 低频属性展开后编辑 -->
          <div class="ed-head-row">
            <span class="ed-col-idx">#</span>
            <span class="ed-col-label" title="展示名：填表页与表单上显示给人看的名称">展示名</span>
            <span class="ed-col-type" title="类型：只描述数据形状，string 短文本 / text 长文本 / number 整数 / decimal 小数 / date 日期 / boolean 是否 / enum 枚举">类型</span>
            <span class="ed-col-req" title="必填：AI 未抽到且人工未补时会拦住确认保存">必填</span>
            <span class="ed-col-rules" title="约束：格式、长度、数值/日期区间、正则、跨字段比较；展开字段后可详细配置">约束</span>
            <span class="ed-col-op">操作</span>
          </div>

          <div v-for="(f, i) in form.fields" :key="f.uid" class="ed-field" :class="{ open: f.open }">
            <!-- 折叠态: 只放高频属性, 约束以标签回显, 不展开也能看清字段有多严格 -->
            <div class="ed-field-top">
              <span class="ed-index">{{ i + 1 }}</span>
              <el-input v-model="f.label" size="small" class="ed-in-label" placeholder="展示名(如 公司名称)" />
              <el-select
                v-model="f.type"
                size="small"
                class="ed-sel-type"
                title="数据类型：决定值怎么解析和标准化"
                @change="onFieldTypeChange(f)"
              >
                <el-option v-for="o in TYPE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
              <el-checkbox v-model="f.required" size="small">必填</el-checkbox>
              <div class="ed-rule-tags">
                <span v-if="f.format" class="ed-tag fmt">{{ formatLabel(f.format) }}</span>
                <span v-for="(r, ri) in f.rules" :key="ri" class="ed-tag" :class="r.kind">{{ ruleTag(f, r) }}</span>
                <span v-if="!f.format && !f.rules.length" class="ed-tag-empty">无约束</span>
              </div>
              <div class="ed-ops">
                <button class="icon-btn" :title="f.open ? '收起详情' : '展开详情'" @click="f.open = !f.open">
                  <el-icon class="ed-caret" :class="{ open: f.open }"><ArrowRight /></el-icon>
                </button>
                <button
                  class="icon-btn"
                  title="上移一位（决定填表页与数据表的列顺序）"
                  :disabled="i === 0"
                  @click="moveField(i, -1)"
                >
                  <el-icon><Top /></el-icon>
                </button>
                <button
                  class="icon-btn"
                  title="下移一位"
                  :disabled="i === form.fields.length - 1"
                  @click="moveField(i, 1)"
                >
                  <el-icon><Bottom /></el-icon>
                </button>
                <button class="icon-btn danger" title="删除字段" @click="removeField(i)">
                  <el-icon><Delete /></el-icon>
                </button>
              </div>
            </div>

            <!-- 展开态: key / 格式 / 说明 / 约束配置 -->
            <div v-if="f.open" class="ed-field-detail">
              <div class="ed-detail-row">
                <span
                  class="ed-inline-label wide"
                  title="字段标识：英文小写，AI 输出 JSON 的键名，也是结果里的存储键，保存后不建议再改"
                >key</span>
                <el-input v-model="f.key" size="small" class="ed-in-key" placeholder="英文标识，如 company" />
                <span class="ed-inline-label wide" title="格式：只对文本类生效，约束值必须长什么样">格式</span>
                <el-select
                  v-model="f.format"
                  size="small"
                  class="ed-sel-format"
                  :disabled="!isTextualType(f.type)"
                  :placeholder="isTextualType(f.type) ? '无' : '不适用'"
                  clearable
                >
                  <el-option v-for="o in FORMAT_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <template v-if="f.type === 'enum'">
                  <span
                    class="ed-inline-label wide req"
                    title="枚举可选值（必填）：AI 抽到的内容会归一到这组取值，填表页渲染为下拉框；至少 2 个"
                  >可选值</span>
                  <div
                    class="ed-in-options ed-enum-trigger"
                    :class="{ 'is-invalid': enumOptionsInvalid(f) }"
                    title="点击维护枚举可选值"
                    @click="openEnumEditor(f)"
                  >
                    <template v-if="parseOptions(f.optionsText).length">
                      <span
                        v-for="(opt, oi) in parseOptions(f.optionsText).slice(0, 4)"
                        :key="oi"
                        class="ed-enum-chip"
                      >{{ opt }}</span>
                      <span v-if="parseOptions(f.optionsText).length > 4" class="ed-enum-more">
                        +{{ parseOptions(f.optionsText).length - 4 }}
                      </span>
                    </template>
                    <span v-else class="ed-enum-placeholder">点击维护可选值</span>
                    <el-icon class="ed-enum-edit"><EditPen /></el-icon>
                  </div>
                </template>
              </div>

              <div class="ed-detail-row">
                <span class="ed-inline-label wide" title="只写进抽取提示词，不展示给填表人；写清取值范围能明显提高准确率">说明</span>
                <el-input v-model="f.hint" size="small" placeholder="字段说明(直接影响抽取准确率，如：取发票上的销售方名称，不要取购买方)" />
              </div>

              <div class="ed-rules">
                <div class="ed-rules-head">
                  <span>约束规则</span>
                  <el-dropdown trigger="click" @command="(k) => addRule(f, k)">
                    <button class="link-btn" type="button">+ 添加约束</button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item command="length">长度限制（文本字数）</el-dropdown-item>
                        <el-dropdown-item command="range">数值 / 日期区间</el-dropdown-item>
                        <el-dropdown-item command="pattern">正则匹配</el-dropdown-item>
                        <el-dropdown-item command="cross">跨字段比较</el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>

                <div v-for="(r, ri) in f.rules" :key="ri" class="ed-rule-row">
                  <span class="ed-rule-kind">{{ ruleKindLabel(r.kind) }}</span>

                  <template v-if="r.kind === 'length'">
                    <el-input v-model="r.minLength" size="small" class="ed-num" placeholder="最少" />
                    <span class="ed-dash">~</span>
                    <el-input v-model="r.maxLength" size="small" class="ed-num" placeholder="最多" />
                    <span class="ed-unit">字</span>
                  </template>

                  <template v-else-if="r.kind === 'range'">
                    <el-input v-model="r.min" size="small" class="ed-num" placeholder="下界" />
                    <span class="ed-dash">~</span>
                    <el-input v-model="r.max" size="small" class="ed-num" placeholder="上界" />
                  </template>

                  <template v-else-if="r.kind === 'pattern'">
                    <el-input v-model="r.pattern" size="small" class="ed-regex" placeholder="如 ^[A-Z]{2}\d{8}$" />
                  </template>

                  <template v-else>
                    <el-select v-model="r.op" size="small" class="ed-op">
                      <el-option v-for="o in OP_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
                    </el-select>
                    <el-select
                      v-model="r.field"
                      size="small"
                      class="ed-target"
                      filterable
                      placeholder="选择比较字段"
                    >
                      <el-option
                        v-for="o in crossTargets(f)"
                        :key="o.key"
                        :label="o.label + ' (' + o.key + ')'"
                        :value="o.key"
                      />
                    </el-select>
                  </template>

                  <el-input v-model="r.message" size="small" class="ed-msg" placeholder="提示语(可选)" />
                  <button class="icon-btn danger" title="删除该约束" @click="f.rules.splice(ri, 1)">
                    <el-icon><Delete /></el-icon>
                  </button>
                </div>

                <div v-if="!f.rules.length" class="ed-rules-empty">
                  暂无约束。可配置正则、长度、数值/日期区间，或「开始日期 ≤ 结束日期」这类跨字段比较。
                </div>
              </div>

              <div v-if="f.type === 'enum' && enumOptionsInvalid(f)" class="ed-field-err">
                枚举字段是必填项：至少填写 2 个可选值，用逗号分隔
              </div>
            </div>
          </div>
          <div v-if="!form.fields.length" class="tpl-empty">还没有字段，点「添加字段」开始</div>
        </div>

        <div class="ed-actions">
          <button class="ghost-btn" @click="editorOpen = false">取消</button>
          <button class="primary-btn" :disabled="saving" @click="saveTemplate">
            {{ saving ? '保存中…' : '保存模板' }}
          </button>
        </div>
      </div>
    </el-drawer>

    <!-- 枚举可选值维护弹窗: 逐行编辑, 确认后回写到字段的 optionsText -->
    <el-dialog
      v-model="enumEditorOpen"
      :title="enumDialogTitle"
      width="440px"
      draggable
      :close-on-click-modal="false"
      append-to-body
    >
      <div class="enum-dlg-tip">
        填表页将渲染为下拉框，AI 抽取到的内容会归一到这里的取值；至少填写 2 个。
      </div>
      <div class="enum-dlg-rows">
        <div v-for="(opt, i) in enumDraft" :key="i" class="enum-dlg-row">
          <span class="enum-dlg-idx">{{ i + 1 }}</span>
          <el-input
            v-model="enumDraft[i]"
            size="default"
            maxlength="40"
            :placeholder="`可选值 ${i + 1}`"
            @keyup.enter="appendEnumRow"
          />
          <el-icon class="enum-dlg-del" title="删除这一行" @click="removeEnumOption(i)">
            <Delete />
          </el-icon>
        </div>
        <div v-if="!enumDraft.length" class="enum-dlg-empty">还没有可选值，点下方「添加一行」开始</div>
      </div>
      <button type="button" class="enum-dlg-addrow" @click="appendEnumRow">
        <el-icon><Plus /></el-icon> 添加一行
      </button>
      <div class="enum-dlg-foot">
        <span class="enum-dlg-count" :class="{ err: enumDraft.length < 2 }">
          已添加 {{ enumDraft.length }} 个（至少 2 个）
        </span>
      </div>
      <template #footer>
        <el-button @click="enumEditorOpen = false">取消</el-button>
        <el-button type="primary" @click="confirmEnumEditor">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Files, Search, Refresh, Plus, Delete, Top, Bottom, ArrowRight, EditPen, Close
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import {
  listFormTemplates, createFormTemplate, updateFormTemplate, deleteFormTemplate, copyFormTemplate
} from '@/api/formFill'

const router = useRouter()
const auth = useAuthStore()
const isAdmin = computed(() => auth.isAdmin)

/**
 * 类型只描述「数据形状」, 格式描述「值的样貌」, 两者正交。
 * <p>
 * 早期版本把 phone / email 混在 type 里, 会导致同一个字段既想是字符串又想是手机号时无从表达;
 * 现在统一为 type=string + format=phone, 旧模板在读取时自动迁移。
 */
const TYPE_OPTIONS = [
  { value: 'string', label: '短文本' },
  { value: 'text', label: '长文本' },
  { value: 'number', label: '整数' },
  { value: 'decimal', label: '小数' },
  { value: 'date', label: '日期' },
  { value: 'boolean', label: '是/否' },
  { value: 'enum', label: '枚举' }
]

const FORMAT_OPTIONS = [
  { value: 'phone', label: '手机号' },
  { value: 'email', label: '邮箱' },
  { value: 'url', label: '网址' },
  { value: 'idcard', label: '身份证号' },
  { value: 'creditcode', label: '信用代码' }
]

/** 跨字段比较符: 语义为「本字段 op 比较字段」 */
const OP_OPTIONS = [
  { value: 'lte', label: '≤' },
  { value: 'lt', label: '<' },
  { value: 'gte', label: '≥' },
  { value: 'gt', label: '>' },
  { value: 'eq', label: '=' },
  { value: 'ne', label: '≠' }
]

const RULE_KIND_LABELS = {
  length: '长度',
  range: '区间',
  pattern: '正则',
  cross: '跨字段'
}

function ruleKindLabel(kind) {
  return RULE_KIND_LABELS[kind] || kind
}

function opSymbol(op) {
  const hit = OP_OPTIONS.find((o) => o.value === op)
  return hit ? hit.label : '='
}

/** 格式的中文名(折叠态标签回显用) */
function formatLabel(format) {
  const hit = FORMAT_OPTIONS.find((o) => o.value === format)
  return hit ? hit.label : format
}

/** 只有文本类字段能叠加格式约束 */
function isTextualType(type) {
  return type === 'string' || type === 'text'
}

/** 切换类型时清掉不适用的格式与长度约束, 避免留下必被后端拒绝的组合 */
function onFieldTypeChange(f) {
  if (!isTextualType(f.type)) {
    f.format = ''
    f.rules = f.rules.filter((r) => r.kind !== 'length')
  }
  // 切到枚举时: 折叠态看不到可选值入口, 自动展开并直接弹出维护窗
  if (f.type === 'enum') {
    f.open = true
    openEnumEditor(f)
  }
}

// ====================== 字段对象与约束 ======================

let fieldSeq = 0

/**
 * 前端字段对象。
 * <p>
 * uid 让 v-for 的 key 稳定: 用数组下标做 key 时, 上下移动会让输入框内容错位到别的字段。
 * open 是纯本地展开状态, 保存时不会提交。
 */
function newField(src) {
  const base = src || {}
  return {
    uid: ++fieldSeq,
    key: base.key || '',
    label: base.label || '',
    type: base.type || 'string',
    format: base.format || '',
    required: !!base.required,
    hint: base.hint || '',
    optionsText: (base.options || []).join(','),
    rules: (base.rules || []).map((r) => ({ ...r })),
    open: false
  }
}

/** 按类型给一条空规则, 减少用户从零输入 */
function blankRule(kind) {
  if (kind === 'length') {
    return { kind, minLength: '', maxLength: '', message: '' }
  }
  if (kind === 'range') {
    return { kind, min: '', max: '', message: '' }
  }
  if (kind === 'pattern') {
    return { kind, pattern: '', message: '' }
  }
  return { kind: 'cross', op: 'lte', field: '', message: '' }
}

function addRule(f, kind) {
  if (f.rules.length >= 8) {
    return ElMessage.warning('单字段最多 8 条约束')
  }
  f.rules.push(blankRule(kind))
}

/** 跨字段比较的可选目标: 排除自己, 避免自引用 */
function crossTargets(f) {
  return form.fields
    .filter((x) => x !== f && x.key)
    .map((x) => ({ key: x.key, label: x.label || x.key }))
}

/** 约束标签文案: 折叠态一眼看清这个字段有多严格 */
function ruleTag(f, r) {
  if (r.kind === 'length') {
    const min = toInt(r.minLength)
    const max = toInt(r.maxLength)
    if (min != null && max != null) return `长度 ${min}~${max}`
    if (min != null) return `≥ ${min} 字`
    if (max != null) return `≤ ${max} 字`
    return '长度'
  }
  if (r.kind === 'range') {
    const lo = (r.min || '').trim()
    const hi = (r.max || '').trim()
    if (lo && hi) return `${lo} ~ ${hi}`
    if (lo) return `≥ ${lo}`
    if (hi) return `≤ ${hi}`
    return '区间'
  }
  if (r.kind === 'pattern') return '正则'
  if (r.kind === 'cross') {
    const target = form.fields.find((x) => x.key === r.field)
    return `${opSymbol(r.op)} ${target ? target.label || target.key : (r.field || '未选择')}`
  }
  return r.kind
}

function toInt(v) {
  if (v === '' || v == null) return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

/** 空规则在保存时丢弃, 避免占位规则干扰后端校验 */
function isRuleEmpty(r) {
  if (r.kind === 'length') return toInt(r.minLength) == null && toInt(r.maxLength) == null
  if (r.kind === 'range') return !(r.min || '').trim() && !(r.max || '').trim()
  if (r.kind === 'pattern') return !(r.pattern || '').trim()
  if (r.kind === 'cross') return !r.field
  return true
}

/** 只提交该规则用得到的字段, 不把界面中间态写进模板 */
function serializeRule(r) {
  const out = { kind: r.kind }
  if (r.message && r.message.trim()) out.message = r.message.trim()
  if (r.kind === 'length') {
    const min = toInt(r.minLength)
    const max = toInt(r.maxLength)
    if (min != null) out.minLength = min
    if (max != null) out.maxLength = max
  } else if (r.kind === 'range') {
    if ((r.min || '').trim()) out.min = r.min.trim()
    if ((r.max || '').trim()) out.max = r.max.trim()
  } else if (r.kind === 'pattern') {
    out.pattern = (r.pattern || '').trim()
  } else if (r.kind === 'cross') {
    out.field = r.field
    out.op = r.op || 'lte'
  }
  return out
}

/** 把 optionsText(逗号分隔) 解析成去重后的值数组, 供触发框展示与弹窗初始化 */
function parseOptions(text) {
  const seen = new Set()
  const out = []
  for (const raw of (text || '').split(/[,，]/)) {
    const v = raw.trim()
    if (v && !seen.has(v)) {
      seen.add(v)
      out.push(v)
    }
  }
  return out
}

// ---- 枚举可选值维护弹窗 ----
const enumEditorOpen = ref(false)
const enumDraft = ref([])
const enumFieldLabel = ref('')
const enumFieldKey = ref('')
let enumEditingField = null // 当前正在编辑的字段引用

const enumDialogTitle = computed(() => {
  const name = enumFieldLabel.value || enumFieldKey.value
  return name ? `维护枚举可选值 · ${name}` : '维护枚举可选值'
})

function openEnumEditor(f) {
  enumEditingField = f
  enumFieldLabel.value = f.label || ''
  enumFieldKey.value = f.key || ''
  // 保留空行用于直接编辑, 过滤纯空串但保留顺序
  enumDraft.value = parseOptions(f.optionsText)
  enumEditorOpen.value = true
}

/** 末尾追加一行空输入, 用户可直接编辑 */
function appendEnumRow() {
  enumDraft.value.push('')
}

function removeEnumOption(i) {
  enumDraft.value.splice(i, 1)
}

function confirmEnumEditor() {
  const cleaned = []
  const seen = new Set()
  for (const raw of enumDraft.value) {
    const v = (raw || '').trim()
    if (!v) continue
    if (seen.has(v)) {
      ElMessage.warning(`可选值「${v}」重复，请修改后再保存`)
      return
    }
    seen.add(v)
    cleaned.push(v)
  }
  if (cleaned.length < 2) {
    ElMessage.warning('枚举字段至少需要 2 个可选值')
    return
  }
  if (enumEditingField) enumEditingField.optionsText = cleaned.join(',')
  enumEditorOpen.value = false
  enumEditingField = null
}

/** 枚举可选值是否未填好(少于 2 个): 用于边框标红与行内提示, 与保存校验同一条规则 */
function enumOptionsInvalid(f) {
  if (f.type !== 'enum') return false
  const count = (f.optionsText || '').split(/[,，]/).map((s) => s.trim()).filter(Boolean).length
  return count < 2
}

// ====================== 列表 ======================
const templates = ref([])
const keyword = ref('')
const loading = ref(false)
const expanded = ref(new Set())

const filtered = computed(() => {
  const k = keyword.value.trim().toLowerCase()
  if (!k) return templates.value
  return templates.value.filter((t) =>
    [t.name, t.code, t.category].some((v) => (v || '').toLowerCase().includes(k)))
})

const enabledCount = computed(() => templates.value.filter((t) => t.enabled !== 0).length)
const fieldTotal = computed(() => templates.value.reduce((n, t) => n + (t.fieldCount || 0), 0))

function catIndex(cat) {
  const i = ['售后', '财务', '人事', '通用'].indexOf(cat)
  return i < 0 ? 0 : i
}

function visibleFields(t) {
  const list = t.fields || []
  return expanded.value.has(t.id) ? list : list.slice(0, 8)
}

function toggleExpand(t) {
  const next = new Set(expanded.value)
  next.has(t.id) ? next.delete(t.id) : next.add(t.id)
  expanded.value = next
}

async function loadTemplates() {
  loading.value = true
  try {
    templates.value = (await listFormTemplates(false)) || []
  } catch (e) {
    templates.value = []
  } finally {
    loading.value = false
  }
}

// ====================== 快捷跳转 ======================
function goFill(t) {
  router.push({ path: '/form-fill', query: { templateCode: t.code } })
}

function goData(t) {
  router.push({ path: '/form-fill-data', query: { templateCode: t.code } })
}

// ====================== 模板操作 ======================
async function onCopy(t) {
  try {
    await copyFormTemplate(t.id)
    ElMessage.success('已复制为自定义模板')
    await loadTemplates()
  } catch (e) { /* 拦截器已提示 */ }
}

async function onDelete(t) {
  try {
    await ElMessageBox.confirm(`删除模板「${t.name}」后不可恢复，历史任务不受影响。`, '删除确认', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  try {
    await deleteFormTemplate(t.id)
    ElMessage.success('已删除')
    await loadTemplates()
  } catch (e) { /* 拦截器已提示 */ }
}

// ====================== 编辑器 ======================
const editorOpen = ref(false)
const saving = ref(false)
const form = reactive({ id: null, code: '', name: '', category: '通用', description: '', fields: [] })
const editorTitle = computed(() => (form.id ? '编辑模板' : '新建模板'))

function openEditor(t) {
  if (t) {
    form.id = t.id
    form.code = t.code
    form.name = t.name
    form.category = t.category || '通用'
    form.description = t.description || ''
    form.fields = (t.fields || []).map(newField)
  } else {
    form.id = null
    form.code = ''
    form.name = ''
    form.category = '通用'
    form.description = ''
    // 新建时第一个字段直接展开, 省去用户再点一次
    form.fields = [{ ...newField(), open: true }]
  }
  editorOpen.value = true
}

function addField() {
  if (form.fields.length >= 30) return ElMessage.warning('单表单最多 30 个字段')
  form.fields.push({ ...newField(), open: true })
}

/**
 * 调整字段顺序(上移/下移一位)。
 * <p>
 * 顺序不是装饰: 它决定填表页字段的排列、数据表格的列顺序, 以及抽取提示词里字段的先后,
 * 因此必须能在编辑态直接调, 而不是靠删掉重建。
 */
function moveField(index, delta) {
  const to = index + delta
  if (to < 0 || to >= form.fields.length) return
  const [moved] = form.fields.splice(index, 1)
  form.fields.splice(to, 0, moved)
}

/** 删除字段(仅改内存, 点保存才落库) */
function removeField(index) {
  form.fields.splice(index, 1)
}

async function saveTemplate() {
  if (!form.name.trim()) return ElMessage.warning('请填写模板名称')
  if (!form.id && !/^[a-z0-9_-]{2,64}$/.test(form.code.trim())) {
    return ElMessage.warning('模板编码不合法（小写字母/数字/下划线/中划线，2-64 位）')
  }
  if (!form.fields.length) return ElMessage.warning('至少需要一个字段')

  const keys = new Set()
  for (const f of form.fields) {
    if (!/^[a-zA-Z_][a-zA-Z0-9_]{0,39}$/.test(f.key || '')) {
      return ElMessage.warning(`字段 key 不合法：${f.key || '(空)'}（字母开头，仅字母数字下划线）`)
    }
    if (keys.has(f.key)) return ElMessage.warning(`字段 key 重复：${f.key}`)
    keys.add(f.key)
    if (!f.label?.trim()) return ElMessage.warning(`字段 ${f.key} 缺少展示名`)
    if (f.format && !isTextualType(f.type)) {
      return ElMessage.warning(`字段 ${f.key} 的格式仅适用于 string/text 类型`)
    }
    if (f.type === 'enum') {
      const opts = (f.optionsText || '').split(/[,，]/).map((s) => s.trim()).filter(Boolean)
      if (opts.length < 2) return ElMessage.warning(`枚举字段 ${f.key} 至少需要 2 个可选值`)
    }
    for (const r of f.rules || []) {
      if (r.kind === 'cross' && r.field && !form.fields.some((x) => x.key === r.field)) {
        return ElMessage.warning(`字段 ${f.key} 的跨字段约束引用了不存在的字段：${r.field}`)
      }
    }
  }

  const fields = form.fields.map((f) => ({
    key: f.key.trim(),
    label: f.label.trim(),
    type: f.type,
    // 非文本类型不带格式, 避免脏数据
    format: isTextualType(f.type) && f.format ? f.format : undefined,
    required: !!f.required,
    hint: f.hint || '',
    // 空规则与不适用于当前类型的规则直接丢弃, 后端仍会二次校验
    rules: (f.rules || [])
      .filter((r) => !isRuleEmpty(r))
      .filter((r) => !(r.kind === 'length' && !isTextualType(f.type)))
      .map(serializeRule),
    options: f.type === 'enum'
      ? (f.optionsText || '').split(/[,，]/).map((s) => s.trim()).filter(Boolean)
      : undefined
  }))

  saving.value = true
  try {
    if (form.id) {
      await updateFormTemplate(form.id, { ...form, fields })
    } else {
      await createFormTemplate({ ...form, fields })
    }
    ElMessage.success('模板已保存')
    editorOpen.value = false
    await loadTemplates()
  } catch (e) {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

// ====================== 工具 ======================
function formatTime(t) {
  if (!t) return '—'
  return String(t).replace('T', ' ').slice(0, 16)
}

/** 卡片底部短时间: 只显示月日时分, 避免长日期把操作按钮挤成两行 */
function shortTime(t) {
  if (!t) return '—'
  const s = String(t).replace('T', ' ')
  return s.length >= 16 ? s.slice(5, 16) : s
}

onMounted(loadTemplates)
</script>

<style scoped>
.ft-page { display: flex; flex-direction: column; gap: 14px; padding: 4px 2px 20px; }
.ft-head {
  display: flex; align-items: flex-end; justify-content: space-between; gap: 24px;
  padding: 20px 24px; border-radius: 14px;
  background: linear-gradient(120deg, #f6f8ff 0%, #eef2ff 55%, #f9fbff 100%);
  border: 1px solid #e6ebff;
}
.head-title { display: flex; align-items: center; gap: 8px; margin: 0; font-size: 19px; font-weight: 700; color: #1f2a44; }
.head-title .el-icon { color: var(--brand, #4f46e5); }
.head-sub { margin: 8px 0 0; max-width: 760px; font-size: 12.5px; line-height: 1.7; color: #6b7488; }
.head-stats { display: flex; gap: 8px; flex: none; }
.stat { min-width: 74px; padding: 10px 14px; border-radius: 11px; background: #fff; border: 1px solid #e9edf9; text-align: center; }
.stat-num { display: block; font-size: 17px; font-weight: 700; color: #2b3550; line-height: 1.2; }
.stat-label { display: block; margin-top: 3px; font-size: 11px; color: #98a1b3; }

.ft-card { flex: 1; padding: 14px 16px 16px; border-radius: 14px; background: #fff; border: 1px solid var(--line, #e8ecf5); }
.ft-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 14px; }
.kw-input { width: 320px; }
.toolbar-right { margin-left: auto; display: flex; gap: 8px; }
.ghost-btn, .primary-btn {
  display: inline-flex; align-items: center; gap: 5px; height: 32px; padding: 0 12px;
  border-radius: 8px; font-size: 12.5px; cursor: pointer; transition: all 0.15s;
}
.ghost-btn { border: 1px solid #e4e8f2; background: #fff; color: #4b5568; }
.ghost-btn:hover:not(:disabled) { border-color: #c3ccff; color: var(--brand, #4f46e5); }
.primary-btn {
  border: 1px solid var(--brand, #4f46e5); background: var(--brand, #4f46e5); color: #fff; font-weight: 600;
  box-shadow: 0 3px 10px rgba(79, 70, 229, 0.18);
}
.primary-btn:hover:not(:disabled) { transform: translateY(-1px); }
.primary-btn:disabled { opacity: 0.5; cursor: not-allowed; }

.tpl-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(310px, 1fr)); gap: 12px; min-height: 240px; }
.tpl-card {
  display: flex; flex-direction: column; gap: 9px; padding: 14px;
  border: 1px solid #e9edf6; border-radius: 12px; background: #fcfdff;
  transition: all 0.16s;
}
.tpl-card:hover { border-color: #c7d0ff; box-shadow: 0 5px 18px rgba(79, 70, 229, 0.07); transform: translateY(-1px); }
.tc-top { display: flex; gap: 10px; align-items: center; }
.tc-badge {
  flex: none; width: 36px; height: 36px; border-radius: 10px;
  display: flex; align-items: center; justify-content: center;
  color: #fff; font-size: 15px; font-weight: 700;
}
.cat-0 { background: linear-gradient(135deg, #f59e6b, #e2744f); }
.cat-1 { background: linear-gradient(135deg, #6fa8ff, #4f7fe5); }
.cat-2 { background: linear-gradient(135deg, #57c79a, #28a879); }
.cat-3 { background: linear-gradient(135deg, #a78bfa, #7c68e0); }
.tc-title { min-width: 0; }
.tc-name { font-size: 14px; font-weight: 700; color: #2b3550; }
.tc-tag { margin-left: 6px; padding: 1px 6px; border-radius: 4px; background: #eef2ff; color: #5b67c7; font-size: 10px; font-weight: 600; }
.tc-tag.soft { background: #f2f4f9; color: #98a1b3; }
.tc-code { margin-top: 2px; font-size: 10.5px; color: #a3a9ba; font-family: monospace; }
.tc-desc { margin: 0; font-size: 12px; line-height: 1.6; color: #6b7488; min-height: 38px; }
.tc-meta { display: flex; align-items: center; gap: 7px; font-size: 11px; color: #98a1b3; }
.tc-meta .dot { width: 3px; height: 3px; border-radius: 50%; background: #c9cede; }
.tc-fields { display: flex; flex-wrap: wrap; gap: 5px; min-height: 24px; }
.fchip {
  padding: 2px 7px; border-radius: 5px; background: #f2f5fc; border: 1px solid #e8edfa;
  font-size: 10.5px; color: #5c6780;
}
.fchip i { color: #e2604a; font-style: normal; margin-left: 2px; }
.fmore {
  padding: 2px 7px; border: 0; border-radius: 5px; background: #eef2ff;
  color: #5b67c7; font-size: 10.5px; cursor: pointer;
}
.tc-bottom {
  display: flex; flex-direction: column; align-items: stretch; gap: 8px;
  margin-top: auto; padding-top: 9px; border-top: 1px solid #f0f2f8;
}
.tc-time { font-size: 10.5px; color: #b0b6c6; font-variant-numeric: tabular-nums; }
.tc-ops { display: flex; align-items: center; gap: 5px; flex-wrap: wrap; }
.op {
  padding: 4px 10px; border: 1px solid #e4e8f5; border-radius: 6px; background: #fff;
  color: #6b7488; font-size: 11px; line-height: 1.2; white-space: nowrap;
  cursor: pointer; transition: all 0.14s;
}
.op:hover { border-color: #c3ccff; color: var(--brand, #4f46e5); background: #f7f9ff; }
.op.primary {
  background: var(--brand, #4f46e5); border-color: var(--brand, #4f46e5); color: #fff; font-weight: 600;
  box-shadow: 0 2px 6px rgba(79, 70, 229, 0.18);
}
.op.primary:hover { filter: brightness(1.06); color: #fff; }
.op.secondary { background: #f0f3ff; border-color: #dfe5ff; color: #4f46e5; font-weight: 600; }
.op.ghost { border-color: transparent; background: transparent; color: #8b93a8; }
.op.ghost:hover { border-color: #e4e8f5; background: #f7f9ff; }
.op-sep { width: 1px; height: 14px; background: #e8ecf5; margin: 0 2px; }
.op.danger { color: #d9604d; }
.op.danger:hover { border-color: #f6c7bd; color: #e2604a; background: #fff6f4; }
.tpl-empty {
  grid-column: 1 / -1; min-height: 220px; display: flex; flex-direction: column;
  align-items: center; justify-content: center; gap: 8px; color: #a3a9ba;
}
.tpl-empty .el-icon { font-size: 38px; color: #d6ddf0; }
.tpl-empty p { margin: 0; font-size: 12.5px; }
.link-btn { border: 0; background: transparent; color: var(--brand, #4f46e5); font-size: 12.5px; cursor: pointer; }
.link-btn:hover { text-decoration: underline; }

.ft-guide { padding: 14px 18px; border-radius: 12px; background: #fff; border: 1px solid var(--line, #e8ecf5); }
.guide-title { font-size: 13px; font-weight: 700; color: #2b3550; margin-bottom: 10px; }
.guide-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 8px 18px; }
.guide-grid > div { display: flex; gap: 8px; font-size: 11.5px; line-height: 1.6; }
.guide-grid b { flex: none; color: #5b67c7; }
.guide-grid span { color: #8c93a6; }

/* ---------- 编辑器 ---------- */
.editor-body { display: flex; flex-direction: column; gap: 12px; }
.ed-row { display: flex; flex-direction: column; gap: 5px; }
.ed-row.two { flex-direction: row; gap: 12px; }
.ed-row.two > div { flex: 1; display: flex; flex-direction: column; gap: 5px; }
.ed-row label { font-size: 11.5px; color: #7b83a8; font-weight: 600; }
.ed-fields-head { display: flex; align-items: center; justify-content: space-between; margin-top: 4px; font-size: 12.5px; font-weight: 600; color: #4b5568; }
.ed-fields-head b { color: var(--brand, #4f46e5); }
/* 字段区按视口高度伸展: 宽屏下能一次看到更多字段, 不必在 480px 的小窗里滚 */
.ed-fields { display: flex; flex-direction: column; gap: 8px; max-height: calc(100vh - 320px); min-height: 240px; overflow-y: auto; }
/* 表头: 列宽与下方输入框对齐, 滚动时吸顶 */
.ed-head-row {
  position: sticky;
  top: 0;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 2px 10px 7px;
  background: #fff;
  border-bottom: 1px solid #eef1f8;
  font-size: 11px;
  font-weight: 600;
  color: #7b83a8;
}
.ed-head-row span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ed-col-idx { flex: none; width: 20px; text-align: center; }
.ed-col-label { flex: 1 1 180px; min-width: 140px; }
.ed-col-type { flex: none; width: 112px; }
.ed-col-req { flex: none; width: 64px; }
.ed-col-rules { flex: 2 1 240px; }
.ed-col-op { flex: none; width: 104px; text-align: center; }

.ed-in-label { flex: 1 1 180px; min-width: 140px; }
.ed-sel-type { flex: none; width: 112px; }
.ed-sel-format { flex: none; width: 132px; }
.ed-in-key { flex: none; width: 180px; }

/* 约束标签: 折叠态回显, 不用展开也能看清字段有多严格 */
.ed-rule-tags { flex: 2 1 240px; display: flex; align-items: center; gap: 4px; overflow: hidden; }
.ed-tag {
  flex: none; height: 20px; padding: 0 7px; border-radius: 5px;
  background: #eef2ff; color: #5b67c7; font-size: 10.5px; line-height: 20px; white-space: nowrap;
}
.ed-tag.fmt { background: #eaf7f1; color: #1f9d63; }
.ed-tag.range { background: #fff4e8; color: #b0741f; }
.ed-tag.pattern { background: #f3eeff; color: #7a5cd6; }
.ed-tag.cross { background: #fdeef4; color: #b03b6b; }
.ed-tag-empty { font-size: 10.5px; color: #c3c9d8; }

/* 展开箭头旋转 */
.ed-caret { transition: transform 0.15s; }
.ed-caret.open { transform: rotate(90deg); }

@media (max-width: 900px) {
  .ed-col-label, .ed-in-label { flex: 1 1 120px; min-width: 100px; }
  .ed-sel-type, .ed-col-type { width: 96px; }
  .ed-col-req { width: 56px; }
  /* 窄屏放不下约束标签, 表头与行内一起隐藏, 保持对齐 */
  .ed-col-rules, .ed-rule-tags { display: none; }
  .ed-target { width: 130px; }
}
.ed-inline-label {
  flex: none;
  width: 26px;
  line-height: 24px;
  font-size: 10px;
  color: #b0b7c6;
  text-align: center;
}
.ed-inline-label.wide { width: 48px; }
/* 必填标记: 枚举可选值没有默认值, 空着必须能看出来 */
.ed-inline-label.req { color: #7b83a8; }
.ed-inline-label.req::after { content: '*'; color: #e2604a; margin-left: 1px; }
/* 枚举可选值: 点击展开弹窗维护, 这里只做只读回显 */
.ed-in-options { flex: none; width: 260px; }
.ed-enum-trigger {
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 24px;
  padding: 2px 24px 2px 8px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  background: #fff;
  cursor: pointer;
  position: relative;
  overflow: hidden;
  transition: border-color 0.2s;
}
.ed-enum-trigger:hover { border-color: #c7d4f0; }
.ed-enum-trigger.is-invalid { border-color: #e2604a; }
.ed-enum-chip {
  flex: none;
  max-width: 52px;
  padding: 0 6px;
  font-size: 11px;
  line-height: 18px;
  color: #2d4a8f;
  background: #eef2fb;
  border-radius: 3px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.ed-enum-more { flex: none; font-size: 11px; color: #909399; }
.ed-enum-placeholder { font-size: 12px; color: #b0b7c6; }
.ed-enum-edit {
  position: absolute;
  right: 6px;
  top: 50%;
  transform: translateY(-50%);
  font-size: 12px;
  color: #b0b7c6;
}

/* 枚举维护弹窗 */
.enum-dlg-tip { font-size: 12px; line-height: 1.6; color: #8b93a8; margin-bottom: 12px; }
.enum-dlg-rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 240px;
  overflow-y: auto;
  padding: 12px;
  background: #f8faff;
  border: 1px dashed #e3eaf7;
  border-radius: 8px;
}
.enum-dlg-row { display: flex; align-items: center; gap: 8px; }
.enum-dlg-idx {
  flex: none;
  width: 20px;
  text-align: center;
  font-size: 12px;
  color: #b0b7c6;
}
.enum-dlg-row .el-input { flex: 1; }
.enum-dlg-del { flex: none; font-size: 15px; color: #b0b7c6; cursor: pointer; }
.enum-dlg-del:hover { color: #e2604a; }
.enum-dlg-empty { font-size: 12px; color: #b0b7c6; padding: 6px 0; }
.enum-dlg-addrow {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 10px;
  padding: 6px 10px;
  border: 1px dashed #c7d4f0;
  border-radius: 6px;
  background: #fff;
  color: #2d4a8f;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s;
}
.enum-dlg-addrow:hover { border-color: #2d4a8f; background: #eef2fb; }
.enum-dlg-foot { margin-top: 10px; }
.enum-dlg-count { font-size: 12px; color: #8b93a8; }
.enum-dlg-count.err { color: #e2604a; }
.ed-field-err {
  margin-top: 6px;
  padding-left: 34px;
  font-size: 11px;
  line-height: 1.4;
  color: #e2604a;
}
.ed-field { padding: 9px 10px; border: 1px solid #edf0f7; border-radius: 9px; background: #fcfdff; }
.ed-field.open { border-color: #dfe5ff; background: #fff; box-shadow: 0 2px 10px rgba(79, 70, 229, 0.05); }
.ed-field-top { display: flex; align-items: center; gap: 8px; }
.ed-index { flex: none; width: 20px; font-size: 11px; color: #a3a9ba; font-weight: 700; }

/* 展开区: key / 格式 / 说明 / 约束, 只在需要时占用垂直空间 */
.ed-field-detail {
  display: flex; flex-direction: column; gap: 8px;
  margin-top: 9px; padding-top: 9px; border-top: 1px dashed #eef1f8;
}
.ed-detail-row { display: flex; align-items: center; gap: 8px; }
.ed-detail-row .el-input { flex: 1 1 auto; min-width: 120px; }

.ed-rules {
  display: flex; flex-direction: column; gap: 6px; padding: 8px;
  border: 1px solid #f0f2f8; border-radius: 8px; background: #fbfcff;
}
.ed-rules-head {
  display: flex; align-items: center; justify-content: space-between;
  font-size: 11.5px; font-weight: 600; color: #7b83a8;
}
.ed-rule-row {
  display: flex; align-items: center; gap: 6px; padding: 4px 6px;
  border: 1px solid #eef1f8; border-radius: 6px; background: #fff;
}
.ed-rule-kind { flex: none; width: 44px; font-size: 10.5px; color: #8c93a6; }
.ed-num { flex: none; width: 78px; }
.ed-dash { flex: none; font-size: 11px; color: #c3c9d8; }
.ed-unit { flex: none; font-size: 11px; color: #a3a9ba; }
.ed-op { flex: none; width: 62px; }
.ed-target { flex: none; width: 170px; }
.ed-regex { flex: 1 1 200px; }
.ed-msg { flex: 1 1 150px; }
.ed-rules-empty { padding: 3px 2px; font-size: 11px; line-height: 1.6; color: #b0b6c6; }

.ed-actions { display: flex; gap: 8px; justify-content: flex-end; padding-top: 10px; border-top: 1px solid #f0f2f8; }
/* 宽抽屉下保存按钮不再拉满整行 */
.ed-actions .primary-btn { min-width: 140px; }
.ed-ops { flex: none; display: inline-flex; align-items: center; gap: 1px; }
.icon-btn { border: 0; background: #fff; width: 24px; height: 24px; display: inline-flex; align-items: center; justify-content: center; border-radius: 6px; color: #98a1b3; cursor: pointer; }
.icon-btn:hover:not(:disabled) { color: var(--brand, #4f46e5); background: #f2f5ff; }
.icon-btn:disabled { opacity: 0.3; cursor: not-allowed; }
.icon-btn.danger:hover { color: #e2604a; background: #fff2ef; }

@media (max-width: 1180px) { .head-stats { display: none; } .kw-input { width: 220px; } }
@media (max-width: 860px) {
  .ft-head { flex-direction: column; align-items: flex-start; }
  .kw-input { width: 100%; }
  .toolbar-right { margin-left: 0; }
}
</style>
