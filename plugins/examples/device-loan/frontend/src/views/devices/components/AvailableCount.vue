<script setup lang="ts">
import { NText } from 'naive-ui'
import { useAvailableCount } from '../hooks/useDevice'

const props = defineProps<{ refresh: number }>()
const { count, error } = useAvailableCount(() => props.refresh)
</script>

<template>
  <div aria-live="polite">
    <n-text v-if="error" type="error">{{ error }}</n-text>
    <n-text v-else depth="2">可领用总数 {{ count ?? '…' }}</n-text>
  </div>
</template>
