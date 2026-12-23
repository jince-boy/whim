import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig, type UserConfig, type ViteDevServer } from 'vite'
import sandbox from './sandbox.js?raw'

/** 生产模块供沙箱加载，本机 Vite 只向指定的开发后台开放调试入口。 */
export function definePluginConfig(config: UserConfig = {}): UserConfig {
  return defineConfig(
    mergeConfig(config, {
      base: './',
      plugins: [
        vue(),
        {
          name: 'whim-development-frame',
          apply: 'serve',
          configureServer(server: ViteDevServer) {
            server.middlewares.use('/__whimFrame', (_request, response) => {
              // 显式加载热更新客户端，避免虚拟 HTML 入口再次拦截 Vite 生成的模块代理请求。
              response.setHeader('Content-Type', 'text/html; charset=utf-8')
              response.setHeader('Content-Security-Policy', 'frame-ancestors http://localhost:5173')
              response.setHeader('Cache-Control', 'no-store')
              response.end(`<!doctype html>
                <html lang="zh-CN" data-parent-origin="http://localhost:5173">
                <head><meta charset="utf-8"><style>body{margin:0}*{box-sizing:border-box}</style></head>
                <body><div id="root" class="whim-plugin-root"></div>
                <script type="module" src="/@vite/client"></script>
                <script type="module">${sandbox}</script></body></html>`)
            })
          },
        },
        {
          name: 'whim-native-browser',
          apply: 'build',
          // 库模式默认保留 Node 环境变量，浏览器直接加载的模块必须在构建时完成替换。
          config: () => ({ define: { 'process.env.NODE_ENV': JSON.stringify('production') } }),
        },
      ],
      server: { cors: { origin: 'http://localhost:5173' } },
      build: {
        lib: {
          entry: 'src/main.ts',
          formats: ['es'],
          fileName: () => 'index.js',
          cssFileName: 'style',
        },
        cssCodeSplit: false,
        outDir: 'dist',
        emptyOutDir: true,
        sourcemap: false,
        assetsDir: 'assets',
      },
    }),
  )
}
