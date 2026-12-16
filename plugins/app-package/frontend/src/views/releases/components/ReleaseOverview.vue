<script setup lang="ts">
import { computed } from 'vue'
import { NButton, NCard, NText, useThemeVars } from 'naive-ui'
import { AppIcon } from '@whim/plugin-sdk'
import { platforms, type Platform, type Summary } from '../hooks/types'

const props = defineProps<{
  platform: Platform
  summary?: Summary
  allowAdd: boolean
  publicEnabled: boolean
}>()
const emit = defineEmits<{ change: [platform: Platform]; add: []; links: [] }>()
const theme = useThemeVars()
const currentName = computed(() => props.summary ? props.summary.currentName || '暂无发行版' : '—')
</script>

<template>
  <NCard :bordered="false" class="overview" :style="{
    '--accent': theme.primaryColor, '--line': theme.dividerColor, '--muted': theme.textColor3,
    '--ink': theme.textColor1, '--base': theme.actionColor,
  }">
    <div class="top">
      <div class="identity">
        <div class="mark">
          <svg width="25" height="25" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65"
            stroke-linejoin="round" stroke-linecap="round" aria-hidden="true">
            <path d="m12 2 9 5v10l-9 5-9-5V7zM3 7l9 5 9-5M12 12v10M7.5 4.5l9 5v4" />
          </svg>
        </div>
        <div>
          <h2>软件包管理</h2>
          <NText depth="3" class="sub"><slot name="subtitle">{{ publicEnabled ? '已开放客户端更新与下载' : '公开分发未授权' }}</slot></NText>
        </div>
      </div>
      <div class="actions">
        <NButton v-if="publicEnabled" secondary @click="emit('links')">
          <template #icon><AppIcon name="link" /></template>更新地址
        </NButton>
        <NButton v-if="allowAdd" type="primary" @click="emit('add')">
          <template #icon><AppIcon name="plus" /></template>新增版本
        </NButton>
      </div>
    </div>

    <div class="platforms" role="group" aria-label="客户端平台">
      <button v-for="item in platforms" :key="item.code" type="button"
        :aria-pressed="platform.code === item.code" @click="emit('change', item)">
        <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"
          stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <g v-if="item.code === 'HARMONY'"><circle cx="12" cy="10" r="7.5" /><path d="M7 21h10" /></g>
          <g v-else-if="item.code === 'IOS'"><rect x="5.5" y="1.5" width="13" height="21" rx="3" /><path d="M10 4h4M10 20h4" /></g>
          <g v-else-if="item.code === 'ANDROID'">
            <path d="M3 17a9 9 0 0 1 18 0zM8 9 5 5m11 4 3-4" />
            <path d="M8 13h.1M16 13h.1" stroke-width="2.5" />
          </g>
          <path v-else d="M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z" />
        </svg>
        {{ item.label }}
      </button>
    </div>
    <div class="metrics" aria-live="polite">
      <div class="current">
        <span>当前发行版</span>
        <div class="version">
          <strong :title="currentName">{{ currentName }}</strong>
          <small v-if="summary?.currentCode">#{{ summary.currentCode }}</small>
        </div>
      </div>
      <div><span><i class="published" />已上架</span><strong>{{ summary?.published ?? '—' }}</strong></div>
      <div><span><i class="draft" />草稿</span><strong>{{ summary?.drafts ?? '—' }}</strong></div>
      <div><span><i />已下架</span><strong>{{ summary?.withdrawn ?? '—' }}</strong></div>
    </div>
  </NCard>
</template>

<style scoped>
.overview { border-radius: 10px; }
.top, .identity, .actions, .platforms, .platforms button, .version, .metrics span, .mark {
  display: flex; align-items: center; gap: 10px;
}
.top { justify-content: space-between; flex-wrap: wrap; row-gap: 16px; }
.mark { width: 44px; height: 44px; justify-content: center; color: var(--accent); background: color-mix(in srgb, var(--accent) 11%, transparent); border-radius: 12px; }
h2 { margin: 0; font-size: 18px; color: var(--ink); font-weight: 650; line-height: 1.35; }
.sub { font-size: 12px; }
.platforms { margin: 22px 0 18px; border-bottom: 1px solid var(--line); gap: clamp(12px, 3vw, 38px); overflow-x: auto; }
.platforms button { flex: none; justify-content: center; min-width: 70px; padding: 0 4px 12px; cursor: pointer; background: transparent; color: inherit; border: 0; border-bottom: 2px solid transparent; font: inherit; gap: 7px; }
.platforms button:hover { color: var(--accent); }
.platforms button[aria-pressed=true] { color: var(--accent); border-color: currentColor; font-weight: 600; }
.metrics { display: grid; grid-template-columns: minmax(0, 1.45fr) repeat(3, minmax(0, 1fr)); }
.metrics > div { min-width: 0; border-left: 1px solid var(--line); padding: 1px 10px 1px clamp(12px, 3vw, 40px); }
.metrics .current { padding-left: 0; border: 0; }
.metrics span { gap: 7px; color: var(--muted); font-size: 13px; margin-bottom: 5px; }
.metrics strong { display: block; color: var(--ink); line-height: 30px; font-size: 23px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-variant-numeric: tabular-nums; }
.current strong { font-size: 20px; }
.version small { padding: 0 6px; border-radius: 4px; background: var(--base); color: var(--muted); }
i { width: 7px; height: 7px; border-radius: 50%; background: var(--muted); }
.published { background: var(--accent); }
.draft { background: #d99a2e; }
@media (max-width: 640px) {
  .metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); row-gap: 16px; }
  .metrics > div:nth-child(3) { padding-left: 0; border: 0; }
  .platforms button { min-width: auto; }
}
</style>
