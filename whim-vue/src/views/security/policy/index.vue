<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import { useSecurityPolicy } from './hooks/useSecurityPolicy'
const { registerTable, canView } = useSecurityPolicy()
</script>

<template>
  <div>
    <DataTable v-if="canView" @register="registerTable" />
    <n-card v-else><n-empty description="暂无防护策略查询权限" /></n-card>
  </div>
</template>
