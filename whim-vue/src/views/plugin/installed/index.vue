<script setup lang="ts">
import { computed, h, onScopeDispose, ref, useTemplateRef } from 'vue'
import { NTag, type DataTableColumns } from 'naive-ui'
import { DataTable, TableAction, useDataTable } from '@/components/dataTable'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { formatFileSize } from '@/views/system/file/utils'
import PluginWorkspace from '../workspace/index.vue'
import {
  configurePlugin, fetchPluginPage, fetchPluginDetail, installPlugin, type InstalledPlugin, type PluginDetail,
} from './hooks/api'

defineOptions({ name: 'InstalledPlugins' })
const user = useUserStore()
const picker = useTemplateRef<HTMLInputElement>('picker')
const uploading = ref(false)
const installError = ref('')
const detail = ref<PluginDetail>()
const showDetail = ref(false)
const loadingDetail = ref(false)
const detailError = ref('')
const selectedGrants = ref<string[]>([])
const saving = ref(false)
const configError = ref('')
const openedPlugin = ref('')
const capabilityNames: Record<string, string> = {
  'plugin.storage': '保存插件自己的业务数据', 'plugin.files': '上传和分发插件私有附件',
  'plugin.public': '向未登录的客户端提供公开查询和下载', 'employee.summary.read': '读取员工 ID 和姓名',
}
let detailRequest: AbortController | undefined
onScopeDispose(() => detailRequest?.abort())

const columns = computed<DataTableColumns<InstalledPlugin>>(() => {
  const items: DataTableColumns<InstalledPlugin> = [
    { title: '插件名称', key: 'name', ellipsis: { tooltip: true } },
    { title: '插件标识', key: 'pluginId', ellipsis: { tooltip: true } },
    { title: '版本', key: 'version', ellipsis: { tooltip: true } },
    { title: '状态', key: 'enabled', render: row =>
      h(NTag, { size: 'small', bordered: false, type: row.enabled ? 'success' : 'default' },
        () => row.enabled ? '已启用' : '未启用') },
    { title: '已授权能力', key: 'grantedCapabilityCount', width: 104 },
    { title: '安装时间', key: 'createTime', width: 175 },
  ]
  if (user.hasPermission('system:plugin:detail')) {
    items.push({ title: '操作', key: 'action', width: 70, render: row =>
      h(TableAction, { label: '查看详情', icon: 'eye', onClick: () => openDetail(row.id) }) })
  }
  return items
})
const [register, table] = useDataTable<InstalledPlugin>(() => ({
  title: '已安装插件', rowKey: row => row.id, columns, scrollX: 880, request: fetchPluginPage,
}))

async function openDetail(id: InstalledPlugin['id']) {
  detailRequest?.abort()
  const controller = new AbortController()
  detailRequest = controller
  detail.value = undefined
  detailError.value = ''
  configError.value = ''
  showDetail.value = true
  loadingDetail.value = true
  try {
    const response = await fetchPluginDetail(id, controller.signal)
    if (response.code !== 200) throw new Error(response.message)
    if (!controller.signal.aborted) {
      detail.value = response.data
      selectedGrants.value = [...response.data.grants]
    }
  } catch (error) {
    if (!controller.signal.aborted) detailError.value = error instanceof Error ? error.message : '详情查询失败'
  } finally {
    if (!controller.signal.aborted) loadingDetail.value = false
  }
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || uploading.value) return
  installError.value = ''
  if (!file.size || file.size > 64 * 1024 * 1024) {
    installError.value = '请选择不超过 64 MiB 的非空 ZIP 包'
    return
  }
  uploading.value = true
  try {
    const response = await installPlugin(file)
    if (response.code !== 200) throw new Error(response.message)
    message.success(response.message)
    await table.search()
    if (user.hasPermission('system:plugin:detail')) await openDetail(response.data)
  } catch (error) {
    installError.value = error instanceof Error ? error.message : '插件安装失败'
  } finally {
    uploading.value = false
  }
}

