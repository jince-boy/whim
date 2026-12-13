<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import defaultLogo from '@/assets/images/logo.png'
import systemSetting from '@/config/SystemSetting'

const failed = ref(false)
watch(() => systemSetting.logoFileId, () => { failed.value = false })
const customLogo = computed(() => systemSetting.logoFileId && !failed.value
  ? `${import.meta.env.VITE_API_BASE_URL}/system/config/siteLogo?id=${encodeURIComponent(systemSetting.logoFileId)}`
  : '')
</script>

<template>
  <img :src="customLogo || defaultLogo" :alt="systemSetting.title" @error="failed = true" />
</template>

<style scoped>
img {
  object-fit: contain;
  flex-shrink: 0;
}
</style>
