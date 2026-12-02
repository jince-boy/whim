import type { IncomingMessage, ServerResponse } from 'node:http'
import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueJsx from '@vitejs/plugin-vue-jsx'
import vueDevTools from 'vite-plugin-vue-devtools'
import AutoImport from 'unplugin-auto-import/vite'
import { NaiveUiResolver } from 'unplugin-vue-components/resolvers'
import Components from 'unplugin-vue-components/vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  // 加载环境变量
  const env = loadEnv(mode, process.cwd())
  // 校验项目文案，避免遗漏本地配置时生成未替换的 HTML 占位符。
  for (const key of ['VITE_APP_TITLE', 'VITE_APP_DESCRIPTION', 'VITE_APP_COPYRIGHT']) {
    if (!env[key]?.trim()) {
      throw new Error(`缺少环境变量 ${key}，请复制 .env.example 为 .env 并填写配置`)
    }
  }
  const apiBaseUrl = env.VITE_API_BASE_URL
  if (!apiBaseUrl || !/^\/(?!\/)[^?#\\\s]*[^/?#\\\s]$/.test(apiBaseUrl)) {
    throw new Error('VITE_API_BASE_URL 必须是以 / 开头、不带末尾 /、查询参数或片段的接口路径前缀')
  }
  // 转义路径中的正则字符，并限制边界，避免 /api 意外匹配 /apiExtra。
  const apiProxyPattern = `^${apiBaseUrl.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(?=/|\\?|$)`
  const backendOrigin = 'http://127.0.0.1:8089'
  const apiPath = new RegExp(apiProxyPattern)
  // 开发与预览服务器也直接提供 HTML 和静态资源，使用与生产网关相同的访问检查。
  async function checkPageAccess(req: IncomingMessage, res: ServerResponse, next: () => void) {
    if (apiPath.test(req.url ?? '')) return next()
    let status = 503
    if (req.socket.remoteAddress) {
      try {
        const check = await fetch(backendOrigin + '/system/security/ban/checkAccess', {
          headers: { 'X-Forwarded-For': req.socket.remoteAddress },
          signal: AbortSignal.timeout(5000),
          redirect: 'error',
        })
        if (check.status === 204) return next()
        if (check.status === 403) status = 403
      } catch {
        // 后端不可达时无法确认来源是否受限。
      }
    }
    res.writeHead(status, { 'Cache-Control': 'no-store', 'Content-Type': 'text/plain; charset=utf-8' })
    res.end(status === 403 ? '当前 IP 已被封禁，无法访问本站' : '暂时无法校验站点访问权限')
  }
  return {
    optimizeDeps: {
      include: ['@wangeditor-next/editor-for-vue'],
    },
    plugins: [
      {
        name: 'whim-ip-access',
        configureServer(server) {
          server.middlewares.use(checkPageAccess)
        },
        configurePreviewServer(server) {
          server.middlewares.use(checkPageAccess)
        },
      },
      vue(),
      vueJsx(),
      vueDevTools(),
      AutoImport({
        imports: [
          'vue',
          'vue-router',
          'pinia',
          {
            'naive-ui': ['useDialog', 'useNotification'],
          },
        ],
      }),
      Components({
        resolvers: [NaiveUiResolver()],
      }),
    ],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      host: '0.0.0.0',
      port: Number(env.VITE_PORT), // 使用环境变量，默认3000
      proxy: {
        [apiProxyPattern]: {
          target: backendOrigin,
          configure(proxy) {
            proxy.on('proxyReq', (outgoing, incoming) => {
              // 开发代理是可信的一跳，覆盖客户端自行提供的转发头。
              outgoing.setHeader('X-Forwarded-For', incoming.socket.remoteAddress ?? '')
              for (const header of ['X-Forwarded-Host', 'X-Forwarded-Port', 'X-Forwarded-Proto']) {
                outgoing.removeHeader(header)
              }
            })
          },
          changeOrigin: true,
          // 只剥离公共前缀，后端继续使用 /system/... 路径。
          rewrite: (path: string) => path.slice(apiBaseUrl.length).replace(/^(\?|$)/, '/$1'),
        },
      },
    },
  }
})
