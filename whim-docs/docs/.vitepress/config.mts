import { defineConfig } from 'vitepress'
import { guideSections } from './catalog.mts'

const base = '/'

// 在首屏绘制前处理首页刷新，避免浏览器先滚到上次的位置或目录锚点。
const homeReloadScript = `(() => {
  const homePaths = ${JSON.stringify([base, base + 'index', base + 'index.html'])}
  const navigation = performance.getEntriesByType('navigation')[0]
  if (navigation?.type !== 'reload' || !homePaths.includes(location.pathname)) return

  const previousRestoration = history.scrollRestoration
  history.scrollRestoration = 'manual'
  if (location.hash) history.replaceState(history.state, '', location.pathname + location.search)
  window.scrollTo({ top: 0, behavior: 'instant' })

  const restoreHistoryMode = () => requestAnimationFrame(() => {
    history.scrollRestoration = previousRestoration
  })
  if (document.readyState === 'complete') restoreHistoryMode()
  else window.addEventListener('pageshow', restoreHistoryMode, { once: true })
})()`

export default defineConfig({
  base,
  lang: 'zh-CN',
  title: 'Whim 文档',
  description: '查阅 Whim 的部署、组织与权限管理、插件开发与安装、请求加密和 SSE 推送指南。',
  markdown: {
    config(md) {
      // 引用的 Markdown 也在仓库中独立阅读。仅在文档站将模块源码和 SDK 链接指向 GitHub。
      const normalizeLink = md.normalizeLink
      md.normalizeLink = url => normalizeLink(
        url.replace(/^(?:\.\.\/)+(?=(?:plugins|whim-framework|whim-vue)\/)/, 'https://github.com/jince-boy/whim/blob/main/')
      )
    }
  },
  head: [
    ['link', { rel: 'icon', type: 'image/png', href: '/whim-mark.png' }],
    ['script', {}, homeReloadScript]
  ],
  themeConfig: {
    siteTitle: 'Whim <small class="whim-brand-docs">Docs</small>',
    logo: { src: '/whim-mark.png', alt: '' },
    nav: [
      { text: '首页', link: '/' },
      ...guideSections.map(({ text, items }) =>
        items.length === 1 ? { text, link: items[0].link } : { text, items }
      )
    ],
    sidebar: guideSections,
    outline: { label: '本页目录', level: [2, 3] },
    docFooter: { prev: '上一篇', next: '下一篇' },
    sidebarMenuLabel: '文档目录',
    returnToTopLabel: '返回顶部',
    darkModeSwitchLabel: '外观',
    lightModeSwitchTitle: '切换到浅色模式',
    darkModeSwitchTitle: '切换到深色模式',
    skipToContentLabel: '跳至正文',
    search: {
      provider: 'local',
      options: {
        translations: {
          button: { buttonText: '搜索文档', buttonAriaLabel: '搜索文档' },
          modal: {
            displayDetails: '显示摘要',
            resetButtonTitle: '清空搜索',
            backButtonTitle: '返回',
            noResultsText: '没有找到相关文档',
            footer: { selectText: '打开', navigateText: '切换', closeText: '关闭' }
          }
        }
      }
    }
  }
})
