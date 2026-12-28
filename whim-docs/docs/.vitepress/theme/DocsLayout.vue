<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NConfigProvider, darkTheme, zhCN, type GlobalThemeOverrides } from 'naive-ui'
import { useData } from 'vitepress'
import DefaultTheme from 'vitepress/theme'

const { isDark } = useData()
// 先匹配静态 HTML 的主题，挂载后再让 Naive UI 更新所有节点的颜色变量。
const mounted = ref(false)
onMounted(() => {
  mounted.value = true
})

const themeOverrides: GlobalThemeOverrides = {
  common: {
    fontFamily: 'var(--vp-font-family-base)',
    fontFamilyMono: 'var(--vp-font-family-mono)',
    fontWeightStrong: '600'
  },
  Card: { borderRadius: '8px', paddingMedium: '12px' }
}
</script>

<template>
  <NConfigProvider
    abstract
    preflight-style-disabled
    :locale="zhCN"
    :theme="mounted && isDark ? darkTheme : null"
    :theme-overrides="themeOverrides"
  >
    <DefaultTheme.Layout />
  </NConfigProvider>
</template>
