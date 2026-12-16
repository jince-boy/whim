<script setup lang="ts">
import { useThemeVars } from 'naive-ui'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { DataTable } from '@/components/dataTable'
import { useCollection } from '../hooks/useCollection'
import type { CollectionProps } from '../hooks/types'

const props = defineProps<CollectionProps>()
const theme = useThemeVars()
const {
  register, filters, group, groups, summary, states, create, runAction, switchGroup,
  detail, details, links, showLinks, clientVersion, copyLink, keyword, versionField,
} = useCollection(props)
</script>

<template>
  <div class="collection" :style="{ '--line': theme.dividerColor, '--muted': theme.textColor3, '--accent': theme.primaryColor }">
    <n-card :bordered="false">
      <div class="heading">
        <div class="identity">
          <div class="mark"><AppIcon name="package" :size="24" /></div>
          <div>
            <h2>{{ workspace.name }}</h2>
            <n-text depth="3" class="subtitle">{{ links.length ? '已开放客户端更新与下载' : '公开分发未授权' }}</n-text>
          </div>
        </div>
        <n-space>
          <n-button v-if="links.length" secondary @click="showLinks = true">
            <template #icon><AppIcon name="link" /></template>更新地址
          </n-button>
          <n-button v-if="create" type="primary" @click="runAction(create)">
            <template #icon><AppIcon name="plus" /></template>{{ create[1].title }}
          </n-button>
        </n-space>
      </div>
      <n-tabs class="groups" :value="group" type="line" @update:value="switchGroup">
        <n-tab v-for="(label, key) in groups" :key="key" :name="key" :tab="label" />
      </n-tabs>
      <div class="metrics" aria-live="polite" :style="{ '--count': Object.keys(view.metrics).length }">
        <div>
          <span>{{ view.currentLabel }}</span>
          <strong>{{ summary ? summary.currentName || '暂无' : '—' }} <small v-if="summary?.currentCode">#{{ summary.currentCode }}</small></strong>
        </div>
        <div v-for="(label, key) in view.metrics" :key="key">
          <span>{{ label }}</span>
          <strong>{{ summary?.[key] ?? '—' }}</strong>
        </div>
      </div>
    </n-card>

    <DataTable @register="register">
      <template #search>
        <n-form-item-gi label="关键词" path="keyword">
          <n-input v-model:value="filters.keyword" :placeholder="keyword?.title" clearable :maxlength="keyword?.maxLength" />
        </n-form-item-gi>
        <n-form-item-gi label="状态" path="status">
          <n-select v-model:value="filters.status" :options="states" clearable placeholder="全部状态" />
        </n-form-item-gi>
      </template>
      <template #toolbarBefore><strong>{{ groups[group] }} · 版本记录</strong></template>
      <template #empty>
        <n-empty description="暂无符合条件的记录" />
      </template>
    </DataTable>

    <n-modal :show="!!detail" preset="card" :title="groups[group] + ' · 详情'" class="collection-modal" @update:show="detail = undefined">
      <n-descriptions v-if="detail" bordered :column="1" label-placement="left" size="small">
        <n-descriptions-item v-for="[key, title] in details" :key="key" :label="title">
          <span class="value">{{ key === 'status' ? view.states[detail.status] : detail[key] ?? '—' }}</span>
        </n-descriptions-item>
      </n-descriptions>
    </n-modal>

    <n-modal v-model:show="showLinks" preset="card" :title="groups[group] + ' · 客户端地址'" class="collection-modal">
      <n-form-item v-if="versionField" :label="versionField.title">
        <n-input-number v-model:value="clientVersion" :min="versionField.min" :max="versionField.max" :precision="0" />
      </n-form-item>
      <n-form-item v-for="link in links" :key="link.url" :label="link.title">
        <n-input :value="link.url" type="textarea" autosize readonly />
        <n-button class="copy" secondary @click="copyLink(link.url)">复制</n-button>
      </n-form-item>
    </n-modal>
  </div>
</template>

<style scoped>
.collection { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; }
.heading, .identity { display: flex; align-items: center; gap: 12px; }
.heading { justify-content: space-between; flex-wrap: wrap; }
.mark { display: grid; place-items: center; color: var(--accent); background: color-mix(in srgb, var(--accent) 10%, transparent); border-radius: 12px; width: 46px; height: 46px; }
h2 { margin: 0; font-size: 18px; font-weight: 650; }
.subtitle { font-size: 12px; }
.groups { margin: 16px 0; }
.metrics { display: grid; grid-template-columns: minmax(0, 1.45fr) repeat(var(--count), minmax(0, 1fr)); gap: 12px; }
.metrics > div:not(:first-child) { border-left: 1px solid var(--line); padding-left: clamp(12px, 3vw, 40px); }
.metrics span { color: var(--muted); font-size: 13px; }
.metrics strong { display: block; margin-top: 4px; font-size: 21px; line-height: 30px; font-weight: 600; font-variant-numeric: tabular-nums; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.metrics small { color: var(--muted); font-size: 13px; }
.collection-modal { width: min(610px, calc(100vw - 32px)); max-height: 90dvh; overflow-y: auto; }
.copy { margin-left: 12px; }
.value { overflow-wrap: anywhere; white-space: pre-wrap; }
@media (max-width: 630px) {
  .metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .metrics > div:nth-child(3) { border: 0; padding-left: 0; }
}
</style>
