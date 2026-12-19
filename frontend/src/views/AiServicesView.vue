<template>
  <div class="doc-page">
    <!-- ============ 顶部封面 ============ -->
    <div class="doc-hero">
      <div class="hero-glow glow-1"></div>
      <div class="hero-glow glow-2"></div>
      <div class="hero-main">
        <div class="hero-badge"><span class="dot"></span>PROJECT LEARNING DOC</div>
        <h2>企业智能体平台 · 项目学习文档</h2>
        <p>
          基于 <b>LangChain4j 1.20.0</b> + 千问大模型，覆盖对话、RAG、工具调用、护栏、MCP、Skills、
          智能运维、智能问数、智能填表等核心能力。本文档从<b>技术栈 → 模块地图 → 接口清单 → 核心装配 → 学习路线</b>，
          带你完整掌握本项目。
        </p>
        <div class="hero-meta">
          <span class="meta-chip"><el-icon><Box /></el-icon> {{ modules.length }} 个功能模块</span>
          <span class="meta-chip"><el-icon><Link /></el-icon> {{ apiGroups.length }} 组 REST 接口</span>
          <span class="meta-chip"><el-icon><Reading /></el-icon> {{ learnPath.length }} 步学习路线</span>
          <span class="meta-chip"><el-icon><Document /></el-icon> {{ configs.length }} 个 AI 配置项</span>
        </div>
      </div>
      <div class="hero-deco"><el-icon><SetUp /></el-icon></div>
    </div>

    <div class="doc-layout">
      <!-- ============ 左侧目录导航 ============ -->
      <aside class="doc-toc">
        <div class="toc-title">目录导航</div>
        <nav class="toc-nav">
          <a
            v-for="(s, i) in sections"
            :key="s.id"
            :href="'#' + s.id"
            class="toc-item"
            :class="{ active: activeSection === s.id }"
            @click.prevent="goSection(s.id)"
          >
            <span class="toc-num">{{ String(i + 1).padStart(2, '0') }}</span>
            <span class="toc-label">{{ s.title }}</span>
          </a>
        </nav>
        <div class="toc-tip">
          <el-icon><InfoFilled /></el-icon>
          <span>点击目录快速跳转章节</span>
        </div>
      </aside>

      <!-- ============ 右侧文档正文 ============ -->
      <main class="doc-content">
        <!-- 1. 项目概览 -->
        <section id="overview" class="doc-section">
          <div class="section-head">
            <span class="section-idx">01</span>
            <div>
              <h3>项目概览与技术栈</h3>
              <p>一个基于 Spring Boot + LangChain4j 的企业级 AI 智能体平台</p>
            </div>
          </div>
          <div class="concept-box">
            <p class="concept-lead">
              项目以 LangChain4j 为核心，接入千问 DashScope 大模型，配合 MySQL、Redis、Milvus、MinIO 等基础设施，
              实现了从基础对话到企业级 RAG、工具生态、数据问数、智能填表的完整能力矩阵。
            </p>
          </div>
          <div class="stack-grid">
            <div class="stack-item" v-for="g in techStack" :key="g.cat">
              <div class="stack-cat"><el-icon><component :is="g.icon" /></el-icon> {{ g.cat }}</div>
              <div class="stack-tags">
                <span class="stack-tag" v-for="t in g.items" :key="t">{{ t }}</span>
              </div>
            </div>
          </div>
        </section>

        <!-- 2. 后端功能模块地图 -->
        <section id="modules" class="doc-section">
          <div class="section-head">
            <span class="section-idx">02</span>
            <div>
              <h3>后端功能模块地图</h3>
              <p>{{ modules.length }} 个核心模块，每个模块可跳转到对应演示页面</p>
            </div>
          </div>
          <div class="module-grid">
            <div class="module-card" v-for="m in modules" :key="m.title" :style="{ '--accent': m.color }">
              <div class="module-head">
                <div class="module-icon"><el-icon><component :is="m.icon" /></el-icon></div>
                <span class="module-name">{{ m.title }}</span>
              </div>
              <div class="module-desc">{{ m.desc }}</div>
              <div class="module-path">{{ m.path }}</div>
              <el-button v-if="m.link" size="small" text type="primary" class="module-link" @click="$router.push(m.link)">
                查看演示 <el-icon><Right /></el-icon>
              </el-button>
            </div>
          </div>
        </section>

        <!-- 3. REST 接口清单 -->
        <section id="apis" class="doc-section">
          <div class="section-head">
            <span class="section-idx">03</span>
            <div>
              <h3>REST 接口地图</h3>
              <p>按业务域归类的后端接口，可在 Swagger UI 在线调试</p>
            </div>
          </div>
          <div class="api-table">
            <div class="api-group" v-for="g in apiGroups" :key="g.group">
              <div class="api-group-name">{{ g.group }}</div>
              <div class="api-base">{{ g.base }}</div>
              <div class="api-ep" v-for="ep in g.eps" :key="ep.m + ep.p">
                <span class="api-method" :class="'m-' + ep.m.toLowerCase()">{{ ep.m }}</span>
                <span class="api-path">{{ ep.p }}</span>
                <span class="api-desc">{{ ep.d }}</span>
              </div>
            </div>
          </div>
        </section>

        <!-- 4. 包结构 -->
        <section id="packages" class="doc-section">
          <div class="section-head">
            <span class="section-idx">04</span>
            <div>
              <h3>后端包结构</h3>
              <p><code>com.lion.agent</code> 下的一级包职责</p>
            </div>
          </div>
          <div class="pkg-grid">
            <div class="pkg-item" v-for="p in packages" :key="p.name">
              <code class="pkg-name">{{ p.name }}</code>
              <span class="pkg-desc">{{ p.desc }}</span>
            </div>
          </div>
        </section>

        <!-- 5. AI Services 装配核心 -->
        <section id="concept" class="doc-section">
          <div class="section-head">
            <span class="section-idx">05</span>
            <div>
              <h3>核心概念：AI Services 装配器</h3>
              <p>理解一句话调用背后的装配链路</p>
            </div>
          </div>
          <div class="concept-box">
            <p class="concept-lead">
              AI Services 让你<b>只写一个接口</b>，框架自动生成动态代理实现，把模型、记忆、RAG、工具、护栏按需装配。
              项目共 4 处 AI Service 定义：<code>AnnotatedAssistant</code>（注解式）、<code>ManualAssistant</code>（编程式）、
              <code>OpsAssistant</code>（运维）、<code>SentimentAnalyzer</code>（情感分类）。
            </p>
            <div class="concept-flow">
              <div class="flow-node" v-for="(n, i) in pipeline" :key="n.label">
                <div class="flow-icon"><el-icon><component :is="n.icon" /></el-icon></div>
                <span class="flow-label">{{ n.label }}</span>
                <span class="flow-desc">{{ n.desc }}</span>
                <el-icon v-if="i < pipeline.length - 1" class="flow-arrow"><Right /></el-icon>
              </div>
            </div>
          </div>
        </section>

        <!-- 6. 配置项速查 -->
        <section id="configs" class="doc-section">
          <div class="section-head">
            <span class="section-idx">06</span>
            <div>
              <h3>AI Services 配置项速查</h3>
              <p>全部常用配置项的作用、用法与项目实现位置</p>
            </div>
          </div>
          <div class="config-grid">
            <div class="config-card" v-for="cfg in configs" :key="cfg.name">
              <div class="config-head">
                <code class="cfg-name">{{ cfg.name }}</code>
                <el-tag v-if="cfg.required" size="small" type="danger" effect="dark">必配</el-tag>
              </div>
              <div class="config-row"><span class="cfg-k">作用</span><span class="cfg-v">{{ cfg.purpose }}</span></div>
              <div class="config-row"><span class="cfg-k">用法</span><code class="cfg-usage">{{ cfg.usage }}</code></div>
              <div class="config-row"><span class="cfg-k">位置</span>
                <span class="cfg-where">
                  {{ cfg.where }}
                  <el-button v-if="cfg.link" size="small" type="primary" link @click="$router.push(cfg.link)">查看 →</el-button>
                </span>
              </div>
            </div>
          </div>
        </section>

        <!-- 7. 使用要点 -->
        <section id="notes" class="doc-section">
          <div class="section-head">
            <span class="section-idx">07</span>
            <div>
              <h3>使用要点与避坑</h3>
              <p>配置顺序、语义差异与容易踩的坑</p>
            </div>
          </div>
          <div class="notes-list">
            <div class="note-item" v-for="(note, i) in notes" :key="note.title">
              <span class="note-num">{{ i + 1 }}</span>
              <div class="note-body">
                <div class="note-title">{{ note.title }}</div>
                <div class="note-desc">{{ note.desc }}</div>
              </div>
            </div>
          </div>
        </section>

        <!-- 8. 完整代码 -->
        <section id="code" class="doc-section">
          <div class="section-head">
            <span class="section-idx">08</span>
            <div>
              <h3>完整装配代码</h3>
              <p>ManualAssistant.java 的真实写法</p>
            </div>
          </div>
          <div class="code-card">
            <div class="code-bar">
              <span class="code-dots"><i></i><i></i><i></i></span>
              <span class="code-file">ManualAssistant.java</span>
              <el-button size="small" text @click="copyCode(rawCode, '代码')" class="code-copy">
                <el-icon><DocumentCopy /></el-icon> 复制
              </el-button>
            </div>
            <pre class="code-block"><code v-html="fullCode"></code></pre>
          </div>
        </section>

        <!-- 9. 功能开关 -->
        <section id="switches" class="doc-section">
          <div class="section-head">
            <span class="section-idx">09</span>
            <div>
              <h3>主要功能开关</h3>
              <p>application.yml 中的 lion.* 配置项</p>
            </div>
          </div>
          <div class="switch-table">
            <div class="switch-row" v-for="s in switches" :key="s.key">
              <code class="switch-key">{{ s.key }}</code>
              <span class="switch-val">{{ s.val }}</span>
              <span class="switch-desc">{{ s.desc }}</span>
            </div>
          </div>
        </section>

        <!-- 10. 学习路线 -->
        <section id="path" class="doc-section">
          <div class="section-head">
            <span class="section-idx">10</span>
            <div>
              <h3>推荐学习路线</h3>
              <p>从启动入口到核心模块，按这个顺序掌握项目</p>
            </div>
          </div>
          <div class="path-track">
            <div class="path-step" v-for="(p, i) in learnPath" :key="p.title">
              <div class="path-marker" :class="'lv-' + p.level">{{ i + 1 }}</div>
              <div class="path-box">
                <div class="path-top">
                  <span class="path-title">{{ p.title }}</span>
                  <el-tag size="small" :type="p.level === 'base' ? 'success' : p.level === 'core' ? 'primary' : 'warning'" effect="light">
                    {{ p.levelText }}
                  </el-tag>
                </div>
                <div class="path-desc">{{ p.desc }}</div>
                <el-button v-if="p.link" size="small" text type="primary" @click="$router.push(p.link)">
                  前往演示 <el-icon><Right /></el-icon>
                </el-button>
              </div>
            </div>
          </div>
        </section>

        <!-- 11. 配套设计文档 -->
        <section id="docs" class="doc-section">
          <div class="section-head">
            <span class="section-idx">11</span>
            <div>
              <h3>配套设计文档</h3>
              <p>项目内可深入阅读的设计与升级文档</p>
            </div>
          </div>
          <div class="notes-list">
            <div class="note-item" v-for="d in designDocs" :key="d.file">
              <div class="doc-file-ico"><el-icon><Document /></el-icon></div>
              <div class="note-body">
                <div class="note-title">{{ d.file }}</div>
                <div class="note-desc">{{ d.desc }}</div>
              </div>
            </div>
          </div>
        </section>
      </main>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, markRaw } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Box, Link, Reading, Document, SetUp, InfoFilled, Right, DocumentCopy,
  Coffee, ChatDotRound, DataLine, Collection, Monitor, Grid, EditPen,
  MagicStick, Connection, Cpu, Coin, Document as DocIcon, DataAnalysis,
  Setting, Search, Picture, Tools, Stamp, FolderOpened, TrendCharts, Lock
} from '@element-plus/icons-vue'

