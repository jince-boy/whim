<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import SecurityEventDetail from './components/SecurityEventDetail.vue'
import { useSecurityEvent } from './hooks/useSecurityEvent'
const { createIcon } = useIcon()
const {
  form, registerTable, ruleOptions, canView, canViewBans, canClean, selected, showDetail,
  detail, openBan, confirmClearHistory, submittedQuery, loadingRules, loadRuleOptions,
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
    <n-modal v-model:show="showDetail" preset="card" title="安全事件详情" style="width: min(680px, 94vw)">
      <SecurityEventDetail v-if="selected && detail" :event="selected" :detail="detail" />
      <template v-if="canViewBans && selected?.actionType === 'BLOCK'" #footer>
        <n-button type="info" secondary @click="openBan">查看关联封禁</n-button>
      </template>
    </n-modal>
  </div>
</template>

<style scoped>
:deep(.event-disposition) {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  column-gap: 8px;
  font-variant-numeric: tabular-nums;
}

:deep(.event-disposition strong) {
  font-weight: 600;
}

:deep(.event-supplement) {
  flex-basis: 100%;
  font-size: 13px;
}
</style>
