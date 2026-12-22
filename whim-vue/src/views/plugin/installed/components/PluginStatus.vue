<script setup lang="ts">
import { computed } from 'vue'
import { useDictStore } from '@/stores/modules/dict'

const props = defineProps<{ enabled: boolean }>()
const dictionary = useDictStore()
const status = computed(() => dictionary.getDictData('sys_common_status', props.enabled ? 0 : 1))
</script>

<template>
  <n-tag round :bordered="false" size="small" :type="status.listClass">
    <span class="status-dot" />{{ status.label }}
  </n-tag>
</template>

<style scoped>
.status-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  background: currentColor;
  border-radius: 50%;
  margin: 0 6px 2px 2px;
}
</style>
