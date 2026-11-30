<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { request, RequestMethod } from '@/api'

const props = defineProps<{ pluginId?: string }>()
const route = useRoute()
const id = computed(() => props.pluginId || String(route.path.split('/').pop() || ''))
const frame = useTemplateRef<HTMLIFrameElement>('frame')
const html = ref('')
const error = ref('')
let controller: AbortController | undefined
let port: MessagePort | undefined
const connectedFrames = new WeakSet<HTMLIFrameElement>()
let operations: string[] = []
let grants: string[] = []
const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; script-src \'unsafe-inline\'; style-src \'unsafe-inline\'; img-src data:; connect-src \'none\'; form-action \'none\'; base-uri \'none\'; frame-src \'none\'">'

watch(id, async pluginId => {
  port?.close()
  controller?.abort()
  const active = new AbortController()
  controller = active
  html.value = ''
  error.value = ''
  try {
    const response = await request<{ html: string; operations: string[]; grants: string[] }>(
      '/system/plugin/workspace', RequestMethod.GET, { params: { pluginId }, signal: active.signal },
    )
    if (active.signal.aborted) return
    if (response.code !== 200) throw new Error(response.message)
    operations = response.data.operations
    grants = response.data.grants
    html.value = '<!doctype html>' + policy + response.data.html.replace(/^\s*<!doctype html>/i, '')
  } catch (cause) {
    if (!active.signal.aborted) error.value = cause instanceof Error ? cause.message : '插件页面加载失败'
  }
}, { immediate: true })

function connect() {
  port?.close()
  const target = frame.value?.contentWindow
  if (!target || !controller || !frame.value || connectedFrames.has(frame.value)) return
  connectedFrames.add(frame.value)
  const channel = new MessageChannel()
  const pluginId = id.value
  const signal = controller.signal
  const session = channel.port1
  port = session
  session.onmessage = async event => {
    const { key, operation, input, file } = event.data ?? {}
    if (typeof key !== 'number' || typeof operation !== 'string') return
    try {
      if (!operations.includes(operation)) throw new Error('没有该操作权限')
      const command = { pluginId, operation, input }
      let response
      if (file instanceof File) {
        if (!grants.includes('plugin.files')) throw new Error('插件未获附件授权')
        const body = new FormData()
        body.append('command', new Blob([JSON.stringify(command)], { type: 'application/json' }))
        body.append('file', file)
        response = await request('/system/plugin/upload', RequestMethod.POST, { data: body, signal, timeout: 120000 })
      } else {
        response = await request('/system/plugin/invoke', RequestMethod.POST, { data: command, signal })
      }
      if (response.code !== 200) throw new Error(response.message)
      session.postMessage({ key, data: response.data })
    } catch (cause) {
      if (!signal.aborted) session.postMessage({ key, error: cause instanceof Error ? cause.message : '插件操作失败' })
    }
  }
  const api = new URL((import.meta.env.VITE_API_BASE_URL || '/').replace(/\/?$/, '/'), location.origin)
  target.postMessage({ type: 'whim.connect', operations, grants, publicBase: new URL('pluginPublic/', api).href }, '*', [channel.port2])
}
onBeforeUnmount(() => { port?.close(); controller?.abort() })
</script>

<template>
  <n-alert v-if="error" type="error">{{ error }}</n-alert>
  <iframe v-else-if="html" ref="frame" title="插件工作区" sandbox="allow-scripts" referrerpolicy="no-referrer"
    :srcdoc="html" @load="connect" />
  <n-spin v-else />
</template>

<style scoped>
iframe { display: block; width: 100%; min-height: 76vh; border: 0; background: white; }
</style>
