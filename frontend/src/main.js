import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
// 全局设计令牌: 须在 EP 样式之后引入, 覆盖其 --el-color-primary 系列以对齐品牌色
import './styles/tokens.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 全局错误兜底: 组件渲染异常不再静默白屏, 至少给出提示与日志
app.config.errorHandler = (err, instance, info) => {
  console.error('[app] 渲染错误:', err, '\n触发于:', info)
  ElMessage.error('页面渲染出错, 请刷新重试; 若持续出现请联系管理员')
}

// 未捕获的 Promise 异常(接口报错未接住等)至少留日志, 便于定位偶发问题
window.addEventListener('unhandledrejection', (e) => {
  console.error('[app] 未处理的 Promise 异常:', e.reason)
})

app.mount('#app')
