import { fileURLToPath, URL } from 'node:url'
import { loadEnv } from 'vite'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { VantResolver } from 'unplugin-vue-components/resolvers'

const DEFAULT_API_TARGET = 'http://localhost:8080'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const apiTarget = env.VITE_API_TARGET || process.env.VITE_API_TARGET || DEFAULT_API_TARGET
  // 生产构建部署在 /m/（Nginx 同域子路径）；开发环境使用根路径，Vite 代理 /api 到后端。
  const base = mode === 'production' ? '/m/' : '/'

  return {
    base,
    plugins: [
      vue(),
      // Vant 4 组件按需自动引入（含样式）；函数式组件（Toast / Dialog）样式在 main.ts 显式引入。
      // 测试环境关闭样式引入，避免 Node 直接加载 .css（测试只关心 DOM / 交互逻辑）。
      Components({
        resolvers: [VantResolver({ importStyle: mode !== 'test' })],
        dirs: [],
        dts: 'src/components.d.ts',
      }),
    ],
    resolve: {
      dedupe: ['vue', 'vue-router'],
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      fs: { allow: [process.cwd(), fileURLToPath(new URL('../winggo-assistant', import.meta.url))] },
      host: '127.0.0.1',
      port: 5174,
      strictPort: true,
      proxy: {
        '/api': {
          target: apiTarget,
          changeOrigin: true,
        },
      },
    },
    preview: {
      host: '127.0.0.1',
      port: 4174,
      strictPort: true,
    },
    build: {
      target: 'es2020',
      sourcemap: false,
      chunkSizeWarningLimit: 1200,
    },
    test: {
      environment: 'jsdom',
      include: ['tests/**/*.spec.ts'],
      restoreMocks: true,
    },
  }
})
