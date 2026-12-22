<script setup lang="ts">
import { NAlert, NButton } from 'naive-ui'
import { DataTable, useUserStore } from '@whim/plugin-sdk'
import { useDevice } from '../hooks/useDevice'
import AvailableCount from './AvailableCount.vue'

const user = useUserStore()
const { registerTable, openAddDialog, error, loadDepartments, refresh } = useDevice()
</script>

<template>
  <div class="device-table">
    <n-alert v-if="error" type="warning">
      {{ error }}
      <n-button text type="primary" @click="loadDepartments">重新加载部门</n-button>
    </n-alert>
    <DataTable @register="registerTable" @add="openAddDialog">
      <template #toolbarExtra>
        <AvailableCount
          v-if="user.hasPermission('plugin:deviceLoan:available')"
          :refresh="refresh"
        />
      </template>
    </DataTable>
  </div>
</template>

<style scoped>
.device-table {
  display: grid;
  gap: 12px;
  grid-template-columns: minmax(0, 1fr);
}
</style>
