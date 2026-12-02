<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { pageTabThemeOverrides } from '@/config/NaiveTheme'
import { formatFileSize } from '@/views/system/file/utils'
import { useInstalledPlugins } from './hooks/useInstalledPlugins'
import { usePluginMarket } from './hooks/usePluginMarket'

defineOptions({ name: 'InstalledPlugins' })
const {
  user, picker, uploading, installError, detail, showDetail, loadingDetail, detailError, selectedGrants,
  saving, configError, router, workspaceRoute, capabilityNames, register, upload, openDetail, saveConfiguration, confirmUninstall,
} = useInstalledPlugins()
const { tab, market, loadingMarket, marketError, installing, loadMarket, installFromMarket } =
  usePluginMarket(openDetail)
</script>

<template>
  <div class="plugin-page">
    <template v-if="user.hasPermission('system:plugin:page')">
      <n-card :bordered="false" size="small">
        <div class="market-toolbar">
          <n-tabs v-model:value="tab" type="segment" size="small" class="market-tabs"
            :theme-overrides="pageTabThemeOverrides" aria-label="插件管理栏目">
            <n-tab name="market" :disabled="uploading">插件市场</n-tab>
            <n-tab name="installed" :disabled="!!installing">已安装</n-tab>
          </n-tabs>
          <n-space v-if="tab === 'market'" align="center">
            <n-button v-if="market" tag="a" :href="market.repositoryUrl" target="_blank" rel="noopener noreferrer" secondary>
              <template #icon><AppIcon name="external-link" /></template>GitHub 仓库
            </n-button>
            <n-button secondary :loading="loadingMarket" :disabled="!!installing" @click="loadMarket">
              <template #icon><AppIcon name="refresh-cw" /></template>刷新
            </n-button>
          </n-space>
        </div>
      </n-card>
      <template v-if="tab === 'market'">
        <n-alert v-if="marketError" type="error">{{ marketError }}</n-alert>
        <n-card v-if="loadingMarket" :bordered="false"><n-spin size="small" /> 正在读取市场清单…</n-card>
        <div v-else-if="market?.plugins.length" class="market-grid">
          <n-card v-for="plugin in market.plugins" :key="plugin.pluginId + '@' + plugin.version" :title="plugin.name">
            <template #header-extra><n-tag size="small">{{ plugin.version }}</n-tag></template>
            {{ plugin.description }}
            <template #footer>
              <n-tag v-if="plugin.installed" type="success" size="small">已安装</n-tag>
              <n-button v-else-if="user.hasPermission('system:plugin:install')" type="primary" size="small"
                :disabled="!!installing" :loading="installing === plugin" @click="installFromMarket(plugin)">
                <template #icon><AppIcon name="download" /></template>安装
              </n-button>
            </template>
          </n-card>
        </div>
        <n-card v-else-if="market" :bordered="false">
          <n-empty :description="market.catalogAvailable ? '暂无上架插件' : '未找到公开的 catalog.json 市场清单'" />
        </n-card>
      </template>
      <n-alert v-if="tab === 'installed' && installError" type="error" closable @close="installError = ''">{{ installError }}</n-alert>
      <DataTable v-if="tab === 'installed'" @register="register">
        <template #toolbarBefore>
          <template v-if="user.hasPermission('system:plugin:install')">
            <input ref="picker" hidden type="file" accept=".zip,application/zip" @change="upload" />
            <n-button type="primary" :loading="uploading" @click="picker?.click()">
              <template #icon><AppIcon name="upload" /></template>安装本地 ZIP
            </n-button>
          </template>
        </template>
        <template #empty><n-empty description="暂无已安装插件" /></template>
      </DataTable>
    </template>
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
          <n-alert v-if="detail.manifest.frontendEntry?.endsWith('.html')" type="info">
            此版本提供旧版 HTML 页面。请上传带原生页面的新版插件，停用旧版后再启用新版。
          </n-alert>
          <n-button v-if="detail.manifest.frontendEntry?.endsWith('.json') && detail.installation.enabled && workspaceRoute"
            @click="router.push({ name: workspaceRoute })">打开插件</n-button>
          <n-button v-if="user.hasPermission('system:plugin:uninstall')" type="error" secondary
            :disabled="saving" @click="confirmUninstall(detail.installation)">卸载此版本</n-button>
        </n-space>
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<style scoped>
.plugin-page { display: grid; gap: 12px; min-width: 0; }
.market-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
.market-tabs { width: 224px; max-width: 100%; }
.market-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 300px), 1fr)); gap: 12px; }
h3 { margin: 0 0 8px; font-size: 15px; }
code { overflow-wrap: anywhere; }
</style>
