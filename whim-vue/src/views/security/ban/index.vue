<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import { useSecurityBan } from './hooks/useSecurityBan'
const { createIcon } = useIcon()
const {
  canView, canAdd, canViewEvent, canClean, registerTable, form, statusOptions, selected,
  showDetail, openAdd, openEvent, confirmClearHistory, submittedQuery, banStatus, banSource, banExpiry,
} = useSecurityBan()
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
        <n-button v-if="canAdd" type="primary" :render-icon="createIcon('plus')" @click="openAdd">封禁 IP</n-button>
        <n-button v-if="canClean" secondary type="error" :render-icon="createIcon('trash-2')" @click="confirmClearHistory">
          清空历史记录
        </n-button>
      </template>
      <template v-if="submittedQuery.eventId" #empty>
        <n-empty description="未找到匹配的关联封禁，记录可能已清理" />
      </template>
    </DataTable>
    <n-card v-else><n-empty description="暂无封禁记录查询权限" /></n-card>
    <n-modal v-model:show="showDetail" preset="card" title="封禁详情" style="width: min(560px, 94vw)">
      <n-descriptions v-if="selected" label-placement="left" :column="1" bordered>
        <n-descriptions-item label="IP / 网段">{{ selected.address }}</n-descriptions-item>
        <n-descriptions-item label="状态">{{ banStatus(selected).label }}</n-descriptions-item>
        <n-descriptions-item label="封禁原因">{{ selected.reason }}</n-descriptions-item>
        <n-descriptions-item label="封禁来源">{{ banSource(selected) }}</n-descriptions-item>
        <n-descriptions-item v-if="selected.eventId == null" label="封禁人">{{ selected.createBy }}</n-descriptions-item>
        <n-descriptions-item label="生效时间">{{ selected.createTime }}</n-descriptions-item>
        <n-descriptions-item label="到期时间">{{ banExpiry(selected) }}</n-descriptions-item>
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
