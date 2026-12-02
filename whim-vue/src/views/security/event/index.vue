<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { actionLabels } from '../policy/hooks/types'
import { useSecurityEvent } from './hooks/useSecurityEvent'
const { form, registerTable, ruleOptions, canView, canViewBans, selected, showDetail, openBan } = useSecurityEvent()
</script>
<template>
  <div>
    <DataTable v-if="canView" @register="registerTable">
      <template #search>
        <n-form-item-gi label="首次来源 IP"><n-input v-model:value="form.ipAddress" clearable /></n-form-item-gi>
        <n-form-item-gi label="命中策略"><n-select v-model:value="form.ruleCode" :options="ruleOptions" clearable /></n-form-item-gi>
        <n-form-item-gi label="事件编号"><n-input v-model:value="form.id" clearable /></n-form-item-gi>
      </template>
    </DataTable>
    <n-card v-else><n-empty description="暂无安全事件查询权限" /></n-card>
    <n-modal v-model:show="showDetail" preset="card" title="安全事件详情" style="width: min(560px, 94vw)">
      <n-descriptions v-if="selected" label-placement="left" :column="1" bordered>
        <n-descriptions-item label="事件编号">{{ selected.id }}</n-descriptions-item>
        <n-descriptions-item label="触发条件">{{ selected.reason }}</n-descriptions-item>
        <n-descriptions-item label="首次来源 IP">{{ selected.ipAddress }}</n-descriptions-item>
        <n-descriptions-item label="首次涉及账号">{{ selected.username || '—' }}</n-descriptions-item>
        <n-descriptions-item label="首次触发">{{ selected.firstTime }}</n-descriptions-item>
        <n-descriptions-item label="最近触发">{{ selected.lastTime }}</n-descriptions-item>
        <n-descriptions-item label="累计命中">{{ selected.hitCount }}</n-descriptions-item>
        <n-descriptions-item label="当时处置">{{ actionLabels[selected.actionType] }}</n-descriptions-item>
      </n-descriptions>
      <template v-if="canViewBans && selected?.actionType === 'BLOCK'" #footer>
        <n-button type="info" secondary @click="openBan">查看关联封禁</n-button>
      </template>
    </n-modal>
  </div>
</template>
