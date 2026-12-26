<script setup lang="ts">
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import { usePluginPage } from '../hooks/usePluginPage'
import type { Workspace } from '../hooks/types'

const props = defineProps<{ pluginId: string; pageKey: string; workspace: Workspace }>()
const emit = defineEmits<{ reload: [] }>()
const { error, loading, nativePage } = usePluginPage(props)
</script>

<template>
  <div class="application">
    <n-alert v-if="error" type="warning">
      {{ error }}
      <n-button text type="primary" @click="emit('reload')">重新加载插件</n-button>
    </n-alert>
    <template v-else>
      <PageLoading v-if="loading" />
      <div ref="container" class="plugin-page whim-plugin-root" :aria-busy="loading" :data-plugin-id="pluginId">
        <n-message-provider v-if="nativePage">
          <component :is="nativePage" />
        </n-message-provider>
      </div>
    </template>
  </div>
</template>

<style scoped>
.application { display: flex; flex-direction: column; min-width: 0; gap: 12px; }
.plugin-page { min-width: 0; }
</style>