// ============ 目录 ============
const sections = [
  { id: 'overview', title: '项目概览与技术栈' },
  { id: 'modules', title: '后端功能模块地图' },
  { id: 'apis', title: 'REST 接口地图' },
  { id: 'packages', title: '后端包结构' },
  { id: 'concept', title: 'AI Services 装配核心' },
  { id: 'configs', title: 'AI 配置项速查' },
  { id: 'notes', title: '使用要点与避坑' },
  { id: 'code', title: '完整装配代码' },
  { id: 'switches', title: '主要功能开关' },
  { id: 'path', title: '推荐学习路线' },
  { id: 'docs', title: '配套设计文档' }
]
const activeSection = ref('overview')

function goSection(id) {
  const el = document.getElementById(id)
  if (el) {
    const top = el.getBoundingClientRect().top + window.scrollY - 20
    window.scrollTo({ top, behavior: 'smooth' })
  }
  activeSection.value = id
}
function onScroll() {
  let current = sections[0].id
  for (const s of sections) {
    const el = document.getElementById(s.id)
    if (el && el.getBoundingClientRect().top <= 120) current = s.id
  }
  activeSection.value = current
}
onMounted(() => window.addEventListener('scroll', onScroll, { passive: true }))
onUnmounted(() => window.removeEventListener('scroll', onScroll))

