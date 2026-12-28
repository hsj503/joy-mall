import { fileURLToPath, URL } from 'node:url'
import { readdirSync, readFileSync } from 'node:fs'
import path from 'node:path'
import { defineConfig, type Plugin } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import ElementPlus from 'unplugin-element-plus/vite'
import { createSvgIconsPlugin } from 'vite-plugin-svg-icons'

// 复用商城的演示商品图。请求只能命中已枚举的 WebP 文件，不开放商城源码目录。
function catalogImages(): Plugin {
  const dir = fileURLToPath(new URL('../mall-app-web/src/static/catalog/', import.meta.url))
  const images = new Map<string, Buffer>()
  for (const file of readdirSync(dir, { withFileTypes: true })) {
    if (file.isFile() && /^(?:hero-)?\d+\.webp$/.test(file.name)) {
      images.set('/static/catalog/' + file.name, readFileSync(path.join(dir, file.name)))
    }
  }
  return {
    name: 'joymall-catalog-images',
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const url = req.url?.split('?')[0]
        if (!url?.startsWith('/static/catalog/')) return next()
        const image = images.get(url)
        if (!image || (req.method !== 'GET' && req.method !== 'HEAD')) {
          res.writeHead(404).end()
          return
        }
        res.setHeader('Content-Type', 'image/webp')
        res.setHeader('Content-Length', image.length)
        res.end(req.method === 'HEAD' ? undefined : image)
      })
    },
    generateBundle() {
      for (const [url, source] of images) {
        this.emitFile({ type: 'asset', fileName: url.slice(1), source })
      }
    },
  }
}

// https://vite.dev/config/
export default defineConfig({
  base: './',
  plugins: [
    catalogImages(),
    vue(),
    vueDevTools(),
    // 配置element-plus组件自动导入
    AutoImport({
      resolvers: [ElementPlusResolver()],
    }),
    Components({
      // 配置element-plus采用sass样式配色系统
      resolvers: [ElementPlusResolver({ importStyle: 'sass' })],
    }),
    // 覆盖element-plus默认主题色
    ElementPlus({
      useSource: true,
    }),
    // 创建SVG图标创建插件
    createSvgIconsPlugin({
      // 指定存放SVG图标的目录
      iconDirs: [path.resolve(process.cwd(), 'src/icons/svg')],
      // 定义图标 ID 的生成规则
      symbolId: 'icon-[dir]-[name]',
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  css: {
    preprocessorOptions: {
      scss: {
        // 指定覆盖主题色的scss文件
        additionalData: `
          @use "@/styles/element/index.scss" as *;
          @use "@/styles/var.scss" as *;
        `,
        // 屏蔽在使用el-col时出现的控制台警告信息
        silenceDeprecations: ['legacy-js-api', 'if-function'],
      },
    },
  },
})
