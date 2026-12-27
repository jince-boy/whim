<script setup lang="ts">
import { computed, ref } from 'vue'
import { NButton, NFlex, NInput, NInputNumber, NSelect, NText } from 'naive-ui'
import { usePluginContext } from '@whim/plugin-sdk'
import { copyText } from '../hooks/clipboard'
import { platforms, channels } from '../hooks/types'

const props = defineProps<{ appCode: string; platform?: string; channel?: string }>()
const context = usePluginContext()
const selected = ref(props.platform ?? 'ANDROID')
const track = ref(props.channel ?? 'stable')
const version = ref<number | null>(0)
const bucket = ref<number | null>(99)
const address = computed(() => {
  const target = new URL('query', context.value.publicBase)
  target.search = new URLSearchParams({
    pluginId: 'appPackage', operation: 'checkUpdate', appCode: props.appCode,
    platform: selected.value, channel: track.value, versionCode: String(version.value ?? 0),
    bucket: String(bucket.value ?? 99),
  }).toString()
  return target.href
})
const example = computed(() => [
  'const endpoint = ' + JSON.stringify(address.value),
  'const response = await fetch(endpoint)',
  'const { code, message, data } = await response.json()',
  'if (!response.ok || code !== 200) throw new Error(message)',
  'if (data.updateAvailable) {',
  '  const url = new URL(data.downloadUrl, endpoint).href',
  '  console.log(data.versionName, data.forceUpdate, url)',
  '}',
].join('\n'))

</script>

<template>
  <div class="guide">
    <NText>应用标识　{{ appCode }}</NText>
    <div class="pair">
      <label>客户端平台<NSelect v-model:value="selected" :options="platforms" /></label>
      <label>渠道<NSelect v-model:value="track" :options="channels" /></label>
      <label>当前版本码<NInputNumber v-model:value="version" :min="0" :max="2147483647" :precision="0" /></label>
      <label>灰度分组<NInputNumber v-model:value="bucket" :min="0" :max="99" :precision="0" /></label>
    </div>
    <NText depth="3">客户端首次启动时随机生成 0–99 的整数并持久保存。分组小于发布比例时可见该版本，省略分组仅接收全量发布。测试渠道同样公开。</NText>
    <NFlex justify="space-between"><strong>检查更新 · GET</strong><NButton text type="primary" @click="copyText(address)">复制地址</NButton></NFlex>
    <NInput readonly type="textarea" :value="address" :autosize="{ minRows: 2 }" />
    <NFlex justify="space-between"><strong>JavaScript 接入示例</strong><NButton text type="primary" @click="copyText(example)">复制代码</NButton></NFlex>
    <pre>{{ example }}</pre>
    <NText depth="3">使用实际客户端版本码替换示例值。forceUpdate 为 true 时应要求更新。请相对检查地址解析 downloadUrl，下载返回 404 时重新检查版本。</NText>
  </div>
</template>

<style scoped>
.guide { display: grid; gap: 16px; line-height: 1.65; }
.pair { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
label { display: grid; gap: 6px; }
pre { margin: 0; padding: 14px; background: var(--n-color-modal, rgba(128,128,128,.09)); border-radius: 8px; font-size: 13px; white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