// ============ 技术栈 ============
const techStack = [
  { cat: '基础框架', icon: markRaw(Coffee), items: ['Spring Boot 3.5.13', 'Java 17/21', 'MyBatis-Plus 3.5.7', 'Lombok', 'MapStruct'] },
  { cat: 'AI 框架', icon: markRaw(Cpu), items: ['LangChain4j 1.20.0', 'langchain4j-guardrails', 'MCP 1.20.0', 'Skills'] },
  { cat: '模型接入', icon: markRaw(MagicStick), items: ['Qwen-plus', 'text-embedding-v3', 'qwen3-vl-plus', 'gte-rerank-v2', '通义万相'] },
  { cat: '存储与缓存', icon: markRaw(Coin), items: ['MySQL 8', 'Redis 7 + Redisson', 'Milvus 2.4', 'MinIO'] },
  { cat: '安全治理', icon: markRaw(Lock), items: ['Sa-Token', 'BCrypt', 'API Key AES 加密', '只读数据源'] },
  { cat: '工程能力', icon: markRaw(Tools), items: ['Resilience4j 熔断', 'Actuator 可观测', 'springdoc OpenAPI', 'JSQLParser'] }
]

// ============ 核心链路 ============
const pipeline = [
  { label: '接口方法', desc: '一句话调用', icon: markRaw(Grid) },
  { label: '记忆+检索', desc: '历史+知识注入', icon: markRaw(Document) },
  { label: '输入护栏', desc: '校验后放行', icon: markRaw(Stamp) },
  { label: '模型调用', desc: '需要则调工具', icon: markRaw(Cpu) },
  { label: '输出护栏', desc: '校验/重答', icon: markRaw(Connection) }
]

// ============ 功能模块 ============
const modules = [
  { title: '对话与会话', desc: 'SSE 流式/阻塞对话、会话管理、按首句命名、清空上下文；记忆按 chat:{userId}:{conversationId} 隔离', path: 'controller/ChatController · service/ChatService', icon: ChatDotRound, color: '#3e6cc7', link: '/chat' },
  { title: '记忆持久化', desc: '20 条窗口记忆落 MySQL，按用户/会话隔离，重启可恢复；ChatMemoryProvider 按 memoryId 供给', path: 'ai/memory/MySqlChatMemoryStore', icon: Collection, color: '#8b5cf6', link: null },
  { title: 'RAG 知识库', desc: '文档上传(单/批/ZIP)、7 种切分、结构化解析(PDF/DOCX/XLSX/PPT)、混合检索(向量+BM25→RRF→rerank)、引用来源', path: 'ai/rag/service/RagService', icon: Search, color: '#10b981', link: '/rag' },
  { title: '工具调用', desc: '注解式 @Tool 与编程式 ToolSpecification+ToolExecutor 双方案，集成 Resilience4j 熔断降级', path: 'ai/tools/programmatic/ProgrammaticToolsFactory', icon: Tools, color: '#0ea5e9', link: '/chat' },
  { title: '护栏 Guardrails', desc: '输入护栏链式短路(B→A→Logging)，输出护栏可触发 reprompt 重答，maxRetries 控制次数', path: 'ai/guardrail/GuardrailA.java 等', icon: Stamp, color: '#f59e0b', link: '/chat' },
  { title: 'MCP 工具协议', desc: '静态 stdio/http 客户端 + 页面化动态 MCP 服务市场，每轮现读 DB，双级健康巡检与自愈重连', path: 'mcp/registry/DynamicMcpToolProvider', icon: Connection, color: '#ef4444', link: '/mcp' },
  { title: 'Skills 技能', desc: 'Markdown 技能文档当动态工具源，按需注入上下文，与 MCP 工具合并注册', path: 'ai/skills/SkillsFactory', icon: DocIcon, color: '#6366f1', link: '/mcp' },
  { title: '结构化输出', desc: 'JSON Schema / JSON Mode / Prompt 三策略，自动降级，接口返回 POJO', path: 'ai/structured/StructuredOutputService', icon: DataAnalysis, color: '#ec4899', link: '/structured' },
  { title: '文本分类', desc: 'LLM 枚举分类 + Embedding 向量分类双引擎，支持反馈/社交/客服场景', path: 'ai/classification/SentimentAnalyzer', icon: MagicStick, color: '#14b8a6', link: '/sentiment' },
  { title: '智能运维', desc: 'OSHI 真实指标、服务健康探测、日志读取、只读命令白名单、SSE 运维问答', path: 'ops/assistant/OpsAssistant', icon: Monitor, color: '#64748b', link: '/ops-assistant' },
  { title: '智能问数 Text2SQL', desc: '自然语言→SQL→只读执行→图表推断；Schema 多路召回、Few-shot、六层安全(AST 白名单/脱敏/EXPLAIN/限流)', path: 'text2sql/service/impl/DataQueryServiceImpl', icon: DataLine, color: '#0ea5e9', link: '/data-query' },
  { title: '智能填表', desc: '模板管理、字段规则、AI 抽取字段、图片识表、规则校验、确认/取消任务', path: 'formfill/service/FormFillService', icon: EditPen, color: '#f59e0b', link: '/form-template' },
  { title: 'VLM 图片', desc: 'RAG 解析抽图→千问 VL 生成中文描述入向量库参与检索；文生图走通义万相', path: 'ai/rag/service/RagImageCaptioner', icon: Picture, color: '#8b5cf6', link: '/rag-images' },
  { title: '向量库 Milvus', desc: '集合/片段浏览、连接诊断、向量巡检，语义检索底座', path: 'ai/rag/config/RagVectorStoreConfig', icon: Coin, color: '#3e6cc7', link: '/vector' },
  { title: '全链路可观测', desc: 'ChatModelListener 记录 request/response/token/耗时异步落库，按 bizId 还原调用链', path: 'ai/observability/LoggingChatModelListener', icon: TrendCharts, color: '#10b981', link: '/llm-log' },
  { title: '模型配置治理', desc: 'Chat/Embedding/图像/VL/rerank 配置页面化，API Key AES 加密脱敏回显，Sa-Token 权限', path: 'model/ModelRegistry', icon: Setting, color: '#64748b', link: '/model-manage' }
]

