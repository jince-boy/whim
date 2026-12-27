<script setup lang="ts">
import {
  NAlert, NButton, NCard, NDataTable, NDescriptions, NDescriptionsItem, NDrawer, NDrawerContent,
  NEmpty, NFlex, NInput, NInputNumber, NModal, NPagination, NSelect, NText,
} from 'naive-ui'
import { AppIcon } from '@whim/plugin-sdk'
import ReleaseForm from './form.vue'
import ClientGuide from './components/ClientGuide.vue'
import { channels, fileSize, platforms, platformName, states } from './hooks/types'
import { useReleases } from './hooks/useReleases'

const {
  can, loading, saving, rows, columns, error, page, size, total, platform, channel, status, keyword,
  refresh, search, reset, appCode, currentApp, applicationOptions, loadingApplications,
  openApplication, showEditor, editing, openEditor,
  saveDraft, detail, integration, expanding, percent, expand,
} = useReleases()
</script>

<template>
  <div class="packages">
    <NCard size="small">
      <NFlex justify="space-between" align="center" :size="14">
        <NFlex align="center" :size="12" class="application-bar">
          <div class="application-picker">
            <NText strong>当前应用</NText>
            <NSelect v-if="can('applications')" v-model:value="appCode" filterable aria-label="当前应用"
              placeholder="按名称或标识搜索" :options="applicationOptions" :loading="loadingApplications"
              :disabled="loadingApplications" @update:value="reset" />
            <NText v-else>默认应用</NText>
          </div>
          <NFlex v-if="can('applications')" :size="8">
            <NButton v-if="can('addApp')" secondary type="primary" :disabled="loadingApplications" @click="openApplication()">
              <template #icon><AppIcon name="plus" /></template>新增应用
            </NButton>
            <NButton v-if="currentApp && can('updateApp')" :disabled="loadingApplications" @click="openApplication(currentApp)">
              <template #icon><AppIcon name="pencil" /></template>修改应用
            </NButton>
          </NFlex>
        </NFlex>
        <NFlex>
          <NButton @click="integration = true"><template #icon><AppIcon name="code-xml" /></template>客户端接入</NButton>
          <NButton v-if="can('add')" type="primary" @click="openEditor()">
            <template #icon><AppIcon name="plus" /></template>新增版本
          </NButton>
        </NFlex>
      </NFlex>
    </NCard>

    <NCard size="small">
      <div class="filters">
        <NInput v-model:value="keyword" clearable :maxlength="64" placeholder="搜索版本名称" @keyup.enter="search" @clear="search">
          <template #prefix><AppIcon name="search" /></template>
        </NInput>
        <NSelect v-model:value="platform" :options="platforms" clearable placeholder="全部平台" @update:value="refresh()" />
        <NSelect v-model:value="channel" :options="channels" clearable placeholder="全部渠道" @update:value="refresh()" />
        <NSelect v-model:value="status" :options="states" clearable placeholder="全部状态" @update:value="refresh()" />
        <NFlex :wrap="false">
          <NButton type="primary" secondary @click="search">查询</NButton>
          <NButton @click="reset">重置</NButton>
        </NFlex>
      </div>
      <NAlert v-if="error" type="error">{{ error }}　<NButton text @click="refresh()">重新加载</NButton></NAlert>
      <NDataTable v-else :columns="columns" :data="rows" :loading="loading" :scroll-x="880"
        :row-key="row => row.id" :single-line="false" :bordered="false">
        <template #empty>
          <NEmpty v-if="!loading" description="暂无符合条件的版本">
            <template #icon><AppIcon name="package-open" :size="40" /></template>
          </NEmpty>
        </template>
      </NDataTable>
      <NFlex v-if="total" class="pager" justify="space-between" align="center">
        <NText depth="3">共 {{ total }} 个版本</NText>
        <NPagination v-model:page="page" v-model:page-size="size" :item-count="total" :page-sizes="[10, 20, 50, 100]"
          show-size-picker :page-slot="5" @update:page="refresh" @update:page-size="refresh()" />
      </NFlex>
    </NCard>

    <NModal v-model:show="showEditor" preset="card" style="width: min(760px, 94vw); max-height: calc(100dvh - 32px)"
      :title="(editing ? '编辑草稿' : '新增版本') + ' · ' + (currentApp?.name ?? appCode)"
      :mask-closable="false" :closable="!saving" :close-on-esc="!saving" :segmented="{ footer: true }"
      content-style="min-height: 0; overflow-y: auto" footer-style="padding: 14px 24px">
      <ReleaseForm ref="editor" :initial-model="editing" :platform="platform ?? undefined" :channel="channel ?? undefined" />
      <template #footer>
        <NFlex justify="end">
          <NButton :disabled="saving" @click="showEditor = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="saveDraft">保存草稿</NButton>
        </NFlex>
      </template>
    </NModal>

    <NDrawer v-model:show="integration" width="min(600px, 100vw)">
      <NDrawerContent title="客户端接入" closable>
        <ClientGuide :app-code="appCode" :platform="platform ?? undefined" :channel="channel ?? undefined" />
      </NDrawerContent>
    </NDrawer>

    <NModal :show="!!detail" preset="card" title="版本详情" style="width: min(560px, 94vw)" @update:show="detail = undefined">
      <NDescriptions v-if="detail" label-placement="top" :column="2" bordered>
        <NDescriptionsItem label="版本">{{ detail.versionName }}（{{ detail.versionCode }}）</NDescriptionsItem>
        <NDescriptionsItem label="平台与渠道">{{ platformName(detail.platform) }} · {{ detail.channel === 'stable' ? '正式版' : '测试版' }}</NDescriptionsItem>
        <NDescriptionsItem label="最低支持版本码">{{ detail.minimumVersionCode }}{{ detail.minimumVersionCode ? '（低于此版本强制更新）' : '（可选更新）' }}</NDescriptionsItem>
        <NDescriptionsItem label="发布比例">{{ detail.rollout }}%</NDescriptionsItem>
        <NDescriptionsItem label="首次上架时间（UTC）" :span="2">{{ detail.publishedAt || '尚未上架' }}</NDescriptionsItem>
        <NDescriptionsItem label="安装包" :span="2">
          <div class="content">{{ detail.externalUrl || detail.fileName + ' · ' + fileSize(detail.fileSize) }}</div>
        </NDescriptionsItem>
        <NDescriptionsItem label="更新说明" :span="2"><div class="content">{{ detail.releaseNotes }}</div></NDescriptionsItem>
      </NDescriptions>
    </NModal>

    <NModal :show="!!expanding" preset="card" title="扩大灰度范围" style="width: min(400px, 94vw)"
      :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @update:show="expanding = undefined">
      <NFlex v-if="expanding" vertical>
        <NText>{{ expanding.versionName }} 当前已发布 {{ expanding.rollout }}%，扩大后不可缩小。</NText>
        <NInputNumber v-model:value="percent" :precision="0" :min="expanding.rollout + 1" :max="100">
          <template #suffix>%</template>
        </NInputNumber>
        <NButton type="primary" :loading="saving" :disabled="!percent || percent <= expanding.rollout" @click="expand">确认扩大</NButton>
      </NFlex>
    </NModal>
  </div>
</template>

<style scoped>
.packages { display: grid; gap: 14px; min-width: 0; grid-template-columns: minmax(0, 1fr); }
.application-bar { min-width: 0; }
.application-picker { display: flex; gap: 12px; align-items: center; min-width: 0; max-width: 100%; }
.application-picker > :first-child { flex: none; }
.application-picker :deep(.n-select) { width: 280px; min-width: 0; }
.filters { display: grid; grid-template-columns: minmax(170px, 1.6fr) repeat(3, minmax(125px, 1fr)) auto; gap: 12px; margin: 4px 0 18px; }
.pager { margin-top: 16px; overflow-x: auto; }
.content { white-space: pre-wrap; overflow-wrap: anywhere; max-height: 42vh; overflow: auto; }
@media (max-width: 1100px) {
  .filters { grid-template-columns: repeat(auto-fit, minmax(min(162px, 100%), 1fr)); }
}
</style>
