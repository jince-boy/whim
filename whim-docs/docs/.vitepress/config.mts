import { defineConfig } from 'vitepress'
import { guideSections } from './catalog.mts'

export default defineConfig({
  lang: 'zh-CN',
  title: 'Whim 文档',
  description: '查阅 Whim 的部署步骤、组织与用户管理规则，以及请求加密和 SSE 推送的接入方式。',
  srcExclude: ['markdown-examples.md', 'api-examples.md'],
  head: [['link', { rel: 'icon', type: 'image/png', href: '/whim-mark.png' }]],
  themeConfig: {
    siteTitle: 'Whim <small class="whim-brand-docs">Docs</small>',
    logo: { src: '/whim-mark.png', alt: '' },
    nav: [
      { text: '首页', link: '/' },
      ...guideSections.map(({ text, items }) =>
        items.length === 1 ? { text, link: items[0].link } : { text, items }
      )
    ],
    sidebar: guideSections.map(({ text, items }) => ({ text, items })),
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
