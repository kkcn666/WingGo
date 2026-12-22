import '@fontsource-variable/noto-sans-sc'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { setUnauthorizedHandler } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

// Vant 函数式组件（Toast / Dialog）样式；其余组件由 unplugin-vue-components + VantResolver 按需引入。
import 'vant/es/toast/style'
import 'vant/es/dialog/style'

// 全局样式（必须位于 Vant 样式之后，覆盖主题变量与弹层宽度约束）
import './styles/index.css'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

// 统一 401 / 会话失效处理：清理 Pinia 登录态，携带当前路径回登录页（登录后回原页）
setUnauthorizedHandler(() => {
  const auth = useAuthStore(pinia)
  auth.reset()
  const current = router.currentRoute.value
  if (current.meta.requiresAuth && current.name !== 'login') {
    void router.replace({ path: '/login', query: { redirect: current.fullPath } })
  }
})

app.config.errorHandler = (error, _instance, info) => {
  // 保留控制台证据，避免未预期异常导致整页白屏（各页面另有加载失败态）
  console.error('[WingGo] 未捕获的组件错误:', info, error)
}

app.use(router)
app.mount('#app')
