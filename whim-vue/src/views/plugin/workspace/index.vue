<script setup lang="ts">
import PluginTable from './components/PluginTable.vue'
import { useWorkspace } from './hooks/useWorkspace'

const { pluginId, workspace, error } = useWorkspace()
</script>

<template>
  <div>
    <n-alert v-if="error" type="warning">{{ error }}</n-alert>
    <PluginTable v-else-if="workspace?.page" :key="pluginId" :plugin-id="pluginId" :page="workspace.page"
      :operations="workspace.operations" :grants="workspace.grants" />
    <n-spin v-else />
  </div>
</template>
