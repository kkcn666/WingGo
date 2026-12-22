import '@fontsource-variable/noto-sans-sc'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

import 'element-plus/dist/index.css'
import '@/styles/tokens.css'
import '@/styles/base.css'
import '@/styles/element.css'

import App from './App.vue'
import router from './router'
import { setUnauthorizedHandler } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(ElementPlus, { locale: zhCn })

// 401（20000/20001/20002）：清理会话并回到登录页，携带当前地址便于登录后返回
setUnauthorizedHandler(() => {
  const auth = useAuthStore(pinia)
  auth.clear()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    void router.replace({
      name: 'login',
      query: { redirect: current.fullPath, expired: '1' },
    })
  }
})

app.use(router)

app.config.errorHandler = (error) => {
  // 兜底：避免未捕获异常打断渲染（正常业务错误均由页面内联或全局提示处理）
  console.error('[WingGo PC] 未捕获异常：', error)
}

app.mount('#app')
