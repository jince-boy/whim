import type { Theme } from 'vitepress'
import { getCurrentInstance, useSSRContext } from 'vue'
import { setup as setupCssRender } from '@css-render/vue3-ssr'
import DefaultTheme from 'vitepress/theme'
import DocsLayout from './DocsLayout.vue'
import WhimHome from './WhimHome.vue'
import './style.css'

export default {
  extends: DefaultTheme,
  Layout: DocsLayout,
  setup() {
    if (import.meta.env.SSR) {
      // 每次渲染独立收集本页使用的 Naive UI 样式，避免跨页面复用状态。
      const { collect } = setupCssRender(getCurrentInstance()!.appContext.app)
      useSSRContext()!.collectNaiveStyles = collect
    }
  },
  enhanceApp({ app }) {
    app.component('home', WhimHome)
  }
} satisfies Theme