// ============ REST 接口 ============
const apiGroups = [
  { group: '认证与用户', base: '/api/auth · /api/user', eps: [
    { m: 'POST', p: '/auth/register · /auth/login · /auth/logout', d: '注册/登录/登出' },
    { m: 'GET', p: '/auth/info', d: '当前用户信息' },
    { m: 'CRUD', p: '/user/page · /user/{id}/status · /user/{id}/password', d: '用户管理' }
  ]},
  { group: '对话与日志', base: '/api/chat · /api/log/llm', eps: [
    { m: 'POST', p: '/chat/send · /chat/clear', d: '发送/清空上下文' },
    { m: 'GET', p: '/chat/stream', d: 'SSE 流式对话' },
    { m: 'GET', p: '/chat/conversations · /chat/messages', d: '会话与消息' },
    { m: 'GET', p: '/log/llm/page · /trace/{bizId} · /stats', d: 'LLM 调用审计' }
  ]},
  { group: 'RAG 知识库', base: '/api/rag-* · /api/vector', eps: [
    { m: 'POST', p: '/rag-documents/upload · /upload-batch · /upload-archive', d: '文档上传' },
    { m: 'GET', p: '/rag-collections · /rag-documents · /rag-chat', d: '集合/文档/问答' },
    { m: 'GET', p: '/vector/collections · /collection-info · /segments', d: '向量库浏览' }
  ]},
  { group: 'AI 能力', base: '/api/mcp · /api/structured · /api/sentiment', eps: [
    { m: 'GET', p: '/mcp/info · /mcp/tools · /mcp/chat/stream', d: 'MCP 工具与对话' },
    { m: 'POST', p: '/structured/extract · /auto · /compare', d: '结构化输出' },
    { m: 'GET', p: '/sentiment/classify · /scenarios', d: '情感分类' }
  ]},
  { group: '业务智能', base: '/api/ops · /api/text2sql · /api/form-fill', eps: [
    { m: 'GET', p: '/ops/services · /metrics · /logs · /ask · /stream', d: '智能运维' },
    { m: 'GET', p: '/text2sql/stream · /query · /schema/tables', d: '智能问数' },
    { m: 'CRUD', p: '/form-fill/templates · /extract · /tasks', d: '智能填表' }
  ]},
  { group: '系统治理', base: '/api/mcp-services · /api/model-configs', eps: [
    { m: 'CRUD', p: '/mcp-services · /mcp-services/{id}/toggle · /test', d: 'MCP 服务市场' },
    { m: 'CRUD', p: '/model-configs · /{id}/enabled · /test', d: '模型配置' }
  ]}
]

// ============ 包结构 ============
const packages = [
  { name: 'ai', desc: 'LangChain4j 核心能力：assistant / rag / tools / guardrail / mcp / skills / structured / classification / memory / observability / formfill' },
  { name: 'controller', desc: '通用 REST 接口(test/ 下为测试接口)：Auth / Chat / Conversation / Mcp / StructuredOutput / Sentiment / LlmLog' },
  { name: 'ops', desc: '智能运维：OpsAssistant、OpsTools、指标/健康/日志/命令 Service' },
  { name: 'text2sql', desc: '智能问数：pipeline / manage / service / config，含 SQL 安全与反馈运营' },
  { name: 'formfill', desc: '智能填表业务域：controller / service / entity / mapper / support' },
  { name: 'mcp', desc: 'MCP 服务市场(DB 配置化)：registry / patrol / service / entity' },
  { name: 'model', desc: '模型配置治理：ModelRegistry、ModelKeyCipher(AES)、配置 CRUD' },
  { name: 'config', desc: '基础设施：Sa-Token / Redisson / MyBatis-Plus / OpenAPI / SPA / .env 加载' },
  { name: 'service', desc: '通用业务：AuthService / ChatService / ConversationService / UserService' },
  { name: 'common', desc: '通用支撑：R / PageResult / converter / exception / util' },
  { name: 'pojo / mapper', desc: '全局 DTO/Entity/VO 与根级业务 Mapper' }
]

