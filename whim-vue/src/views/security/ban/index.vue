<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import { useSecurityBan } from './hooks/useSecurityBan'
import { banStatusLabels, scopeLabels } from './hooks/types'
const { createIcon } = useIcon()
const { canView, canAdd, canViewEvent, registerTable, form, statusOptions, selected, showDetail, openAdd, openEvent } = useSecurityBan()
</script>
<template>
  <div>
    <DataTable v-if="canView" @register="registerTable">
      <template #search>
        <n-form-item-gi label="IP / 网段"><n-input v-model:value="form.address" clearable /></n-form-item-gi>
        <n-form-item-gi label="状态"><n-select v-model:value="form.status" :options="statusOptions" clearable /></n-form-item-gi>
        <n-form-item-gi label="关联事件"><n-input v-model:value="form.eventId" clearable /></n-form-item-gi>
      </template>
      <template #toolbarBefore>
        <n-button v-if="canAdd" type="primary" :render-icon="createIcon('plus')" @click="openAdd">手动封禁</n-button>
      </template>
    </DataTable>
    <n-card v-else><n-empty description="暂无封禁记录查询权限" /></n-card>
    <n-modal v-model:show="showDetail" preset="card" title="封禁详情" style="width: min(560px, 94vw)">
      <n-descriptions v-if="selected" label-placement="left" :column="1" bordered>
        <n-descriptions-item label="IP / 网段">{{ selected.address }}</n-descriptions-item>
        <n-descriptions-item label="作用范围">{{ scopeLabels[selected.entryScope] }}</n-descriptions-item>
        <n-descriptions-item label="状态">{{ banStatusLabels[selected.status] }}</n-descriptions-item>
        <n-descriptions-item label="封禁原因">{{ selected.reason }}</n-descriptions-item>
        <n-descriptions-item label="封禁人">{{ selected.eventId ? '自动策略' : selected.createBy }}</n-descriptions-item>
        <n-descriptions-item label="生效时间">{{ selected.createTime }}</n-descriptions-item>
        <n-descriptions-item label="原定到期">{{ selected.expiresAt }}</n-descriptions-item>
        <n-descriptions-item v-if="selected.releasedAt" label="解封时间">{{ selected.releasedAt }}</n-descriptions-item>
        <n-descriptions-item v-if="selected.releasedBy" label="解封人编号">{{ selected.releasedBy }}</n-descriptions-item>
        <n-descriptions-item v-if="selected.releaseReason" label="解封原因">{{ selected.releaseReason }}</n-descriptions-item>
      </n-descriptions>
      <template v-if="selected?.eventId && canViewEvent" #footer>
        <n-button type="info" secondary @click="openEvent">查看触发事件</n-button>
      </template>
    </n-modal>
  </div>
</template>
