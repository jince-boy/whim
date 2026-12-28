import { defineConfig } from 'vitepress'
import { developmentSidebar, guides } from './catalog.mts'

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
  description: 'Whim 模块化后台开发框架的快速开始、开发文档、常见问题和更新日志。',
  postRender(context) {
    // 在应用挂载前输出组件样式，直接打开文档时也能看到完整布局。
    const styles = context.collectNaiveStyles?.()
    if (styles) {
      context.teleports ??= {}
      context.teleports.body = styles + (context.teleports.body ?? '')
    }
  },
  markdown: {
    config(md) {
      // 仓库文档保留相对路径，文档站将源码目录和文件分别链接到 GitHub。
      const normalizeLink = md.normalizeLink
      md.normalizeLink = url => {
        const source = url.replace(/^(?:\.\.\/)+/, '')
        if (source !== url && /^(?:whim-[\w-]+\/|plugins\/|(?:compose\.yaml|pom\.xml|\.env\.example)$)/.test(source)) {
          const view = source.endsWith('/') ? 'tree' : 'blob'
          return normalizeLink(`https://github.com/jince-boy/whim/${view}/main/${source}`)
        }
        return normalizeLink(url)
      }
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
      guides.start,
      guides.development,
      guides.faq,
      guides.changelog
    ],
    sidebar: {
      '/guide/开发文档/': developmentSidebar
    },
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
