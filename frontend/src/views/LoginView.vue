<template>
  <div class="login-page">
    <!-- ============ 左侧: 品牌展示区 ============ -->
    <section class="brand-panel">
      <div class="brand-grid"></div>
      <span class="brand-glow glow-a"></span>
      <span class="brand-glow glow-b"></span>
      <div class="brand-ring ring-a"></div>
      <div class="brand-ring ring-b"></div>

      <div class="brand-inner">
        <div class="brand-top">
          <span class="brand-logo">
            <svg viewBox="0 0 32 32" width="40" height="40">
              <defs>
                <linearGradient id="loginLogo" x1="0" y1="0" x2="1" y2="1">
                  <stop offset="0" stop-color="#7fa8f0" />
                  <stop offset="1" stop-color="#4f79cf" />
                </linearGradient>
              </defs>
              <rect x="2" y="2" width="28" height="28" rx="8" fill="url(#loginLogo)" />
              <path d="M11 22 V10 h3 l4 6 4-6 h3 v12 h-3 v-7l-4 6-4-6 v7 z" fill="#fff" />
            </svg>
          </span>
          <div class="brand-name">
            <strong>企业智能体平台</strong>
            <span>Enterprise AI Agent Platform</span>
          </div>
        </div>

        <div class="brand-hero">
          <h2>让 AI 真正融入<br />企业工作流</h2>
          <p>从对话、填表到知识问答与数据分析，一套平台覆盖企业高频智能场景。开箱即用，安全可控。</p>
        </div>

        <div class="brand-features">
          <div v-for="f in features" :key="f.title" class="feature">
            <span class="feature-ico"><el-icon><component :is="f.icon" /></el-icon></span>
            <div class="feature-text">
              <strong>{{ f.title }}</strong>
              <span>{{ f.desc }}</span>
            </div>
          </div>
        </div>

        <div class="brand-foot">
          <span>数据传输加密 · 权限隔离 · 操作可追溯</span>
          <span class="version">v1.0 · Enterprise</span>
        </div>
      </div>
    </section>

    <!-- ============ 右侧: 表单区 ============ -->
    <section class="form-panel">
      <div class="form-wrap">
        <div class="form-head">
          <h1>{{ mode === 'login' ? '欢迎回来' : '创建账号' }}</h1>
          <p>{{ mode === 'login' ? '登录您的账号，继续探索 AI 能力' : '填写以下信息，开始使用企业智能体平台' }}</p>
        </div>

        <div class="mode-tabs">
          <span class="mode-tab" :class="{ active: mode === 'login' }" @click="switchMode('login')">登录</span>
          <span class="mode-tab" :class="{ active: mode === 'register' }" @click="switchMode('register')">注册</span>
        </div>

        <el-form ref="formRef" :model="form" :rules="rules" size="large" @keyup.enter="handleSubmit">
          <el-form-item prop="username">
            <el-input v-model="form.username" placeholder="用户名" :prefix-icon="User" clearable />
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="form.password" type="password" placeholder="密码" :prefix-icon="Lock" show-password />
          </el-form-item>

          <template v-if="mode === 'register'">
            <el-form-item prop="confirmPassword">
              <el-input v-model="form.confirmPassword" type="password" placeholder="请再次输入密码" :prefix-icon="Lock" show-password />
            </el-form-item>
            <el-form-item prop="nickname">
              <el-input v-model="form.nickname" placeholder="昵称(选填)" :prefix-icon="User" clearable />
            </el-form-item>
          </template>

          <div v-if="mode === 'login'" class="form-extras">
            <el-checkbox v-model="remember">记住用户名</el-checkbox>
            <button type="button" class="link-btn" @click="forgotPassword">忘记密码？</button>
          </div>

          <el-form-item class="submit-item">
            <el-button type="primary" class="login-btn" :loading="loading" @click="handleSubmit">
              {{ mode === 'login' ? '登 录' : '注 册' }}
            </el-button>
          </el-form-item>
        </el-form>

        <button v-if="mode === 'login'" type="button" class="demo-tip" @click="fillDemo">
          演示账号 <b>admin / 123456</b> · 点击填充
        </button>

        <div class="form-foot">© 2026 企业智能体平台 · 保留所有权利</div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock, ChatDotRound, MagicStick, Collection, DataAnalysis } from '@element-plus/icons-vue'
