<script setup lang="ts">
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import { useJavaWorkspace } from '../hooks/useJavaWorkspace'
import type { JavaWorkspace } from '../hooks/types'

const props = defineProps<{ pluginId: string; workspace: JavaWorkspace }>()
const emit = defineEmits<{ reload: [] }>()
const { page, choices, error, loading, nativePage } = useJavaWorkspace(props)
</script>

<template>
  <div class="application">
    <n-alert v-if="error" type="warning">
      {{ error }}
      <n-button text type="primary" @click="emit('reload')">重新加载插件</n-button>
    </n-alert>
    <n-empty v-else-if="!choices.length" description="该插件仅提供后端操作，没有登记前端页面" />
    <template v-else>
      <n-tabs v-if="choices.length > 1" v-model:value="page" type="line">
        <n-tab v-for="choice in choices" :key="choice.value" :name="choice.value">{{ choice.label }}</n-tab>
      </n-tabs>
      <PageLoading v-if="loading" />
      <div ref="container" class="plugin-page whim-plugin-root" :aria-busy="loading" :data-plugin-id="pluginId">
        <n-message-provider v-if="nativePage">
          <component :is="nativePage" :key="page" />
        </n-message-provider>
      </div>
    </template>
  </div>
</template>

<style scoped>
.application { display: flex; flex-direction: column; min-width: 0; gap: 12px; }
.plugin-page { min-width: 0; }
</style>
