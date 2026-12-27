<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { formatFileSize } from '@/utils/file'
import type { InstallSource } from '../hooks/types'
import { usePluginInstall } from '../hooks/usePluginInstall'
import PluginIdentity from './PluginIdentity.vue'
import PluginDropzone from './PluginDropzone.vue'

const source = defineModel<InstallSource | null>({ required: true })
const emit = defineEmits<{ installed: [id: string] }>()
const { visible, preview, migrations, inspecting, file, plugin, phase, error, acceptRisk, canInstall, install } = usePluginInstall(source, emit)
</script>

<template>
  <n-modal
    v-model:show="visible"
    preset="card"
    :style="{ width: plugin ? '680px' : '860px', maxWidth: 'calc(100vw - 28px)', maxHeight: 'calc(100dvh - 32px)',
      borderRadius: '14px', '--install-gutter': 'min(4vw, 24px)' }"
    :title="plugin ? '安装官方插件' : '安装第三方插件'"
    :bordered="false"
    :closable="!phase"
    :mask-closable="!phase"
    :close-on-esc="!phase"
    :segmented="{ footer: true }"
    header-style="padding: 20px var(--install-gutter) 16px"
    content-style="padding: 0 var(--install-gutter) 16px; min-height: 0; overflow-y: auto"
    footer-style="padding: 14px var(--install-gutter)"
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
      <n-flex v-if="inspecting" align="center"><n-spin :size="16" />正在核对归档和权限…</n-flex>
      <template v-if="preview">
        <section class="overview">
          <n-flex align="center" :size="8">
            <n-text strong>{{ preview.manifest.name }}</n-text>
            <n-tag size="small" :bordered="false">{{ preview.manifest.version }}</n-tag>
            <n-text depth="3">{{ preview.manifest.pluginId }}</n-text>
          </n-flex>
          <n-flex :size="[18, 4]">
            <n-text depth="2">作者 {{ preview.author || '未声明' }}</n-text>
            <n-text depth="2">{{ Object.keys(preview.manifest.pages ?? {}).length }} 个页面</n-text>
            <template v-if="preview.compatibility">
              <n-text depth="2">API {{ preview.compatibility.apiVersion }}</n-text>
              <n-text depth="2" v-if="preview.compatibility.minHostVersion || preview.compatibility.maxHostVersion">
                宿主版本 {{ preview.compatibility.minHostVersion || '不限' }} 至 {{ preview.compatibility.maxHostVersion || '不限' }}
              </n-text>
              <n-text v-else depth="2">宿主版本不限</n-text>
            </template>
          </n-flex>
        </section>
        <n-text v-if="preview.description">{{ preview.description }}</n-text>
        <n-text v-if="preview.current" type="info">当前运行 {{ preview.current.version }} 版，安装后需单独确认切换。</n-text>
        <section v-if="Object.keys(preview.manifest.capabilities).length">
          <h3>申请权限</h3>
          <dl class="permissions">
            <div v-for="(capability, code) in preview.manifest.capabilities" :key="code" class="permission">
              <dt>
                <n-tag size="small" :bordered="false" :type="capability.required ? 'info' : 'default'">
                  {{ capability.required ? '必需' : '可选' }}
                </n-tag>
                <n-text strong>{{ code }}</n-text>
                <n-text v-if="preview.current && !preview.current.capabilities?.[code]" type="warning">新增</n-text>
              </dt>
              <dd><n-text depth="2">{{ capability.reason }}</n-text></dd>
            </div>
          </dl>
        </section>
        <section v-if="migrations.length">
          <h3>数据库迁移 <n-text depth="3">{{ migrations.length }} 项</n-text></h3>
          <n-collapse>
            <n-collapse-item v-for="[name, sql] in migrations" :key="name" :name="name" :title="name">
              <pre>{{ sql }}</pre>
            </n-collapse-item>
          </n-collapse>
        </section>
        <div class="checksum"><n-text depth="3"><AppIcon name="shield-check" /> SHA-256</n-text><code>{{ preview.sha256 }}</code></div>
      </template>
      <n-alert v-if="preview" title="第三方插件运行风险" type="warning">
        启用后，插件代码将在管理后台和服务器主进程中执行，可能访问系统数据、登录环境和服务器资源，影响所有用户。
      </n-alert>
      <n-alert v-if="error" type="error">{{ error }}</n-alert>
      <n-flex v-else-if="phase" align="center" role="status">
        <n-spin :size="16" />
        {{ phase === 'download' ? '正在下载并校验插件包…' : '正在安装插件…' }}
      </n-flex>
      <n-text v-else depth="3">安装后需单独授权并启用。</n-text>
    </n-el>
    <template #footer>
      <n-flex align="center" :size="12">
        <n-checkbox v-if="preview" v-model:checked="acceptRisk" :disabled="!!phase">
          我信任此安装包的来源，了解并接受运行风险
        </n-checkbox>
        <n-flex style="margin-left: auto" :size="8">
          <n-button :disabled="!!phase" @click="visible = false">取消</n-button>
          <n-button type="primary" class="whim-button--with-icon" :disabled="!canInstall" :loading="!!phase" @click="install">
            <template #icon><AppIcon name="download" /></template>
            确认安装
          </n-button>
        </n-flex>
      </n-flex>
    </template>
  </n-modal>
</template>

<style scoped>
.install-body, .file-info {
  display: flex;
  flex-direction: column;
  gap: 14px;

  overflow-wrap: anywhere;
}

.overview { display: grid; gap: 6px; }

h3 { margin: 0 0 8px; font-size: inherit; font-weight: var(--font-weight-strong); }
h3 .n-text { margin-left: 6px; font-size: 12px; font-weight: normal; }

.permissions, dd { margin: 0; }
.permission {
  display: grid;
  grid-template-columns: minmax(200px, 30%) minmax(0, 1fr);
  align-items: baseline;
  gap: 6px 16px;
  padding: 8px 0;
}
.permission + .permission { border-top: 1px solid var(--divider-color); }
dt { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
pre { margin: 0; white-space: pre-wrap; font-size: 12px; }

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
  flex-wrap: wrap;
  gap: 6px 16px;
  padding: 10px 14px;
}
.checksum code { min-width: 0; font-size: 13px; }

@media (max-width: 680px) {
  .permission { grid-template-columns: minmax(0, 1fr); }
  .selected-file { padding: 12px; gap: 8px; }
}
</style>
