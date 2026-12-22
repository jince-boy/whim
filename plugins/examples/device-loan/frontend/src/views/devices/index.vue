<script setup lang="ts">
import { NEmpty } from 'naive-ui'
import { useUserStore } from '@whim/plugin-sdk'
import DeviceTable from './components/DeviceTable.vue'
import AvailableCount from './components/AvailableCount.vue'

const user = useUserStore()
</script>

<template>
  <div class="device-page">
    <DeviceTable v-if="user.hasPermission('plugin:deviceLoan:page')" />
    <AvailableCount v-else-if="user.hasPermission('plugin:deviceLoan:available')" :refresh="0" />
    <n-empty v-else description="当前账号没有设备查看权限" />
  </div>
</template>

<style scoped>
.device-page {
  min-width: 0;
  padding: 12px;
}
</style>