// ============ 配置项总表 ============
const configs = [
  { name: '.chatModel(model)', purpose: '阻塞式对话模型，接口方法返回 String / POJO 时走它', usage: '.chatModel(chatModel)', where: 'assistant/ManualAssistant.java', link: '/chat', required: true },
  { name: '.streamingChatModel(model)', purpose: '流式模型，接口方法返回 TokenStream 时走它，前端打字机效果', usage: '.streamingChatModel(streamingChatModel)', where: 'assistant/ManualAssistant.java', link: '/chat', required: false },
  { name: '.chatMemoryProvider(p)', purpose: '按 @MemoryId(登录用户)隔离的多轮记忆，每人一份独立上下文', usage: '.chatMemoryProvider(chatMemoryProvider)', where: 'memory/UserChatMemoryProvider.java', link: '/chat', required: false },
  { name: '.chatMemory(memory)', purpose: '单例记忆，所有用户共享(仅演示用，生产用 Provider)', usage: '.chatMemory(MessageWindowChatMemory.withMaxMessages(10))', where: '—', link: null, required: false },
  { name: '.contentRetriever(r)', purpose: 'RAG 检索增强：每轮对话前用输入去向量库检索片段，注入 prompt', usage: '.contentRetriever(contentRetriever)', where: 'rag/config/RagConfig.java', link: '/rag', required: false },
  { name: '.tools(...)', purpose: '静态工具：启动时固定注册，@Tool 注解扫描或 spec → executor 编程式', usage: '.tools(tools)', where: 'tools/programmatic/ProgrammaticToolsFactory.java', link: '/chat', required: false },
  { name: '.toolProvider(p)', purpose: '动态工具：每次请求时再决定给模型哪些工具', usage: '.toolProvider(skills.toolProvider())', where: 'skills/SkillsFactory.java', link: '/mcp', required: false },
  { name: '.toolProviders(a, b)', purpose: '变参版本，合并多个动态工具供给者，取并集', usage: 'builder.toolProviders(skills.toolProvider(), mcpToolProvider)', where: 'assistant/ManualAssistant.java', link: '/mcp', required: false },
  { name: '.inputGuardrails(...)', purpose: '输入护栏：用户输入 → 模型前校验，按声明顺序串行，fatal 短路', usage: '.inputGuardrails(new GuardrailA(), new LoggingInputGuardrail())', where: 'guardrail/GuardrailA.java 等', link: '/chat', required: false },
  { name: '.outputGuardrails(...)', purpose: '输出护栏：模型输出 → 返回前校验，失败可 reprompt 重答', usage: '.outputGuardrails(new LoggingOutputGuardrail())', where: 'guardrail/LoggingOutputGuardrail.java', link: '/chat', required: false },
  { name: '.outputGuardrailsConfig(c)', purpose: '输出护栏重答次数：maxRetries(N) = 总共 N 次尝试', usage: '.outputGuardrailsConfig(OutputGuardrailsConfig.builder().maxRetries(2).build())', where: 'assistant/ManualAssistant.java', link: '/chat', required: false },
  { name: '.build()', purpose: '生成接口的动态代理，即最终可注入使用的 AI Service', usage: 'ProgrammaticAssistant assistant = builder.build();', where: 'assistant/ManualAssistant.java', link: null, required: true }
]

// ============ 使用要点 ============
const notes = [
  { title: '模型至少配一个', desc: 'chatModel 与 streamingChatModel 至少开一个，否则调用接口时报错；双开时同一接口同时支持阻塞与流式方法。' },
  { title: '记忆 vs 记忆 Provider', desc: 'chatMemory 是单例(所有人共享，演示用)；chatMemoryProvider 按 memoryId 隔离，生产标配。项目按登录用户隔离，底层 MySQL 持久化，重启不丢。' },
  { title: '静态工具 vs 动态工具', desc: 'tools() 启动时固定；ToolProvider 每次请求动态供给。模型看到的是两者合集。项目：编程式静态工具 + Skills/MCP 两套动态工具合并。' },
  { title: '护栏顺序即执行顺序', desc: 'inputGuardrails 按声明顺序串行执行(项目中故意 B 在 A 前，演示这一点)；前面返回 fatal 直接短路，后面的不再执行。' },
  { title: 'maxRetries 语义', desc: 'maxRetries(2) = 总共 2 次尝试(即失败后自动重答 1 次)，第 2 次仍失败抛异常给调用方。注意是「总共 N 次」不是「重试 N 次」。' },
  { title: '注解式等价方案', desc: 'Spring Boot 项目可用注解式：@AiService 标接口 + @InputGuardrails / @OutputGuardrails 标护栏，免写 builder(见 AnnotatedAssistant.java)。' },
  { title: '一轮请求的执行顺序', desc: '组装记忆历史 → RAG 检索增强 → 输入护栏(调用 LLM 前最后一步，能看到 RAG 增强后的消息，fatal 则不调 LLM) → 模型调用(需工具则执行后回填再调) → 输出护栏(所有操作之后执行，可 retry/reprompt) → 返回。关键：输入护栏在 RAG 之后，不是之前。' }
]

// ============ 功能开关 ============
const switches = [
  { key: 'langchain4j.milvus.enabled', val: 'true', desc: 'Milvus 向量库自动装配总开关' },
  { key: 'lion.rag.vlm.enabled', val: '${RAG_VLM_ENABLED:true}', desc: 'VLM 看图说话总开关(false 时只留底不检索)' },
  { key: 'lion.rag.storage-type', val: '${RAG_STORAGE_TYPE:minio}', desc: '原始文件存储 local / minio' },
  { key: 'lion.mcp.enabled', val: 'true', desc: 'MCP 总闸，false 时整体短路降级到只用 Skills' },
  { key: 'lion.mcp.transport', val: 'stdio / http', desc: '两种传输互斥装配' },
  { key: 'lion.mcp.patrol.enabled', val: 'true', desc: '双级健康巡检总开关' },
  { key: 'lion.text2sql.enabled', val: 'true', desc: '问数总开关，false 时接口返回 503' },
  { key: 'lion.rag.ingest-on-startup', val: 'false', desc: '启动时是否把 docs 目录追加灌库' }
]

// ============ 学习路径 ============
const learnPath = [
  { title: '启动入口 LionAgentApplication', desc: '看 @SpringBootApplication、@EnableScheduling、.env 加载与 JDK HttpClient 指定，理解项目如何启动。', level: 'base', levelText: '入门', link: null },
  { title: '两种 AiService 装配', desc: '对照 AnnotatedAssistant(注解式) 与 ManualAssistant(编程式)，理解配置项的两种写法。', level: 'base', levelText: '入门', link: '/chat' },
  { title: '走通对话链路', desc: '沿 ChatController → ChatService → ChatServiceImpl → MySqlChatMemoryStore，掌握对话与记忆持久化。', level: 'base', levelText: '入门', link: '/chat' },
  { title: 'RAG 知识库', desc: '按 parse → splitter → storage → search → rerank 顺序，理解文档入库与检索增强全链路。', level: 'core', levelText: '核心', link: '/rag' },
  { title: '工具与护栏', desc: '掌握 @Tool/编程式工具、MCP/Skills 动态工具，以及输入输出护栏的执行顺序与短路。', level: 'core', levelText: '核心', link: '/chat' },
  { title: '智能问数 Text2SQL', desc: '读 docs/text2sql-design.md，重点理解 Pipeline、SchemaLinking、SqlGuard 六层安全。', level: 'core', levelText: '核心', link: '/data-query' },
  { title: '业务扩展模块', desc: '按需学习智能填表、情感分类、结构化输出、VLM 图片、可观测审计等模块。', level: 'advance', levelText: '进阶', link: '/form-template' }
]

