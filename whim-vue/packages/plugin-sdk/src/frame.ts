import type { PluginPageOptions } from './host'
import type { PluginContext } from './protocol'
import sandbox from './sandbox.js?raw'
import './frame.css'

/** 只内联宿主引导脚本。归档中的模块地址、页面和数据经专用端口传递。 */
function sandboxDocument(base: string, ticket: string) {
  const policy = [
    "default-src 'none'",
    "base-uri 'none'",
    "form-action 'none'",
    "script-src 'nonce-" + ticket + "' " + base,
    "style-src 'unsafe-inline' " + base,
    "img-src data: blob: " + base,
    "font-src data: " + base,
  ].join('; ')
  return `<!doctype html>
    <html lang="zh-CN" data-ticket="${ticket}" data-parent-origin="${location.origin}">
    <head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="${policy}">
    <meta name="referrer" content="no-referrer"><style>body{margin:0}*{box-sizing:border-box}</style></head>
    <body><div id="root" class="whim-plugin-root"></div>
    <script nonce="${ticket}" type="module">${sandbox}</script></body></html>`
}

/** 保持 iframe 挂载位置不变，用浏览器顶层对话框阻断后台交互，避免重新加载插件表单。 */
export function createPluginFrame(
  container: HTMLElement,
  options: PluginPageOptions,
  entry: string,
  context: PluginContext,
  receive: (data: Record<string, unknown>) => void,
  fail: (message: string) => void,
) {
  const { digest, resourceBase, apiBase, title } = options
  const development = location.origin === 'http://localhost:5173' && resourceBase === 'http://127.0.0.1:5174/'
  if (!development && (resourceBase !== '/pluginPublic/assets/' + digest + '/' ||
    !/^\/[a-zA-Z0-9_-]+(?:\/[a-zA-Z0-9_-]+)*$/.test(apiBase))) {
    throw new Error('插件资源目录与安装版本不匹配')
  }
  const base = development ? resourceBase : location.origin + apiBase + resourceBase
  const ticket = Array.from(crypto.getRandomValues(new Uint8Array(24)), b => b.toString(16).padStart(2, '0')).join('')
  const dialog = document.createElement('dialog')
  const frame = document.createElement('iframe')
  const exit = document.createElement('button')
  const listeners = new AbortController()
  const { signal } = listeners
  let port: MessagePort | undefined
  let modal = false
  let loaded = false

  dialog.className = 'whim-plugin-window'
  dialog.setAttribute('aria-label', title)
  dialog.open = true
  frame.title = title
  frame.referrerPolicy = 'no-referrer'
  frame.allow = "camera 'none'; microphone 'none'; geolocation 'none'; payment 'none'; usb 'none'; clipboard-read 'none'"
  exit.type = 'button'
  exit.textContent = '退出插件页面'
  exit.onclick = () => fail('已关闭插件页面，未提交的内容不会保存')

  function send(data: Record<string, unknown>) {
    if (data.type === 'context') context = data.context as PluginContext
    port?.postMessage(data)
  }

  /** 不透明来源均显示为 null，必须同时验证窗口、一次性凭据和端口，导航后不再握手。 */
  function connect(event: MessageEvent) {
    if (port || event.source !== frame.contentWindow || event.origin !== (development ? new URL(base).origin : 'null') ||
      event.data?.type !== 'whim.connect' || event.data.ticket !== ticket || event.ports.length !== 1) return
    window.removeEventListener('message', connect)
    port = event.ports[0]!
    port.onmessage = ({ data }) => receive(data)
    port.onmessageerror = () => fail('插件通信异常，请重新打开')
    send({
      type: 'init', context,
      entry: base + (development ? 'src/main.ts' : entry.slice('frontend/'.length)),
      style: development ? undefined : base + 'style.css',
    })
  }

  function layout() {
    if (signal.aborted) return
    const bounds = container.getBoundingClientRect()
    const height = Math.max(200, window.innerHeight - Math.max(0, bounds.top) - 16)
    container.style.height = height + 'px'
    if (!modal) return
    // 顶层对话框脱离布局，保持与工作区对齐，不允许插件自行指定覆盖范围。
    dialog.style.left = bounds.left + 'px'
    dialog.style.top = Math.max(0, bounds.top) + 'px'
    dialog.style.width = bounds.width + 'px'
    dialog.style.height = Math.min(height, window.innerHeight) + 'px'
  }

  function setOverlay(visible: boolean) {
    if (visible === modal || !dialog.isConnected) return
    modal = visible
    dialog.close()
    if (visible) {
      layout()
      dialog.showModal()
    } else {
      dialog.removeAttribute('style')
      dialog.open = true
    }
    frame.focus({ preventScroll: true })
    send({ type: 'focus', visible })
  }

  // Esc 和外部点击只提出关闭请求，是否允许关闭仍由插件内的顶层弹窗判断。
  dialog.addEventListener('cancel', event => {
    event.preventDefault()
    if (document.activeElement !== frame) {
      frame.focus({ preventScroll: true })
      send({ type: 'dismiss', kind: 'escape' })
    }
  })
  dialog.addEventListener('mousedown', event => {
    // 外部遮罩不能抢走 iframe 焦点，否则浏览器会拦截表单恢复焦点。
    if (event.target === dialog) event.preventDefault()
  })
  dialog.addEventListener('click', event => {
    if (modal && event.target === dialog) send({ type: 'dismiss', kind: 'mask' })
  })
  frame.addEventListener('load', () => {
    if (loaded) fail('插件页面发生跳转，已断开连接')
    loaded = true
  })
  window.addEventListener('message', connect, { signal })
  window.addEventListener('resize', layout, { signal })
  const observer = new ResizeObserver(layout)
  observer.observe(container)
  if (development) {
    // 只有开发宿主显式指定的本机工程可使用独立的 Vite 来源和热更新。
    frame.setAttribute('sandbox', 'allow-scripts allow-same-origin')
    frame.src = base + '__whimFrame#' + ticket
  } else {
    frame.setAttribute('sandbox', 'allow-scripts')
    frame.srcdoc = sandboxDocument(base, ticket)
  }
  dialog.append(frame, exit)
  container.append(dialog)
  layout()

  return {
    send,
    setOverlay,
    layout,
    get hasOverlay() {
      return modal
    },
    dispose() {
      listeners.abort()
      observer.disconnect()
      port?.close()
      port = undefined
      dialog.close()
      dialog.remove()
      container.style.removeProperty('height')
    },
  }
}
