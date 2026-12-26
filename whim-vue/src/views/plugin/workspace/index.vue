<script setup lang="ts">
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import PluginPage from './components/PluginPage.vue'
import { useWorkspace } from './hooks/useWorkspace'

const { workspace, pluginId, pageKey, error, reloadWorkspace } = useWorkspace()
</script>

<template>
  <div class="workspace">
    <n-alert v-if="error" type="warning">
      {{ error }}
      <n-button text type="primary" @click="reloadWorkspace">重新加载插件</n-button>
    </n-alert>
    <PluginPage v-else-if="workspace" :key="workspace.activation + ':' + pageKey" :page-key="pageKey"
      :plugin-id="pluginId" :workspace="workspace" @reload="reloadWorkspace" />
    <PageLoading v-else />
  </div>
</template>
