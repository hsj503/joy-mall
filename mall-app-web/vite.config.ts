import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

// https://vitejs.dev/config/
export default defineConfig({
  server: {
    proxy: {
      // H5 本地开发只转发导购公开接口，内部文案接口不经此代理。
      '^/_mall-ai/(?:ai/(?:chat|feedback|help/articles|session/(?:create|[0-9]+/messages))|search/hybrid)(?:[?]|$)': {
        target: 'http://127.0.0.1:8083',
        changeOrigin: true,
        rewrite: path => path.replace(/^\/_mall-ai/, ''),
        configure: proxy => {
          proxy.on('proxyReq', req => {
            req.removeHeader('authorization')
            req.removeHeader('cookie')
          })
        },
      },
    },
  },
  build: {
    // 开发阶段启用源码映射：https://uniapp.dcloud.net.cn/tutorial/migration-to-vue3.html#需主动开启-sourcemap
    sourcemap: process.env.NODE_ENV === 'development',
  },
  plugins: [uni()],
})