import { login, register } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const features = [
  { icon: ChatDotRound, title: '智能对话', desc: '多轮上下文 · 工具调用 · 流式响应' },
  { icon: MagicStick, title: '智能填表', desc: '文本或图片一键抽取结构化字段' },
  { icon: Collection, title: '企业知识库', desc: '文档解析 · 向量检索 · 知识问答' },
  { icon: DataAnalysis, title: '智能问数', desc: '自然语言查询 · SQL 安全审计' }
]

const formRef = ref()
const loading = ref(false)
const mode = ref('login')
const remember = ref(false)
const form = reactive({ username: '', password: '', confirmPassword: '', nickname: '' })

const REMEMBER_KEY = 'lion_login_username'

const loginRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const registerRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 32, message: '用户名长度需在 3-32 之间', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码不能少于 6 位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        value === form.password ? callback() : callback(new Error('两次输入的密码不一致'))
      },
      trigger: 'blur'
    }
  ]
}

const rules = computed(() => (mode.value === 'register' ? registerRules : loginRules))

onMounted(() => {
  const saved = localStorage.getItem(REMEMBER_KEY)
  if (saved) {
    form.username = saved
    remember.value = true
  }
})

function switchMode(target) {
  if (mode.value === target) return
  mode.value = target
  formRef.value?.clearValidate()
  form.password = ''
  form.confirmPassword = ''
  if (target === 'register' && form.username === 'admin') form.username = ''
}

/** 演示账号一键填充 */
function fillDemo() {
  form.username = 'admin'
  form.password = '123456'
  formRef.value?.clearValidate()
}

function forgotPassword() {
  ElMessage.info('账号密码由管理员统一分配，请联系管理员重置')
}

async function handleSubmit() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    if (mode.value === 'register') {
      await register({
        username: form.username.trim(),
        password: form.password,
        nickname: form.nickname.trim() || undefined
      })
      ElMessage.success('注册成功, 正在自动登录...')
    }
    const data = await login({
      username: form.username.trim(),
      password: form.password
    })
    if (mode.value === 'login') {
      remember.value
        ? localStorage.setItem(REMEMBER_KEY, form.username.trim())
        : localStorage.removeItem(REMEMBER_KEY)
    }
    auth.setLogin({ token: data.token, nickname: data.nickname, role: data.role })
    ElMessage.success('登录成功')
    router.push(route.query.redirect || '/chat')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  display: flex;
  height: 100%;
  background: #fff;
}

/* ============ 左侧品牌区 ============ */
.brand-panel {
  position: relative;
  width: 46%;
  min-width: 420px;
  overflow: hidden;
  display: flex;
  background: linear-gradient(150deg, #1b2a4a 0%, #2d4a8f 55%, #3e6cc7 100%);
}

.brand-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.04) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.04) 1px, transparent 1px);
  background-size: 44px 44px;
}

.brand-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  pointer-events: none;
}
.glow-a { width: 380px; height: 380px; background: rgba(111, 168, 255, 0.5); top: -120px; right: -100px; }
.glow-b { width: 320px; height: 320px; background: rgba(143, 180, 255, 0.35); bottom: -120px; left: -80px; }

.brand-ring {
  position: absolute;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 50%;
  pointer-events: none;
}
.ring-a { width: 480px; height: 480px; top: -160px; left: -180px; }
.ring-b { width: 620px; height: 620px; bottom: -320px; right: -280px; }

.brand-inner {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 520px;
  margin: auto;
  padding: 48px 56px;
  color: #fff;
}

.brand-top { display: flex; align-items: center; gap: 14px; }
.brand-logo { display: inline-flex; }
.brand-name { display: flex; flex-direction: column; gap: 2px; }
.brand-name strong { font-size: 20px; letter-spacing: 0.5px; }
.brand-name span { font-size: 12px; color: rgba(255, 255, 255, 0.65); letter-spacing: 1px; }

