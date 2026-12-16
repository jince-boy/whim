<script setup lang="ts">
import {
  NAlert, NButton, NDescriptions, NDescriptionsItem, NEmpty, NFormItemGi, NInput, NInputNumber, NModal, NSelect, NText,
} from 'naive-ui'
import { AppIcon, DataTable } from '@whim/plugin-sdk'
import ReleaseOverview from './components/ReleaseOverview.vue'
import { useReleases } from './hooks/useReleases'
import { states } from './hooks/types'

const {
  register, filters, platform, summary, selected, showLinks, clientVersion, links,
  allowAdd, allowFiles, publicEnabled, changePlatform, openDraft, copyLink,
} = useReleases()
</script>

<template>
  <div class="releases">
    <ReleaseOverview :platform="platform" :summary="summary" :allow-add="allowAdd" :public-enabled="publicEnabled"
      @change="changePlatform" @add="openDraft()" @links="showLinks = true" />
    <DataTable @register="register">
      <template #search>
        <NFormItemGi label="版本" path="keyword">
          <NInput v-model:value="filters.keyword" placeholder="版本名称或版本码" clearable :maxlength="40" />
        </NFormItemGi>
        <NFormItemGi label="状态" path="status">
          <NSelect v-model:value="filters.status" :options="[...states]" placeholder="全部状态" clearable />
        </NFormItemGi>
      </template>
      <template #toolbarBefore>
        <strong>版本记录</strong>
        <NText v-if="summary" depth="3">{{ platform.label }} 共 {{ summary.total }} 个版本</NText>
      </template>
      <template #empty>
        <NEmpty :description="summary?.total ? '没有符合筛选条件的版本' : '此平台暂无版本'">
          <template v-if="allowAdd && summary?.total === 0" #extra>
            <NButton type="primary" text @click="openDraft()">创建第一个版本</NButton>
          </template>
        </NEmpty>
      </template>
    </DataTable>

    <NModal :show="!!selected" preset="card" :title="platform.label + ' · 版本详情'" class="release-dialog"
      @update:show="selected = undefined">
      <template v-if="selected">
        <NDescriptions bordered :column="1" label-placement="left" size="small">
          <NDescriptionsItem label="版本名称">{{ selected.versionName }} · #{{ selected.versionCode }}</NDescriptionsItem>
          <NDescriptionsItem label="最低支持版本码">{{ selected.minimumVersionCode }}</NDescriptionsItem>
          <NDescriptionsItem label="状态">{{ states[selected.status].label }}</NDescriptionsItem>
          <NDescriptionsItem label="首次发布（UTC）">{{ selected.publishTime ?? '—' }}</NDescriptionsItem>
          <NDescriptionsItem label="分发目标"><span class="wrap">{{ selected.fileName || selected.downloadUrl }}</span></NDescriptionsItem>
        </NDescriptions>
        <NAlert v-if="!allowFiles && selected.fileName" type="warning" class="section">
          附件分发授权已关闭，该版本不参与客户端更新。
        </NAlert>
        <h4>更新说明</h4>
        <div class="wrap">{{ selected.releaseNotes }}</div>
      </template>
    </NModal>
    <NModal v-model:show="showLinks" preset="card" :title="platform.label + ' · 客户端更新地址'" class="release-dialog">
      <NAlert v-if="!publicEnabled" type="warning">公开分发授权已关闭</NAlert>
      <template v-else>
        <NText depth="3">版本码低于当前发行版的最低支持版本码时，客户端会收到强制更新标识。</NText>
        <div class="section address">
          <label for="client-version">客户端版本码</label>
          <NInputNumber v-model:value="clientVersion" :min="0" :max="2147483647" :precision="0" placeholder="0" />
        </div>
        <div v-for="link in links" :key="link.label" class="section">
          <h4>{{ link.label }}</h4>
          <div class="address">
            <NInput :value="link.value" type="textarea" :autosize="true" readonly />
            <NButton secondary @click="copyLink(link.value)">
              <template #icon><AppIcon name="copy" /></template>复制
            </NButton>
          </div>
        </div>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.releases { display: grid; gap: 12px; grid-template-columns: minmax(0, 1fr); }
.release-dialog { width: min(620px, calc(100vw - 32px)); max-height: 90dvh; overflow-y: auto; }
.section { margin-top: 18px; }
.address { display: flex; align-items: center; gap: 12px; }
.wrap { overflow-wrap: anywhere; white-space: pre-wrap; }
h4 { margin-bottom: 8px; }
</style>
