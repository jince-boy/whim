<script setup lang="ts">
import { useWorkspace } from './hooks/useWorkspace'

const { pluginId, workspace, nativePage, error } = useWorkspace()
</script>

<template>
  <div>
    <n-alert v-if="error" type="warning">{{ error }}</n-alert>
    <component v-else-if="workspace && nativePage" :is="nativePage" :key="workspace.revision"
      :plugin-id="pluginId" :workspace="workspace" />
    <n-spin v-else />
  </div>
</template>
