// 这段引导脚本只在 iframe 内执行。先建立专用通道，再加载不受信任的业务模块。
const { port1: port, port2 } = new MessageChannel()
const pending = new Map()
let sequence = 0
let instance
let context
let started = false
let overlay = false
let opener

// 原生对话框进入和离开浏览器顶层时可能重置子文档焦点。只记住本页的触发控件。
document.addEventListener('focusin', event => {
  if (!overlay && document.getElementById('root').contains(event.target)) opener = event.target
})

/** 只传递请求参数，用户、页面、权限和实际操作由父窗口确定。 */
function request(method, path, input, file, signal) {
  if (signal?.aborted) return Promise.reject(new DOMException('请求已取消', 'AbortError'))
  const id = ++sequence
  return new Promise((resolve, reject) => {
    function abort() {
      port.postMessage({ type: 'cancel', id })
      pending.delete(id)
      reject(new DOMException('请求已取消', 'AbortError'))
    }
    // 将 Vue 响应式对象转换为普通业务值，文件单独结构化克隆。
    port.postMessage({ type: 'request', id, method, path, input: JSON.stringify(input), file })
    signal?.addEventListener('abort', abort, { once: true })
    pending.set(id, { resolve, reject, cleanup: () => signal?.removeEventListener('abort', abort) })
  })
}

/** 兼容已发布的 Naive UI 弹层，保留嵌套弹窗、离场动画和提交期间的原生关闭规则。 */
function topMask() {
  const masks = document.querySelectorAll('.n-modal-mask, .n-drawer-mask, .n-image-preview-overlay, [data-whim-overlay]')
  return Array.from(masks).reverse().find(mask => mask.getClientRects().length)
}

function syncOverlay() {
  const visible = Boolean(topMask())
  if (visible !== overlay) {
    overlay = visible
    port.postMessage({ type: 'overlay', visible })
  }
}

/** 外部遮罩点击交回最上层组件处理，不能越过 maskClosable 或提交锁强行卸载表单。 */
function dismiss(kind) {
  const mask = topMask()
  if (!mask) return
  if (kind === 'escape') {
    const target = document.activeElement || document.body
    target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true }))
    return
  }
  for (const name of ['mousedown', 'mouseup', 'click']) {
    mask.dispatchEvent(new MouseEvent(name, { bubbles: true, cancelable: true, view: window }))
  }
}

/** 样式和模块都在当前沙箱解析，任何异常都只回报固定的失败事件。 */
async function mount(data) {
  context = data.context
  const styles = new Promise((resolve, reject) => {
    if (!data.style) return resolve()
    const link = document.createElement('link')
    link.rel = 'stylesheet'
    link.crossOrigin = 'anonymous'
    link.href = data.style
    link.onload = resolve
    link.onerror = reject
    document.head.append(link)
  })
  const [module] = await Promise.all([import(data.entry), styles])
  const root = document.getElementById('root')
  root.dataset.pluginId = context.pluginId
  const observer = new MutationObserver(syncOverlay)
  observer.observe(document.body, { childList: true, subtree: true })
  instance = module.default(root, {
    context,
    request,
    notify: (level, content) => port.postMessage({ type: 'notice', level, content }),
    confirm: content => new Promise((resolve, reject) => {
      const id = ++sequence
      port.postMessage({ type: 'confirm', id, content })
      pending.set(id, { resolve, reject })
    }),
  })
  if (typeof instance?.update !== 'function' || typeof instance.dispose !== 'function') {
    throw new Error('插件页面生命周期无效')
  }
  port.postMessage({ type: 'ready' })
}

port.onmessage = async ({ data }) => {
  try {
    if (data.type === 'init' && !started) {
      started = true
      await mount(data)
    } else if (data.type === 'context') {
      context = data.context
      instance?.update(context)
    } else if (data.type === 'result') {
      const task = pending.get(data.id)
      if (!task) return
      pending.delete(data.id)
      task.cleanup?.()
      if (data.error) task.reject(new Error(data.error))
      else task.resolve(data.result)
    } else if (data.type === 'focus' && data.visible === overlay && document.hasFocus()) {
      const target = overlay ? topMask()?.parentElement?.querySelector(
        '.n-modal input:not([disabled]), .n-modal textarea, .n-dialog__action button, .n-modal button, .n-drawer button',
      ) : opener
      if (target?.isConnected) target.focus({ preventScroll: true })
    } else if (data.type === 'dismiss') {
      dismiss(data.kind)
    }
  } catch {
    port.postMessage({ type: 'failed' })
  }
}

window.addEventListener('pagehide', () => {
  port.postMessage({ type: 'leave' })
  port.close()
  instance?.dispose()
}, { once: true })

const { parentOrigin, ticket } = document.documentElement.dataset
document.documentElement.removeAttribute('data-ticket')
document.querySelector('script[nonce]')?.remove()
parent.postMessage({ type: 'whim.connect', ticket: ticket || location.hash.slice(1) }, parentOrigin, [port2])
