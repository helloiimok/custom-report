import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import path from 'node:path'

export default defineConfig(({ mode }) => {
  const community = mode === 'community'
  const aliases = community
    ? [
        { find: '@/api/schedule', replacement: path.resolve(__dirname, 'src/api/community/schedule.ts') },
        { find: '@/api/mask', replacement: path.resolve(__dirname, 'src/api/community/mask.ts') },
        { find: '@/api/publish', replacement: path.resolve(__dirname, 'src/api/community/publish.ts') },
        { find: '@/api/dataCollection', replacement: path.resolve(__dirname, 'src/api/community/dataCollection.ts') },
        { find: '@/api/admin', replacement: path.resolve(__dirname, 'src/api/community/admin.ts') },
        { find: '@/api/screen', replacement: path.resolve(__dirname, 'src/api/community/screen.ts') },
        { find: '@/stores/menus', replacement: path.resolve(__dirname, 'src/stores/community/menus.ts') },
        { find: '@/views/VersionDialog.vue', replacement: path.resolve(__dirname, 'src/views/community/VersionDialog.vue') },
        { find: '@/components/ExcelTemplateDialog.vue', replacement: path.resolve(__dirname, 'src/components/community/ExcelTemplateDialog.vue') },
        { find: '@/components/DesignerDialog.vue', replacement: path.resolve(__dirname, 'src/components/community/DesignerDialog.vue') },
        { find: '@/components/ShareDialog.vue', replacement: path.resolve(__dirname, 'src/components/community/ShareDialog.vue') },
        { find: '@/views/SubscriptionDialog.vue', replacement: path.resolve(__dirname, 'src/views/community/SubscriptionDialog.vue') },
        { find: '@/views/AlertRuleDialog.vue', replacement: path.resolve(__dirname, 'src/views/community/AlertRuleDialog.vue') },
        { find: '@', replacement: path.resolve(__dirname, 'src') }
      ]
    : [{ find: '@', replacement: path.resolve(__dirname, 'src') }]

  return {
    base: '/',
    publicDir: community ? 'public-community' : 'public',
    build: {
      outDir: 'dist',
      emptyOutDir: true,
      rollupOptions: community
        ? { input: path.resolve(__dirname, 'index-community.html') }
        : undefined
    },
    resolve: { alias: aliases },
    plugins: [
      vue(),
      AutoImport({ resolvers: [ElementPlusResolver()] }),
      Components({
        dirs: community ? ['src/components/community'] : ['src/components'],
        globsExclude: community ? undefined : ['src/components/community/**'],
        resolvers: [ElementPlusResolver()]
      })
    ],
    server: {
      port: 3008,
      proxy: {
        '/api': {
          // 可用 VITE_PROXY_TARGET 指向其他后端实例 (如验证用旁路实例), 默认不变
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:18089',
          changeOrigin: true
        },
        // 注意: /embed/** 是前端公开嵌入页面, 只能代理 /api/embed/** 调用,
        // 不能代理整个 /embed 路径, 否则页面本身会被转发到后端并返回 404。
        '/api/embed': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:18089',
          changeOrigin: true
        }
      }
    },
    preview: {
      port: 3008,
      strictPort: true,
      proxy: {
        '/api': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:18089',
          changeOrigin: true
        }
      }
    }
  }
})
