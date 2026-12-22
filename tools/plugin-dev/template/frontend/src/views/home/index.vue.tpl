<script setup lang="ts">
import { ref } from 'vue'
import { NButton, NCard, NInputNumber, NSpace, NText } from 'naive-ui'
import { request, RequestMethod } from '@whim/plugin-sdk'

const cents = ref<number | null>(null)
const amount = ref('')
const busy = ref(false)
async function convert() {
  if (cents.value === null || busy.value) return
  busy.value = true
  try {
    const result = await request<number>('/amount/convert', RequestMethod.GET, { params: { cents: cents.value } })
    amount.value = result.code === 200 ? result.data + ' 元' : result.message
  } catch (error) {
    amount.value = error instanceof Error ? error.message : '换算失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <n-card title="金额换算">
    <n-space align="center">
      <n-input-number v-model:value="cents" :precision="0" placeholder="请输入金额（分）" />
      <n-button type="primary" :disabled="cents === null" :loading="busy" @click="convert">换算为元</n-button>
      <n-text aria-live="polite">{{ amount }}</n-text>
    </n-space>
  </n-card>
</template>
