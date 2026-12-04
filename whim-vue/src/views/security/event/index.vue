<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import { useSecurityEvent } from './hooks/useSecurityEvent'
const { createIcon } = useIcon()
const {
  form, registerTable, ruleOptions, canView, canViewBans, canClean, selected, showDetail,
  restrictionDisplay, actionLabel, openBan, confirmClearHistory, submittedQuery, loadingRules, loadRuleOptions,
} = useSecurityEvent()
</script>
<template>
  <div>
    <DataTable v-if="canView" @register="registerTable">
      <template #search>
        <n-form-item-gi label="首次来源 IP"><n-input v-model:value="form.ipAddress" clearable /></n-form-item-gi>
        <n-form-item-gi label="命中策略">
          <n-select v-model:value="form.ruleCode" :options="ruleOptions" :loading="loadingRules" clearable @update:show="loadRuleOptions" />
        </n-form-item-gi>
        <n-form-item-gi label="事件编号"><n-input v-model:value="form.id" clearable /></n-form-item-gi>
      </template>
      <template #toolbarBefore>
        <n-button v-if="canClean" secondary type="error" :render-icon="createIcon('trash-2')" @click="confirmClearHistory">
          清空历史记录
        </n-button>
      </template>
      <template v-if="submittedQuery.id" #empty>
        <n-empty description="未找到匹配的安全事件，记录可能已清理" />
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
        <n-descriptions-item label="当时处置">{{ actionLabel(selected) }}</n-descriptions-item>
        <n-descriptions-item label="本次风控状态">{{ restrictionDisplay(selected).label }}</n-descriptions-item>
        <n-descriptions-item v-if="selected.restrictionStatus !== 'NONE'" label="原定到期时间">
          {{ selected.restrictionExpiresAt ?? '未记录' }}
        </n-descriptions-item>
        <n-descriptions-item v-if="selected.releasedAt" label="实际解封时间">{{ selected.releasedAt }}</n-descriptions-item>
      </n-descriptions>
      <template v-if="canViewBans && selected?.actionType === 'BLOCK'" #footer>
        <n-button type="info" secondary @click="openBan">查看关联封禁</n-button>
      </template>
    </n-modal>
  </div>
</template>
