import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const routes = [
  {
    path: '/auth/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录' }
  },
  // 兼容旧地址 /login
  { path: '/login', redirect: '/auth/login' },
  {
    path: '/',
    component: () => import('@/layout/Layout.vue'),
    redirect: '/home',
    children: [
      {
        path: 'home',
        name: 'home',
        component: () => import('@/views/HomeView.vue'),
        meta: { title: '首页', requiresAuth: true }
      },
      // 对话与知识相关页面
      {
        path: 'chat',
        name: 'chat',
        component: () => import('@/views/ChatView.vue'),
        meta: { title: '对话助手', requiresAuth: true }
      },
      {
        // 运维对话(独立 SRE Copilot: 只读运维对话)
        path: 'ops-assistant',
        name: 'ops-assistant',
        component: () => import('@/views/OpsAssistantView.vue'),
        meta: { title: '运维对话', parentTitle: '智能运维', requiresAuth: true }
      },
      {
        // 日志查看(真实日志文件: 关键字/级别/行数过滤)
        path: 'ops-logs',
        name: 'ops-logs',
        component: () => import('@/views/OpsLogView.vue'),
        meta: { title: '日志查看', parentTitle: '智能运维', requiresAuth: true }
      },
      {
        // 知识库管理(全宽表格: 上传/解析/删除文档)
        path: 'rag',
        name: 'rag',
        component: () => import('@/views/RagManageView.vue'),
        meta: { title: '知识库管理', parentTitle: '知识库', requiresAuth: true }
      },
      {
        // 图片资源(解析 PDF 提取的内嵌图片: rag_image 留底 + 存储对象预览)
        path: 'rag-images',
        name: 'rag-images',
        component: () => import('@/views/RagImageView.vue'),
        meta: { title: '图片资源', parentTitle: '知识库', requiresAuth: true }
      },
      {
        // 知识库问答(纯聊天界面, 依据已入库文档回答)
        path: 'rag-chat',
        name: 'rag-chat',
        component: () => import('@/views/RagChatView.vue'),
        meta: { title: '知识问答', parentTitle: '知识库', requiresAuth: true }
      },
      {
        path: 'vector',
        name: 'vector',
        component: () => import('@/views/VectorView.vue'),
        meta: { title: '向量库查询', parentTitle: '知识库', requiresAuth: true }
      },
      {
        path: 'ai-services',
        name: 'ai-services',
        component: () => import('@/views/AiServicesView.vue'),
        meta: { title: 'AI Services 指南', requiresAuth: true }
      },
      // 分类二: 智能分析
      {
        path: 'sentiment',
        name: 'sentiment',
        component: () => import('@/views/SentimentView.vue'),
        meta: { title: '情感分析', parentTitle: '智能分析', requiresAuth: true }
      },
      {
        path: 'structured',
        name: 'structured',
        component: () => import('@/views/StructuredOutputView.vue'),
        meta: { title: '结构化输出', parentTitle: '智能分析', requiresAuth: true }
      },
      {
        // 表单模板: 字段定义中心(新建/编辑/复制/删除), 管理职责与填表工作台分离
        path: 'form-template',
        name: 'form-template',
        component: () => import('@/views/FormTemplateManageView.vue'),
        meta: { title: '表单模板', parentTitle: '智能填表', requiresAuth: true }
      },
      {
        // 智能填表: 任意表单模板 + 文本/图片素材 → 结构化字段(含置信度/溯源/人工确认)
        path: 'form-fill',
        name: 'form-fill',
        component: () => import('@/views/FormFillView.vue'),
        meta: { title: '填表工作台', parentTitle: '智能填表', requiresAuth: true }
      },
      {
        // 填表数据: 已确认结果的归档查询, 表格列由所选模板字段动态生成
        path: 'form-fill-data',
        name: 'form-fill-data',
        component: () => import('@/views/FormFillDataView.vue'),
        meta: { title: '填表数据', parentTitle: '智能填表', requiresAuth: true }
      },
      {
        path: 'data-query',
        name: 'data-query',
        component: () => import('@/views/DataChatView.vue'),
        meta: { title: '问数对话', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 数据模型(元数据只读浏览 + 手动刷新)
        path: 'schema-model',
        name: 'schema-model',
        component: () => import('@/views/manage/SchemaModelView.vue'),
        meta: { title: '数据模型', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 订单数据(只读浏览)
        path: 'data-orders',
        name: 'data-orders',
        component: () => import('@/views/manage/OrderDataView.vue'),
        meta: { title: '订单数据', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 问数日志(只读审计)
        path: 'data-logs',
        name: 'data-logs',
        component: () => import('@/views/manage/QueryLogView.vue'),
        meta: { title: '问数日志', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 反馈记录(只读 + 处理动作)
        path: 'data-feedback',
        name: 'data-feedback',
        component: () => import('@/views/manage/FeedbackManageView.vue'),
        meta: { title: '反馈管理', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 业务术语(增删改查)
        path: 'term-manage',
        name: 'term-manage',
        component: () => import('@/views/manage/TermManageView.vue'),
        meta: { title: '术语管理', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // 脱敏规则(增删改查)
        path: 'mask-rule-manage',
        name: 'mask-rule-manage',
        component: () => import('@/views/manage/MaskRuleManageView.vue'),
        meta: { title: '脱敏规则', parentTitle: '智能问数', requiresAuth: true }
      },
      {
        // Few-shot 示例库(增删改查)
        path: 'fewshot-manage',
        name: 'fewshot-manage',
        component: () => import('@/views/manage/FewshotManageView.vue'),
        meta: { title: '示例库管理', parentTitle: '智能问数', requiresAuth: true }
      },
      // 分类三: 系统管理
      {
        path: 'user',
        name: 'user',
        component: () => import('@/views/UserView.vue'),
        meta: { title: '用户管理', parentTitle: '系统管理', requiresAuth: true }
      },
      {
        path: 'model-manage',
        name: 'model-manage',
        component: () => import('@/views/manage/ModelManageView.vue'),
        meta: { title: '模型管理', parentTitle: '系统管理', requiresAuth: true }
      },
      {
        path: 'llm-log',
        name: 'llm-log',
        component: () => import('@/views/ObservabilityView.vue'),
        meta: { title: 'LLM 调用日志', parentTitle: '系统管理', requiresAuth: true }
      },
      {
        path: 'api-doc',
        name: 'api-doc',
        component: () => import('@/views/ApiDocView.vue'),
        meta: { title: '接口文档', parentTitle: '系统管理', requiresAuth: true }
      },
      // 分类四: 工具与协议
      {
        // MCP 服务市场: 多服务注册/分类/连通测试/工具调试(运行时动态接入对话)
        path: 'mcp',
        name: 'mcp',
        component: () => import('@/views/McpView.vue'),
        meta: { title: 'MCP 服务', parentTitle: '工具与协议', requiresAuth: true }
      },
      {
        // 原单例调试台(yml 配置的 MCP), 保留作协议联调
        path: 'mcp/debug',
        name: 'mcp-debug',
        component: () => import('@/views/McpDebugView.vue'),
        meta: { title: 'MCP 调试台', parentTitle: '工具与协议', requiresAuth: true }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/home' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 登录守卫: 需要登录的页面未登录则跳转登录页
router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.isLogin) {
    return { path: '/auth/login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && auth.isLogin) {
    return { path: '/home' }
  }
  return true
})

// ---------------- 动态导入(chunk)失败兜底 ----------------
// 症状: 重新构建部署后, 浏览器里已打开的旧页面切菜单时仍在请求旧 hash 的 chunk(已被
// 新构建删除) → 404 → 路由组件加载失败 → 内容区静默白屏, 手动刷新才恢复。
// 方案: chunk 加载失败时自动整页刷新拿最新 index.html(记住目标路由, 刷新后直达);
// sessionStorage 标记防死循环 —— 刷新后再失败(真 404/网络断)只提示, 不再刷新。
const CHUNK_RELOAD_FLAG = 'chunk-reload-once'
const CHUNK_REDIRECT_KEY = 'chunk-reload-redirect'

router.onError((error, to) => {
  const msg = String(error?.message || '')
  const chunkFailed = /Failed to fetch dynamically imported module|Importing a module script failed|Loading CSS chunk|Loading chunk/i.test(msg)
  if (chunkFailed) {
    if (!sessionStorage.getItem(CHUNK_RELOAD_FLAG)) {
      sessionStorage.setItem(CHUNK_RELOAD_FLAG, '1')
      if (to?.fullPath) {
        sessionStorage.setItem(CHUNK_REDIRECT_KEY, to.fullPath)
      }
      window.location.reload()
      return
    }
    sessionStorage.removeItem(CHUNK_RELOAD_FLAG)
    ElMessage.error('页面资源加载失败, 请检查网络或刷新浏览器重试')
  }
  console.error('[router] 路由加载失败:', error)
})

// 刷新后成功进入页面, 清除防死循环标记
router.afterEach(() => {
  sessionStorage.removeItem(CHUNK_RELOAD_FLAG)
})

// 刷新落地后直达用户原本想去的页面(自动刷新停留在旧 URL)
const chunkRedirect = sessionStorage.getItem(CHUNK_REDIRECT_KEY)
if (chunkRedirect) {
  sessionStorage.removeItem(CHUNK_REDIRECT_KEY)
  router.replace(chunkRedirect).catch(() => {})
}

export default router