// ============ 设计文档 ============
const designDocs = [
  { file: 'README.md', desc: '项目总览：核心功能、亮点、技术栈、MCP 服务治理实战、快速启动、环境变量表、FAQ' },
  { file: 'docs/text2sql-design.md', desc: '智能问数 Agent 设计实现(56KB)：架构、表设计、SchemaLinking/SQL 生成/SqlGuard/执行/可视化、SSE 协议、安全限流' },
  { file: 'docs/rag-roadmap.md', desc: 'RAG 现状梳理与企业级差距清单：已具备能力、P0/P1/P2 差距、迭代路线、技术债' },
  { file: 'docs/langchain4j-1.x-upgrade-log.md', desc: 'LangChain4j 0.36.2→1.20.0 升级记录与代码修改点(P1~P14)、API 兼容表、验证与风险' },
  { file: 'docs/sql/init.sql', desc: '建库建表、默认账号、巡检字段增量 ALTER(49KB)' },
  { file: 'resources/skills/git-commit-writer/SKILL.md', desc: 'Skills 示例：Git 提交信息生成技能定义(含 references/scripts/assets)' }
]

// ============ 完整代码 ============
const rawCode = `AiServices<ProgrammaticAssistant> builder = AiServices.builder(ProgrammaticAssistant.class)
        .chatModel(chatModel)                    // 阻塞对话用
        .streamingChatModel(streamingChatModel)  // chatStream 用
        .chatMemoryProvider(chatMemoryProvider)  // 按 memoryId(登录用户)隔离多轮上下文
        .contentRetriever(contentRetriever)      // RAG 检索增强
        .tools(tools)                            // 编程式注册工具: spec -> executor
        // 输入护栏(按声明顺序串行执行: B → A → Logging; 前面 fatal 会短路后面)
        .inputGuardrails(new GuardrailB(), new GuardrailA(), new LoggingInputGuardrail())
        // 输出护栏(工具调用完成后, reprompt/fatal 由 LoggingOutputGuardrail.validate() 决定)
        .outputGuardrails(new LoggingOutputGuardrail())
        // 失败时最多自动重答 1 次 (maxRetries=2 = 总共 2 次尝试)
        .outputGuardrailsConfig(OutputGuardrailsConfig.builder().maxRetries(2).build());

// 合并 Skills + MCP 两个动态 ToolProvider(取并集)
// MCP 子进程关停(lion.mcp.enabled=false)时 mcpToolProvider 为 null, 此时只挂 Skills
if (mcpToolProvider != null) {
    builder.toolProviders(skills.toolProvider(), mcpToolProvider);
} else {
    builder.toolProvider(skills.toolProvider());
}

this.assistant = builder.build();`

const highlight = (line) => {
  const commentIdx = line.indexOf('//')
  const code = commentIdx >= 0 ? line.slice(0, commentIdx) : line
  const comment = commentIdx >= 0 ? line.slice(commentIdx) : ''
  const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  let html = esc(code)
    .replace(/"[^"]*"/g, (m) => `<span class="tok-str">${m}</span>`)
    .replace(/\.(\w+)\(/g, '.<span class="tok-m">$1</span>(')
  if (comment) html += `<span class="tok-c">${esc(comment)}</span>`
  return html
}
const fullCode = rawCode.split('\n').map(highlight).join('\n')

async function copyCode(text, label) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(label + '已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选择')
  }
}
</script>

<style scoped>
.doc-page { max-width: 1400px; margin: 0 auto; }

