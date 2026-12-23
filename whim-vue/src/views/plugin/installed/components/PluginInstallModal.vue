<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { formatFileSize } from '@/utils/file'
import type { InstallSource } from '../hooks/types'
import { usePluginInstall } from '../hooks/usePluginInstall'
import PluginIdentity from './PluginIdentity.vue'
import PluginDropzone from './PluginDropzone.vue'

const source = defineModel<InstallSource | null>({ required: true })
const emit = defineEmits<{ installed: [id: string] }>()
const { visible, file, plugin, phase, error, acceptRisk, canInstall, install } = usePluginInstall(source, emit)
</script>

<template>
  <n-modal
    v-model:show="visible"
    preset="card"
    style="width: min(500px, calc(100vw - 28px)); max-height: calc(100dvh - 32px); border-radius: 14px"
    :title="plugin ? '安装官方插件' : '安装第三方插件'"
    :bordered="false"
    :closable="!phase"
    :mask-closable="!phase"
    :close-on-esc="!phase"
    header-style="padding: 20px 24px 16px"
    content-style="padding: 0 24px; min-height: 0; overflow-y: auto"
    footer-style="padding: 20px 24px"
    @after-leave="source = null"
  >
    <n-el class="install-body">
      <template v-if="plugin">
        <PluginIdentity :plugin="plugin" />
        <n-text v-if="plugin.description" depth="2">{{ plugin.description }}</n-text>
        <div class="checksum">
          <n-text depth="3"><AppIcon name="shield-check" /> SHA-256</n-text>
          <code>{{ plugin.sha256 }}</code>
        </div>
      </template>
      <div v-else-if="file" class="selected-file">
        <n-text type="primary"><AppIcon name="file-archive" :size="28" /></n-text>
        <div class="file-info">
          <n-ellipsis>{{ file.name }}</n-ellipsis>
          <n-text depth="3">{{ formatFileSize(file.size) }}</n-text>
        </div>
        <n-button secondary :disabled="!!phase" @click="source = 'local'">
          <template #icon><AppIcon name="replace" /></template>
          重选
        </n-button>
      </div>
      <PluginDropzone v-else @select="source = $event" />
      <n-alert v-if="file" title="第三方插件运行风险" type="warning">
        启用后，插件代码将在管理后台和服务器主进程中执行，可能访问系统数据、登录环境和服务器资源，影响所有用户。
        <div class="risk-consent">
          <n-checkbox v-model:checked="acceptRisk" :disabled="!!phase">我信任此安装包的来源，了解并接受运行风险</n-checkbox>
        </div>
      </n-alert>
      <n-alert v-if="error" type="error">{{ error }}</n-alert>
      <n-flex v-else-if="phase" align="center" role="status">
        <n-spin :size="16" />
        {{ phase === 'download' ? '正在下载并校验插件包…' : '正在安装插件…' }}
      </n-flex>
      <n-text v-else depth="3">安装后需单独授权并启用。</n-text>
    </n-el>
    <template #footer>
      <n-flex justify="end" :size="8">
        <n-button :disabled="!!phase" @click="visible = false">取消</n-button>
        <n-button type="primary" class="whim-button--with-icon" :disabled="!canInstall" :loading="!!phase" @click="install">
          <template #icon><AppIcon name="download" /></template>
          确认安装
        </n-button>
      </n-flex>
    </template>
  </n-modal>
</template>

<style scoped>
.risk-consent { margin-top: 12px; }

.install-body, .file-info {
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow-wrap: anywhere;
}

.selected-file, .checksum {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 16px;
  border-radius: 8px;
  background: var(--action-color);
}

.file-info {
  flex: 1;
  min-width: 0;
  gap: 2px;
}

.checksum {
  flex-direction: column;
  align-items: stretch;
  gap: 6px;
}
</style>
