<script setup lang="ts">
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import { useDictDataRedirect } from './hooks/useDictDataRedirect'

useDictDataRedirect()
</script>

<template>
  <PageLoading aria-label="正在打开字典管理" />
</template>
