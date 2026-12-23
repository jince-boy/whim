<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { useDictStore } from '@/stores/modules/dict'

const props = defineProps<{ enabled: boolean }>()
const dictionary = useDictStore()
const status = computed(() => dictionary.getDictData('sys_common_status', props.enabled ? 0 : 1))
</script>

<template>
  <n-text class="plugin-status" :type="props.enabled ? status.listClass : 'default'">
    <AppIcon :name="props.enabled ? 'circle-check' : 'circle-pause'" :size="16" />
    {{ status.label }}
  </n-text>
</template>

<style scoped>
.plugin-status {
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 5px;
  font-size: 13px;
  font-weight: var(--font-weight);
}
</style>
