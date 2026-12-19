<template>
  <div class="home-page">
    <!-- 顶部简介 -->
    <div class="home-hero">
      <div class="hero-glow glow-1"></div>
      <div class="hero-glow glow-2"></div>
      <div class="hero-main">
        <div class="hero-badge"><span class="hero-badge-dot"></span>ENTERPRISE AI PLATFORM</div>
        <h2>LangChain4j 知识总览</h2>
        <p>
          企业智能体平台基于 LangChain4j 1.20.0 + 千问大模型，覆盖以下核心能力，点击卡片可跳转对应演示页面。
        </p>
        <div class="hero-stats">
          <div class="hero-stat"><strong>{{ items.length }}</strong><span>核心能力</span></div>
          <div class="hero-stat"><strong>1.20.0</strong><span>LangChain4j</span></div>
          <div class="hero-stat"><strong>Qwen</strong><span>大模型</span></div>
        </div>
      </div>
      <div class="hero-deco">
        <el-icon><MagicStick /></el-icon>
      </div>
    </div>

    <!-- 知识点卡片网格 -->
    <div class="section-head">
      <div class="section-title">
        <span class="section-bar"></span>
        核心知识点
        <span class="section-count">{{ items.length }}</span>
      </div>
      <div class="section-sub">点击任意卡片查看对应的功能演示</div>
    </div>

    <div class="card-grid">
      <div
        v-for="item in items"
        :key="item.no"
        class="knowledge-card"
        :class="{ clickable: item.link }"
        :style="{ '--accent': item.color }"
        @click="item.link && $router.push(item.link)"
      >
        <div class="card-top">
          <div class="card-icon"><el-icon><component :is="item.icon" /></el-icon></div>
          <span class="card-no">{{ item.no }}</span>
        </div>
        <div class="card-title">{{ item.title }}</div>
        <div class="card-desc">{{ item.desc }}</div>
        <div class="card-footer">
          <span v-if="item.link" class="card-link">
            查看演示 <el-icon><Right /></el-icon>
          </span>
          <span v-else class="card-tag">基础能力</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { markRaw } from 'vue'
import {
  ChatDotRound, Memo, Tools, Collection, Stamp,
  Connection, Box, Grid, MagicStick, Cpu, Right
} from '@element-plus/icons-vue'

