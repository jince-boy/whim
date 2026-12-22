<script setup lang="ts">
import { computed, ref } from 'vue'
import { NButton, NFormItem, NInput, NInputNumber, NModal, NSelect, NSpace, NText, useMessage } from 'naive-ui'
import { usePluginContext } from '@whim/plugin-sdk'
import { platforms, type Platform } from '../hooks/types'

const context = usePluginContext()
const open = ref(false)
const platform = ref<Platform>('ANDROID')
const version = ref<number | null>(0)
const message = useMessage()
const links = computed(() => {
  const base = context.value.publicBase
  if (!base) return []
  const params = '&platform=' + platform.value
  return [
    { name: '检查更新', url: base + 'query?pluginId=appPackage&operation=checkUpdate' + params + '&versionCode=' + (version.value ?? 0) },
    { name: '当前版本下载', url: base + 'download?pluginId=appPackage&operation=download' + params },
  ]
})

async function copy(url: string) {
  try {
    await navigator.clipboard.writeText(url)
    message.success('地址已复制')
  } catch {
    message.info('浏览器限制了剪贴板访问，请在地址框中全选并复制')
  }
}
</script>

<template>
  <div v-if="links.length">
    <n-button @click="open = true">更新地址</n-button>
    <n-modal v-model:show="open" preset="card" title="客户端更新地址" style="width: min(620px, 94vw)">
      <n-space vertical>
        <n-space>
          <n-form-item label="发布平台"><n-select v-model:value="platform" :options="platforms" style="width: 144px" /></n-form-item>
          <n-form-item label="客户端版本码">
            <n-input-number v-model:value="version" :min="0" :max="2147483647" :precision="0" />
          </n-form-item>
        </n-space>
        <n-form-item v-for="link in links" :key="link.name" :label="link.name">
          <n-input readonly :value="link.url" />
          <n-button @click="copy(link.url)">复制</n-button>
        </n-form-item>
        <n-text depth="3">地址始终指向所选平台已上架的最高版本，尚未上架时下载返回 404。</n-text>
      </n-space>
    </n-modal>
  </div>
</template>