async function saveConfiguration(enabled: boolean) {
  if (!detail.value || saving.value) return
  const id = detail.value.installation.id
  saving.value = true
  configError.value = ''
  try {
    const result = await configurePlugin({ id, enabled, grants: enabled ? selectedGrants.value : [] })
    if (result.code !== 200) throw new Error(result.message)
    message.success(result.message)
    await Promise.all([openDetail(id), table.reload()])
  } catch (cause) {
    configError.value = cause instanceof Error ? cause.message : '保存插件配置失败'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div>
    <n-alert v-if="installError" type="error" closable @close="installError = ''">{{ installError }}</n-alert>
    <DataTable v-if="user.hasPermission('system:plugin:page')" @register="register">
      <template #toolbarBefore>
        <template v-if="user.hasPermission('system:plugin:install')">
          <input ref="picker" hidden type="file" accept=".zip,application/zip" @change="upload" />
          <n-button type="primary" :loading="uploading" @click="picker?.click()">安装本地 ZIP</n-button>
        </template>
      </template>
      <template #empty><n-empty description="暂无已安装插件" /></template>
    </DataTable>
    <n-card v-else><n-empty description="暂无插件列表查看权限" /></n-card>

    <n-drawer v-model:show="showDetail" :width="'min(540px, 100vw)'">
      <n-drawer-content title="插件详情" closable>
        <n-spin v-if="loadingDetail" />
        <n-alert v-else-if="detailError" type="error">{{ detailError }}</n-alert>
        <n-space v-else-if="detail" vertical :size="20">
          <n-descriptions :title="detail.installation.name" bordered :column="1" size="small">
            <n-descriptions-item label="插件标识">{{ detail.installation.pluginId }}</n-descriptions-item>
            <n-descriptions-item label="版本">{{ detail.installation.version }}</n-descriptions-item>
            <n-descriptions-item label="状态">{{ detail.installation.enabled ? '已启用' : '已安装，未启用' }}</n-descriptions-item>
            <n-descriptions-item label="已授权能力">{{ detail.installation.grantedCapabilityCount }} 项</n-descriptions-item>
            <n-descriptions-item label="包大小">{{ formatFileSize(detail.installation.packageSize) }}</n-descriptions-item>
            <n-descriptions-item label="SHA-256"><code>{{ detail.installation.sha256 }}</code></n-descriptions-item>
            <n-descriptions-item label="支持的平台 API">{{ detail.manifest.supportedApiVersions.join('、') }}</n-descriptions-item>
          </n-descriptions>
          <section>
            <h3>插件提供的操作</h3>
            <n-list v-if="Object.keys(detail.manifest.operations).length" bordered>
              <n-list-item v-for="(op, code) in detail.manifest.operations" :key="code">
                <n-thing :title="op.title" :description="code" />
              </n-list-item>
            </n-list>
            <n-text v-else depth="3">未声明操作</n-text>
          </section>
          <section>
            <h3>向宿主申请的数据能力</h3>
            <n-list v-if="Object.keys(detail.manifest.capabilities).length" bordered>
              <n-list-item v-for="(cap, code) in detail.manifest.capabilities" :key="code">
                <n-thing :title="capabilityNames[code] || code" :description="code">
                  <template #header-extra><n-tag size="small">{{ cap.required ? '必需' : '可选' }}</n-tag></template>
                  {{ cap.reason }}
                </n-thing>
              </n-list-item>
            </n-list>
            <n-text v-else depth="3">未申请数据能力</n-text>
          </section>
          <section v-if="detail.manifest.runtime === 'sqlite-v1' && user.hasPermission('system:plugin:configure')">
            <h3>启用授权</h3>
            <n-checkbox-group v-model:value="selectedGrants">
              <n-space vertical>
                <n-checkbox v-for="(cap, code) in detail.manifest.capabilities" :key="code" :value="code">
                  {{ capabilityNames[code] || code }}（{{ cap.required ? '必需' : '可选' }}）
                </n-checkbox>
              </n-space>
            </n-checkbox-group>
            <n-alert v-if="configError" type="error">{{ configError }}</n-alert>
            <n-space style="margin-top: 12px">
              <n-button type="primary" :loading="saving" @click="saveConfiguration(true)">
                {{ detail.installation.enabled ? '保存授权' : '启用插件' }}
              </n-button>
              <n-button v-if="detail.installation.enabled" :disabled="saving" @click="saveConfiguration(false)">停用</n-button>
            </n-space>
          </section>
          <n-button v-if="detail.installation.enabled" @click="openedPlugin = detail.installation.pluginId">打开插件</n-button>
        </n-space>
      </n-drawer-content>
    </n-drawer>
    <n-modal :show="!!openedPlugin" preset="card" title="插件工作区" style="width: min(1100px, 96vw)"
      @update:show="(value: boolean) => { if (!value) openedPlugin = '' }">
      <PluginWorkspace v-if="openedPlugin" :plugin-id="openedPlugin" />
    </n-modal>
  </div>
</template>

<style scoped>
h3 { margin: 0 0 8px; font-size: 15px; }
code { overflow-wrap: anywhere; }
</style>