/* ============ 封面 ============ */
.doc-hero {
  position: relative; overflow: hidden; border-radius: 14px;
  padding: 30px 34px; color: #fff;
  background: linear-gradient(120deg, #1e3a73 0%, #2d4a8f 45%, #4a7ad6 100%);
  box-shadow: 0 8px 28px rgba(45,74,143,0.22);
}
.hero-glow { position: absolute; border-radius: 50%; pointer-events: none; }
.glow-1 { width: 320px; height: 320px; right: -60px; top: -140px; background: radial-gradient(circle, rgba(255,255,255,0.16), transparent 68%); }
.glow-2 { width: 220px; height: 220px; right: 180px; bottom: -150px; background: radial-gradient(circle, rgba(120,180,255,0.18), transparent 70%); }
.hero-main { position: relative; z-index: 1; max-width: 860px; }
.hero-badge { display: inline-flex; align-items: center; gap: 7px; padding: 4px 11px; margin-bottom: 14px; border: 1px solid rgba(255,255,255,0.28); border-radius: 20px; background: rgba(255,255,255,0.08); font-size: 10px; font-weight: 700; letter-spacing: 1.1px; color: #dce8ff; }
.hero-badge .dot { width: 6px; height: 6px; border-radius: 50%; background: #7ee0a8; box-shadow: 0 0 0 3px rgba(126,224,168,0.2); }
.doc-hero h2 { margin: 0 0 10px; font-size: 26px; font-weight: 700; letter-spacing: 0.5px; }
.doc-hero p { margin: 0; line-height: 1.8; color: #dbe6f8; font-size: 13.5px; }
.hero-meta { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 18px; }
.meta-chip { display: inline-flex; align-items: center; gap: 5px; padding: 5px 12px; border-radius: 16px; background: rgba(255,255,255,0.12); font-size: 11.5px; color: #eaf1ff; }
.hero-deco { position: absolute; right: 44px; top: 50%; transform: translateY(-50%); font-size: 130px; color: rgba(255,255,255,0.07); z-index: 0; }

/* ============ 布局 ============ */
.doc-layout { display: flex; gap: 20px; margin-top: 20px; align-items: flex-start; }
.doc-toc { position: sticky; top: 12px; flex: 0 0 210px; background: #fff; border: 1px solid #e8ecf3; border-radius: 12px; padding: 16px 12px; }
.toc-title { font-size: 13px; font-weight: 700; color: #1f2d47; padding: 0 8px 12px; border-bottom: 1px solid #f0f2f6; margin-bottom: 8px; }
.toc-nav { display: flex; flex-direction: column; gap: 2px; }
.toc-item { display: flex; align-items: center; gap: 9px; padding: 8px 10px; border-radius: 8px; cursor: pointer; text-decoration: none; transition: background 0.15s; }
.toc-item:hover { background: #f4f7fd; }
.toc-item.active { background: #eaf0fc; }
.toc-num { font-family: Consolas, monospace; font-size: 11px; color: #aeb8c8; }
.toc-item.active .toc-num { color: #3e6cc7; }
.toc-label { font-size: 12px; color: #5a6577; }
.toc-item.active .toc-label { color: #2d4a8f; font-weight: 600; }
.toc-tip { display: flex; align-items: flex-start; gap: 5px; margin-top: 14px; padding: 10px; border-radius: 8px; background: #f7f9fc; font-size: 11px; color: #9aa4b5; line-height: 1.5; }
.toc-tip .el-icon { flex: none; margin-top: 1px; color: #7d9fd8; }

.doc-content { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 18px; }
.doc-section { background: #fff; border: 1px solid #e8ecf3; border-radius: 12px; padding: 22px 24px; scroll-margin-top: 16px; }
.section-head { display: flex; align-items: center; gap: 13px; margin-bottom: 20px; padding-bottom: 16px; border-bottom: 1px solid #eef0f4; }
.section-idx { font-family: Consolas, monospace; font-size: 26px; font-weight: 700; color: #dbe3f2; line-height: 1; }
.section-head h3 { margin: 0 0 3px; font-size: 16px; font-weight: 700; color: #1f2d47; }
.section-head p { margin: 0; font-size: 12px; color: #9aa4b5; }
.section-head code { font-size: 12px; color: #3e6cc7; }

/* ============ 技术栈 ============ */
.concept-box { margin-bottom: 18px; }
.concept-lead { margin: 0 0 20px; font-size: 13.5px; line-height: 1.8; color: #5a6577; }
.concept-lead b { color: #2d4a8f; }
.concept-lead code { font-size: 12px; color: #c0392b; background: #f6f8fa; padding: 1px 5px; border-radius: 3px; }
.stack-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 12px; }
.stack-item { border: 1px solid #eef1f7; border-radius: 10px; padding: 13px 14px; background: #fbfcfe; }
.stack-cat { display: flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 700; color: #2b3a52; margin-bottom: 9px; }
.stack-cat .el-icon { color: #3e6cc7; }
.stack-tags { display: flex; flex-wrap: wrap; gap: 6px; }
.stack-tag { font-size: 11px; color: #5a6577; background: #eef3fd; padding: 3px 9px; border-radius: 12px; }

/* ============ 核心链路 ============ */
.concept-flow { display: flex; align-items: stretch; gap: 0; flex-wrap: wrap; }
.flow-node { position: relative; flex: 1; min-width: 110px; display: flex; flex-direction: column; align-items: center; text-align: center; padding: 14px 8px; background: #f7f9fd; border: 1px solid #eef1f7; border-radius: 10px; margin-right: 18px; }
.flow-node:last-child { margin-right: 0; }
.flow-icon { width: 38px; height: 38px; display: flex; align-items: center; justify-content: center; border-radius: 10px; font-size: 19px; color: #fff; background: linear-gradient(135deg, #6a8ee8, #2d4a8f); margin-bottom: 9px; }
.flow-label { font-size: 12.5px; font-weight: 600; color: #2b3a52; margin-bottom: 3px; }
.flow-desc { font-size: 11px; color: #9aa4b5; line-height: 1.4; }
.flow-arrow { position: absolute; right: -16px; top: 50%; transform: translateY(-50%); font-size: 15px; color: #b9c6dd; }

/* ============ 功能模块 ============ */
.module-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 12px; }
.module-card { position: relative; border: 1px solid #e8ecf3; border-radius: 10px; padding: 14px 15px; overflow: hidden; transition: box-shadow 0.15s, border-color 0.15s; }
.module-card:hover { box-shadow: 0 6px 18px rgba(30,50,90,0.08); border-color: color-mix(in srgb, var(--accent) 40%, #e8ecf3); }
.module-card::before { content: ''; position: absolute; left: 0; top: 0; bottom: 0; width: 3px; background: var(--accent); }
.module-head { display: flex; align-items: center; gap: 9px; margin-bottom: 9px; }
.module-icon { width: 32px; height: 32px; display: flex; align-items: center; justify-content: center; border-radius: 9px; font-size: 17px; color: var(--accent); background: color-mix(in srgb, var(--accent) 12%, #fff); }
.module-name { font-size: 13.5px; font-weight: 700; color: #2b3a52; }
.module-desc { font-size: 12px; color: #6b7585; line-height: 1.65; margin-bottom: 8px; }
.module-path { font-family: Consolas, monospace; font-size: 10.5px; color: #9aa4b5; word-break: break-all; }
.module-link { margin-top: 6px; padding: 0; height: auto; }

/* ============ 接口地图 ============ */
.api-table { display: flex; flex-direction: column; gap: 12px; }
.api-group { border: 1px solid #eef1f7; border-radius: 10px; overflow: hidden; }
.api-group-name { font-size: 12.5px; font-weight: 700; color: #2b3a52; padding: 10px 14px; background: #f7f9fd; border-bottom: 1px solid #eef1f7; }
.api-base { font-family: Consolas, monospace; font-size: 11px; color: #3e6cc7; padding: 7px 14px; background: #fbfcfe; border-bottom: 1px dashed #eef1f7; }
.api-ep { display: flex; align-items: center; gap: 10px; padding: 7px 14px; border-bottom: 1px solid #f4f6f9; font-size: 12px; }
.api-ep:last-child { border-bottom: none; }
.api-method { flex: none; font-family: Consolas, monospace; font-size: 10px; font-weight: 700; padding: 2px 6px; border-radius: 4px; min-width: 42px; text-align: center; }
.m-get { background: #e8f5e9; color: #2e7d32; }
.m-post { background: #e3f2fd; color: #1565c0; }
.m-crud { background: #f3e5f5; color: #7b1fa2; }
.api-path { font-family: Consolas, monospace; color: #405068; flex: 1; }
.api-desc { color: #9aa4b5; font-size: 11px; }

/* ============ 包结构 ============ */
.pkg-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 10px; }
.pkg-item { display: flex; flex-direction: column; gap: 5px; padding: 11px 13px; border: 1px solid #eef1f7; border-radius: 9px; background: #fbfcfe; }
.pkg-name { font-family: Consolas, monospace; font-size: 12.5px; font-weight: 700; color: #2d4a8f; }
.pkg-desc { font-size: 11.5px; color: #6b7585; line-height: 1.6; }

/* ============ 配置项卡片 ============ */
.config-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(360px, 1fr)); gap: 12px; }
.config-card { border: 1px solid #e8ecf3; border-radius: 10px; padding: 14px 15px; transition: box-shadow 0.15s, border-color 0.15s; }
.config-card:hover { box-shadow: 0 6px 18px rgba(30,50,90,0.08); border-color: #c9d6ef; }
.config-head { display: flex; align-items: center; gap: 8px; margin-bottom: 11px; flex-wrap: wrap; }
.cfg-name { font-family: Consolas, Monaco, monospace; font-size: 12.5px; font-weight: 700; color: #2d4a8f; background: #eef3fd; padding: 3px 9px; border-radius: 5px; }
.config-row { display: flex; align-items: flex-start; gap: 8px; margin-top: 7px; font-size: 12.5px; }
.cfg-k { flex: none; width: 30px; color: #a6afbd; font-size: 11.5px; padding-top: 1px; }
.cfg-v { color: #5a6577; line-height: 1.6; }
.cfg-usage { font-family: Consolas, Monaco, monospace; font-size: 11.5px; color: #c0392b; background: #f6f8fa; padding: 2px 7px; border-radius: 4px; word-break: break-all; line-height: 1.5; }
.cfg-where { color: #909399; font-size: 11.5px; line-height: 1.5; }

/* ============ 使用要点 ============ */
.notes-list { display: flex; flex-direction: column; gap: 10px; }
.note-item { display: flex; gap: 12px; padding: 12px 14px; border-radius: 9px; background: #f7f9fd; border: 1px solid #eef1f7; }
.note-num { flex: none; width: 24px; height: 24px; display: flex; align-items: center; justify-content: center; border-radius: 7px; background: #eaf0fc; color: #3e6cc7; font-size: 12px; font-weight: 700; }
.note-body { flex: 1; min-width: 0; }
.note-title { font-size: 13px; font-weight: 600; color: #2b3a52; margin-bottom: 4px; }
.note-desc { font-size: 12.5px; line-height: 1.7; color: #6b7585; }
.doc-file-ico { flex: none; font-size: 20px; color: #3e6cc7; }

/* ============ 代码 ============ */
.code-card { border-radius: 10px; overflow: hidden; background: #1e2533; }
.code-bar { display: flex; align-items: center; gap: 12px; padding: 10px 14px; background: #171d29; border-bottom: 1px solid #2b3444; }
.code-dots { display: flex; gap: 6px; }
.code-dots i { width: 10px; height: 10px; border-radius: 50%; background: #3d4759; }
.code-dots i:first-child { background: #e06c75; }
.code-dots i:nth-child(2) { background: #e5c07b; }
.code-dots i:last-child { background: #98c379; }
.code-file { font-family: Consolas, monospace; font-size: 12px; color: #8b98ab; }
.code-copy { margin-left: auto; color: #9fb0c8 !important; }
.code-block { margin: 0; padding: 18px; overflow-x: auto; font-family: Consolas, Monaco, monospace; font-size: 12.5px; line-height: 1.75; color: #d8dee9; white-space: pre; }
:deep(.tok-c) { color: #7d8aa0; font-style: italic; }
:deep(.tok-m) { color: #8fc7ff; }
:deep(.tok-str) { color: #c3e88d; }

/* ============ 功能开关 ============ */
.switch-table { display: flex; flex-direction: column; gap: 0; border: 1px solid #eef1f7; border-radius: 10px; overflow: hidden; }
.switch-row { display: flex; align-items: center; gap: 12px; padding: 10px 14px; border-bottom: 1px solid #f4f6f9; font-size: 12px; }
.switch-row:last-child { border-bottom: none; }
.switch-key { flex: none; width: 260px; font-family: Consolas, monospace; font-size: 11.5px; color: #c0392b; }
.switch-val { flex: none; width: 180px; font-family: Consolas, monospace; font-size: 11px; color: #2e7d32; }
.switch-desc { color: #6b7585; }

/* ============ 学习路径 ============ */
.path-track { display: flex; flex-direction: column; gap: 0; }
.path-step { display: flex; gap: 14px; position: relative; padding-bottom: 18px; }
.path-step:last-child { padding-bottom: 0; }
.path-step::before { content: ''; position: absolute; left: 13px; top: 30px; bottom: -4px; width: 2px; background: #e2e8f3; }
.path-step:last-child::before { display: none; }
.path-marker { flex: none; width: 28px; height: 28px; border-radius: 50%; display: flex; align-items: center; justify-content: center; color: #fff; font-size: 12px; font-weight: 700; z-index: 1; box-shadow: 0 0 0 4px #fff; }
.path-marker.lv-base { background: linear-gradient(135deg, #52c41a, #389e0d); }
.path-marker.lv-core { background: linear-gradient(135deg, #6a8ee8, #2d4a8f); }
.path-marker.lv-advance { background: linear-gradient(135deg, #f0a35e, #d9862b); }
.path-box { flex: 1; background: #f7f9fd; border: 1px solid #eef1f7; border-radius: 10px; padding: 12px 14px; }
.path-top { display: flex; align-items: center; gap: 10px; margin-bottom: 5px; }
.path-title { font-size: 13.5px; font-weight: 600; color: #2b3a52; }
.path-desc { font-size: 12.5px; line-height: 1.6; color: #6b7585; margin-bottom: 6px; }

@media (max-width: 1100px) {
  .doc-toc { display: none; }
  .flow-node { min-width: 45%; margin-bottom: 10px; }
  .flow-arrow { display: none; }
  .switch-key, .switch-val { width: auto; }
}
</style>
