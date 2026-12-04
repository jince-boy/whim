import type { Theme } from 'vitepress'
import DefaultTheme from 'vitepress/theme'
import WhimHome from './WhimHome.vue'
import './style.css'

export default {
  extends: DefaultTheme,
  enhanceApp({ app }) {
    app.component('home', WhimHome)
  }
} satisfies Theme