.brand-hero { margin: 56px 0 40px; }
.brand-hero h2 { margin: 0; font-size: 34px; line-height: 1.4; font-weight: 600; letter-spacing: 1px; }
.brand-hero p { margin: 16px 0 0; font-size: 14px; line-height: 1.8; color: rgba(255, 255, 255, 0.72); }

.brand-features { display: flex; flex-direction: column; gap: 18px; }
.feature { display: flex; align-items: center; gap: 14px; }
.feature-ico {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.16);
  font-size: 18px;
}
.feature-text { display: flex; flex-direction: column; gap: 3px; }
.feature-text strong { font-size: 14px; font-weight: 600; }
.feature-text span { font-size: 12px; color: rgba(255, 255, 255, 0.6); }

.brand-foot {
  margin-top: auto;
  padding-top: 36px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.45);
}
.version { letter-spacing: 0.5px; }

/* ============ 右侧表单区 ============ */
.form-panel {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
  overflow-y: auto;
}

.form-wrap { width: 100%; max-width: 400px; }

.form-head { margin-bottom: 26px; }
.form-head h1 { margin: 0; font-size: 28px; color: #23386b; font-weight: 600; }
.form-head p { margin: 8px 0 0; font-size: 13px; color: #9099ad; }

.mode-tabs {
  display: flex;
  gap: 4px;
  padding: 4px;
  background: #f3f6fc;
  border-radius: 10px;
  margin-bottom: 24px;
}
.mode-tab {
  flex: 1;
  text-align: center;
  padding: 9px 0;
  border-radius: 8px;
  font-size: 14px;
  color: #8b93a8;
  cursor: pointer;
  transition: all 0.2s;
  user-select: none;
}
.mode-tab:hover { color: #4f6bb0; }
.mode-tab.active {
  color: #2d4a8f;
  font-weight: 600;
  background: #fff;
  box-shadow: 0 2px 8px rgba(45, 74, 143, 0.1);
}

.form-wrap :deep(.el-input__wrapper) {
  border-radius: 9px;
  box-shadow: 0 0 0 1px #e4e8f2 inset;
  padding: 2px 12px;
  transition: box-shadow 0.2s;
}
.form-wrap :deep(.el-input__wrapper:hover) { box-shadow: 0 0 0 1px #c3ccff inset; }
.form-wrap :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #4f6bc7 inset, 0 0 0 3px rgba(79, 107, 199, 0.12);
}
.form-wrap :deep(.el-input__inner) { height: 42px; }

.form-extras {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: -6px 0 18px;
  font-size: 13px;
}
.link-btn { border: 0; background: transparent; color: #2d4a8f; font-size: 13px; cursor: pointer; padding: 0; }
.link-btn:hover { text-decoration: underline; }

.submit-item { margin-bottom: 0; }
.login-btn.el-button--primary {
  width: 100%;
  height: 46px;
  border: 0;
  border-radius: 9px;
  background: linear-gradient(135deg, #3e6cc7, #2d4a8f);
  font-size: 15px;
  letter-spacing: 4px;
  box-shadow: 0 6px 16px rgba(45, 74, 143, 0.28);
  transition: transform 0.18s, box-shadow 0.18s, filter 0.18s;
}
.login-btn.el-button--primary:hover {
  transform: translateY(-1px);
  filter: brightness(1.06);
  box-shadow: 0 10px 22px rgba(45, 74, 143, 0.34);
}

.demo-tip {
  display: block;
  width: 100%;
  margin-top: 16px;
  padding: 8px;
  border: 1px dashed #dfe5f2;
  border-radius: 8px;
  background: #f8faff;
  color: #9099ad;
  font-size: 12px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s;
}
.demo-tip:hover { border-color: #9db4e8; color: #2d4a8f; background: #f2f6ff; }
.demo-tip b { color: #5b6f9e; font-weight: 600; }

.form-foot { margin-top: 32px; text-align: center; font-size: 11px; color: #b8bfd0; }

@media (max-width: 960px) {
  .brand-panel { display: none; }
  .form-panel { width: 100%; }
}
</style>