// LangChain4j 知识点条目(按后端实现顺序), color 用于卡片主题色
const items = [
  {
    no: '01',
    title: 'AI Services 对话服务',
    desc: '注解式 @AiService 自动装配 + 编程式 AiServices.builder() 双方案，支持 TokenStream 流式输出',
    icon: ChatDotRound,
    color: '#3e6cc7',
    link: '/chat'
  },
  {
    no: '02',
    title: '会话记忆 Chat Memory',
    desc: 'ChatMemoryProvider 按登录用户隔离多轮上下文，底层持久化到 MySQL，重启自动恢复',
    icon: Memo,
    color: '#8b5cf6',
    link: '/chat'
  },
  {
    no: '03',
    title: '工具调用 Tool Calling',
    desc: '@Tool 注解扫描与 ToolSpecification+ToolExecutor 编程注册双方案，集成 Resilience4j 熔断降级',
    icon: Tools,
    color: '#0ea5e9',
    link: '/chat'
  },
  {
    no: '04',
    title: 'RAG 检索增强',
    desc: '文档加载 → 段落切分 → 向量化入库 Milvus → 相似度检索注入上下文，可用 lion.rag.enabled 开关',
    icon: Collection,
    color: '#10b981',
    link: '/rag'
  },
  {
    no: '05',
    title: '护栏 Guardrails',
    desc: '输入护栏按声明顺序串行(fatal 短路)，输出护栏支持 reprompt 自动重答(maxRetries 控制次数)',
    icon: Stamp,
    color: '#f59e0b',
    link: '/chat'
  },
  {
    no: '06',
    title: 'MCP 工具协议',
    desc: 'Streamable HTTP 与本地 stdio 子进程两种传输，McpToolProvider 暴露给模型按需调用',
    icon: Connection,
    color: '#ef4444',
    link: '/mcp'
  },
  {
    no: '07',
    title: 'Skills 技能加载',
    desc: 'markdown 技能说明文档当作动态工具源，模型按需读取获取操作指引，与 MCP 工具合并注册',
    icon: Box,
    color: '#6366f1',
    link: '/mcp'
  },
  {
    no: '08',
    title: '结构化输出',
    desc: '从自然语言中直接提取结构化 POJO，接口返回值即 Java 对象，框架自动生成提取提示词',
    icon: Grid,
    color: '#ec4899',
    link: '/structured'
  },
  {
    no: '09',
    title: '文本分类',
    desc: '情感打标双引擎: LLM 分类器(理解语义)与 Embedding 分类器(向量相似度)，支持少样本示例',
    icon: MagicStick,
    color: '#14b8a6',
    link: '/sentiment'
  },
  {
    no: '10',
    title: '模型接入',
    desc: '千问 DashScope 走 OpenAI 兼容协议，同一套配置装配 ChatModel / StreamingChatModel / EmbeddingModel',
    icon: Cpu,
    color: '#64748b',
    link: null
  }
].map(i => ({ ...i, icon: markRaw(i.icon) }))
</script>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* ============ 顶部 Hero ============ */
.home-hero {
  position: relative;
  overflow: hidden;
  border-radius: 14px;
  padding: 30px 34px;
  color: #fff;
  background: linear-gradient(120deg, #1e3a73 0%, #2d4a8f 45%, #4a7ad6 100%);
  box-shadow: 0 8px 28px rgba(45, 74, 143, 0.22);
}
.hero-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(2px);
  pointer-events: none;
}
.glow-1 {
  width: 320px; height: 320px; right: -60px; top: -140px;
  background: radial-gradient(circle, rgba(255,255,255,0.16), transparent 68%);
}
.glow-2 {
  width: 220px; height: 220px; right: 180px; bottom: -150px;
  background: radial-gradient(circle, rgba(120,180,255,0.18), transparent 70%);
}
.hero-main { position: relative; z-index: 1; max-width: 720px; }
.hero-badge {
  display: inline-flex; align-items: center; gap: 7px;
  padding: 4px 11px; margin-bottom: 14px;
  border: 1px solid rgba(255,255,255,0.28);
  border-radius: 20px; background: rgba(255,255,255,0.08);
  font-size: 10px; font-weight: 700; letter-spacing: 1.1px;
  color: #dce8ff;
}
.hero-badge-dot {
  width: 6px; height: 6px; border-radius: 50%;
  background: #7ee0a8; box-shadow: 0 0 0 3px rgba(126,224,168,0.2);
}
.home-hero h2 {
  margin: 0 0 10px;
  font-size: 26px; font-weight: 700; letter-spacing: 0.5px;
}
.home-hero p {
  margin: 0; line-height: 1.8;
  color: #dbe6f8; font-size: 13.5px;
}
.hero-stats {
  display: flex; gap: 30px; margin-top: 20px;
}
.hero-stat { display: flex; flex-direction: column; gap: 2px; }
.hero-stat strong { font-size: 20px; font-weight: 700; line-height: 1; }
.hero-stat span { font-size: 11px; color: #b9cdf0; }
.hero-deco {
  position: absolute; right: 40px; top: 50%; transform: translateY(-50%);
  font-size: 120px; color: rgba(255,255,255,0.07); z-index: 0;
}

/* ============ 区块标题 ============ */
.section-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 2px;
}
.section-title {
  display: flex; align-items: center; gap: 9px;
  font-size: 17px; font-weight: 700; color: #1f2d47;
}
.section-bar {
  width: 4px; height: 18px; border-radius: 3px;
  background: linear-gradient(180deg, #4a7ad6, #2d4a8f);
}
.section-count {
  padding: 2px 9px; border-radius: 12px;
  background: #eaf0fc; color: #3e6cc7;
  font-size: 12px; font-weight: 600;
}
.section-sub { font-size: 12px; color: #9aa4b5; }

/* ============ 卡片网格 ============ */
.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(290px, 1fr));
  gap: 14px;
}
.knowledge-card {
  position: relative;
  display: flex; flex-direction: column;
  min-height: 168px;
  padding: 18px 18px 15px;
  background: #fff;
  border: 1px solid #e8ecf3;
  border-radius: 12px;
  overflow: hidden;
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
}
.knowledge-card::after {
  content: ''; position: absolute; left: 0; top: 0; bottom: 0; width: 3px;
  background: var(--accent); opacity: 0; transition: opacity 0.2s ease;
}
.knowledge-card.clickable { cursor: pointer; }
.knowledge-card.clickable:hover {
  transform: translateY(-4px);
  box-shadow: 0 12px 28px rgba(30, 50, 90, 0.12);
  border-color: color-mix(in srgb, var(--accent) 40%, #e8ecf3);
}
.knowledge-card.clickable:hover::after { opacity: 1; }

.card-top {
  display: flex; align-items: flex-start; justify-content: space-between;
  margin-bottom: 12px;
}
.card-icon {
  width: 40px; height: 40px;
  display: flex; align-items: center; justify-content: center;
  border-radius: 11px; font-size: 20px;
  color: var(--accent);
  background: color-mix(in srgb, var(--accent) 12%, #fff);
  transition: transform 0.2s ease;
}
.knowledge-card.clickable:hover .card-icon { transform: scale(1.08); }
.card-no {
  font-family: Consolas, Monaco, monospace;
  font-size: 30px; font-weight: 700; line-height: 1;
  color: color-mix(in srgb, var(--accent) 16%, #fff);
}
.card-title {
  font-size: 15px; font-weight: 700; color: #1f2d47;
  margin-bottom: 8px; line-height: 1.4;
}
.card-desc {
  font-size: 12.5px; line-height: 1.7; color: #7a869a;
  flex: 1;
}
.card-footer {
  display: flex; align-items: center;
  margin-top: 14px; padding-top: 12px;
  border-top: 1px solid #f0f2f6;
}
.card-link {
  display: inline-flex; align-items: center; gap: 3px;
  font-size: 12.5px; font-weight: 600; color: var(--accent);
}
.card-link .el-icon { transition: transform 0.2s ease; }
.knowledge-card.clickable:hover .card-link .el-icon { transform: translateX(3px); }
.card-tag {
  font-size: 11px; color: #a6afbd;
  padding: 2px 9px; border: 1px solid #e8ecf3; border-radius: 12px;
}
</style>
