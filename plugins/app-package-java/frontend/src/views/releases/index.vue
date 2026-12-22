<script setup lang="ts">
import { NEmpty, NFormItemGi, NInput, NSelect } from 'naive-ui'
import { DataTable } from '@whim/plugin-sdk'
import { useRelease } from './hooks/useRelease'
import { platforms, statuses } from './hooks/types'
import UpdateLinks from './components/UpdateLinks.vue'

const { registerTable, form, openDraft } = useRelease()
</script>

<template>
  <div class="releases">
    <DataTable @register="registerTable" @add="openDraft()">
      <template #search>
        <n-form-item-gi label="版本名称" path="versionName">
          <n-input v-model:value="form.versionName" maxlength="64" clearable placeholder="搜索版本名称" />
        </n-form-item-gi>
        <n-form-item-gi label="发布平台" path="platform">
          <n-select v-model:value="form.platform" :options="platforms" clearable placeholder="全部平台" />
        </n-form-item-gi>
        <n-form-item-gi label="状态" path="status">
          <n-select v-model:value="form.status" :options="statuses" clearable placeholder="全部状态" />
        </n-form-item-gi>
      </template>
      <template #toolbarExtra><UpdateLinks /></template>
      <template #empty><n-empty description="没有匹配的软件包，请调整筛选条件或新增版本" /></template>
    </DataTable>
  </div>
</template>

<style scoped>
.releases {
  min-width: 0;
  padding: 12px;
}
.releases :deep(.release-actions) {
  display: flex;
  align-items: center;
  gap: 6px;
}
</style>
