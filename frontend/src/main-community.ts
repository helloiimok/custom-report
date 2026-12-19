import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import 'element-plus/dist/index.css'
import './styles/theme.css'
import './styles/reduced-motion.css'
import App from './App.vue'
import router from './router/community'
import { setUnauthorizedHandler } from './api/request'
import { setMenuSessionClearHandler } from './stores/menuSession'
import { useMenuStore } from './stores/community/menus'

setUnauthorizedHandler(() => router.push('/login'))
setMenuSessionClearHandler(() => useMenuStore().clear())

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component as any)
}
app.mount('#app')
