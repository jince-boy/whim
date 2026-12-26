<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import { DataTable } from '@/components/dataTable'
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import { pageCardThemeOverrides, pageTabThemeOverrides } from '@/config/NaiveTheme'
import { formatFileSize } from '@/utils/file'
import PluginDetailModal from './components/PluginDetailModal.vue'
import PluginDropzone from './components/PluginDropzone.vue'
import PluginIdentity from './components/PluginIdentity.vue'
import PluginInstallModal from './components/PluginInstallModal.vue'
import PluginStatus from './components/PluginStatus.vue'
import { useInstalledPlugins } from './hooks/useInstalledPlugins'
import { usePluginMarket } from './hooks/usePluginMarket'

defineOptions({ name: 'InstalledPlugins' })
const { createIcon } = useIcon()
const {
  tab, view, canViewPage, canInstall, canView, canConfigure, canUninstall, workspaceRoutes, dictionary,
  statusId, statusLoading, changePluginStatus,
  register, installed, pagination, changePage, changePageSize, loading, error, reload,
  installSource, detailId, modalTarget, handleInstalled, refreshPlugins, openWorkspace, confirmUninstall,
} = useInstalledPlugins()
const { market, keyword, plugins, loadingMarket, marketError, loadMarket } = usePluginMarket(tab)
</script>

<template>
  <div class="plugin-page">
    <template v-if="canViewPage">
      <n-tabs v-model:value="tab" type="segment" size="small" class="whim-page-tabs"
        :theme-overrides="pageTabThemeOverrides" role="tablist" aria-label="插件管理栏目">
        <n-tab name="installed" role="tab" tabindex="0" :aria-selected="tab === 'installed'"
          @keydown.enter.space.prevent="tab = 'installed'">
          <AppIcon name="package-check" />已安装
        </n-tab>
        <n-tab name="market" role="tab" tabindex="0" :aria-selected="tab === 'market'"
          @keydown.enter.space.prevent="tab = 'market'">
          <AppIcon name="store" />插件市场
        </n-tab>
        <template #suffix>
          <n-flex align="center" justify="end" :size="8" class="tools">
            <template v-if="tab === 'installed'">
              <n-button-group aria-label="切换视图">
                <n-button :type="view === 'cards' ? 'primary' : 'default'" secondary
                  aria-label="卡片视图" title="卡片视图" :aria-pressed="view === 'cards'"
                  :disabled="loading" @click="view = 'cards'">
                  <template #icon><AppIcon name="layout-grid" /></template>
                </n-button>
                <n-button :type="view === 'table' ? 'primary' : 'default'" secondary
                  aria-label="表格视图" title="表格视图" :aria-pressed="view === 'table'"
                  :disabled="loading" @click="view = 'table'">
                  <template #icon><AppIcon name="list" /></template>
                </n-button>
              </n-button-group>
              <n-button class="whim-button--with-icon" secondary :loading="loading"
                :render-icon="createIcon('refresh-cw')" @click="reload">刷新</n-button>
            </template>
            <template v-else>
              <n-input v-model:value="keyword" clearable class="search" placeholder="搜索插件" aria-label="搜索插件">
                <template #prefix><AppIcon name="search" /></template>
              </n-input>
              <n-button v-if="market" tag="a" :href="market.repositoryUrl" target="_blank" rel="noopener noreferrer"
                class="whim-button--with-icon" secondary :render-icon="createIcon('external-link')">官方仓库</n-button>
              <n-button class="whim-button--with-icon" secondary :loading="loadingMarket"
                :render-icon="createIcon('refresh-cw')" @click="loadMarket">刷新</n-button>
            </template>
            <n-button v-if="canInstall" type="primary" class="whim-button--with-icon"
              :render-icon="createIcon('upload')" @click="installSource = 'local'">本地安装</n-button>
          </n-flex>
        </template>
      </n-tabs>

      <DataTable v-if="tab === 'installed' && view === 'table'" @register="register">
        <template #toolbarBefore>
          <div class="section-title table-title">
            <h2>我的插件</h2>
            <n-tag v-if="pagination && !loading && !error" size="small" round :bordered="false">{{ pagination.itemCount }}</n-tag>
          </div>
        </template>
        <template #empty>
          <n-empty description="暂无已安装插件">
            <template #extra><n-button secondary @click="tab = 'market'">浏览插件市场</n-button></template>
          </n-empty>
        </template>
      </DataTable>

      <n-card v-else :theme-overrides="pageCardThemeOverrides" content-style="padding: 10px"
        :aria-busy="tab === 'installed' ? loading : loadingMarket">
        <template v-if="tab === 'installed'">
          <div class="section-title">
            <h2>我的插件</h2>
            <n-tag v-if="pagination && !loading && !error" size="small" round :bordered="false">{{ pagination.itemCount }}</n-tag>
          </div>
          <n-alert v-if="error" type="error">
            <n-flex align="center" justify="space-between">
              <span>{{ error }}</span>
              <n-button secondary @click="reload">重试</n-button>
            </n-flex>
          </n-alert>
          <PageLoading v-else-if="loading && !installed.length" />
          <n-spin v-else-if="installed.length" :show="loading" :size="28">
            <div class="catalog">
              <n-card v-for="plugin in installed" :key="plugin.id" class="plugin-card"
                :theme-overrides="pageCardThemeOverrides" content-style="padding: 0">
                <article class="plugin">
                  <div class="overview">
                    <PluginIdentity :plugin="plugin" compact />
                    <n-switch v-if="canConfigure && (plugin.enabled || canView)" size="small" :value="plugin.enabled"
                      :checked-value="true" :unchecked-value="false" :aria-label="`${plugin.name}的状态`"
                      :disabled="statusId !== undefined" :loading="statusId === plugin.id && statusLoading"
                      @update:value="changePluginStatus(plugin, 'cards')">
                      <template #checked>{{ dictionary.getDictData('sys_common_status', 0).label }}</template>
                      <template #unchecked>{{ dictionary.getDictData('sys_common_status', 1).label }}</template>
                    </n-switch>
                    <PluginStatus v-else :enabled="plugin.enabled" />
                  </div>
                  <div class="metadata">
                    <span v-if="plugin.enabled"><AppIcon name="shield-check" />已授权 {{ plugin.grantedCapabilityCount }} 项</span>
                    <span v-else-if="plugin.savedCapabilityCount != null"><AppIcon name="shield-check" />已保存 {{ plugin.savedCapabilityCount }} 项权限</span>
                    <span v-else><AppIcon name="shield" />未授权</span>
                    <span><AppIcon name="hard-drive" />{{ formatFileSize(plugin.packageSize) }}</span>
                    <span :title="plugin.createTime"><AppIcon name="clock-3" />{{ plugin.createTime.slice(0, 10) }}</span>
                  </div>
                  <div v-if="canView || canUninstall || (plugin.enabled && workspaceRoutes.has(plugin.pluginId))" class="actions">
                    <n-button v-if="canUninstall" quaternary size="small" type="error" :disabled="statusId !== undefined"
                      @click="confirmUninstall(plugin)">
                      <template #icon><AppIcon name="trash-2" /></template>卸载
                    </n-button>
                    <n-flex align="center" :size="8" class="card-buttons">
                      <n-button v-if="plugin.enabled && workspaceRoutes.has(plugin.pluginId)"
                        size="small" type="info" secondary @click="openWorkspace(plugin)">
                        <template #icon><AppIcon name="external-link" /></template>打开
                      </n-button>
                      <n-button v-if="canView" size="small" secondary :disabled="statusId !== undefined" @click="detailId = plugin.id">
                        <template #icon><AppIcon name="settings-2" /></template>管理
                      </n-button>
                    </n-flex>
                  </div>
                </article>
              </n-card>
              <PluginDropzone v-if="canInstall" tile @select="installSource = $event" />
            </div>
          </n-spin>
          <n-empty v-else class="empty" description="暂无已安装插件">
            <template #icon><AppIcon name="package-open" /></template>
            <template #extra>
              <n-button type="primary" secondary @click="tab = 'market'">
                <template #icon><AppIcon name="store" /></template>浏览插件市场
              </n-button>
            </template>
          </n-empty>
          <PluginDropzone v-if="canInstall && !installed.length && !loading && !error" @select="installSource = $event" />
          <n-pagination v-if="pagination && (pagination.itemCount ?? 0) > 10" v-bind="pagination"
            class="pagination" :disabled="loading" :page-slot="5"
            @update:page="changePage" @update:page-size="changePageSize" />
        </template>

        <template v-else>
          <div class="section-title">
            <h2>官方插件</h2>
            <n-tag v-if="market && !loadingMarket" size="small" round :bordered="false">{{ plugins.length }}</n-tag>
          </div>
          <n-alert v-if="marketError" type="error">
            <n-flex align="center" justify="space-between">
              <span>{{ marketError }}</span>
              <n-button secondary @click="loadMarket">重试</n-button>
            </n-flex>
          </n-alert>
          <PageLoading v-else-if="loadingMarket" />
          <div v-else-if="plugins.length" class="catalog">
            <n-card v-for="plugin in plugins" :key="plugin.pluginId + '@' + plugin.version"
              class="plugin-card" :theme-overrides="pageCardThemeOverrides" content-style="padding: 0">
              <article class="plugin">
                <PluginIdentity :plugin="plugin" compact />
                <n-text depth="2" class="description">{{ plugin.description }}</n-text>
                <div v-if="plugin.installed || canInstall" class="actions market-actions">
                  <n-button v-if="plugin.installed" type="success" secondary @click="tab = 'installed'">
                    <template #icon><AppIcon name="circle-check" /></template>已安装
                  </n-button>
                  <n-button v-else-if="canInstall" type="primary" @click="installSource = plugin">
                    <template #icon><AppIcon name="download" /></template>安装
                  </n-button>
                </div>
              </article>
            </n-card>
          </div>
          <n-empty v-else-if="market?.plugins.length" class="empty" description="没有匹配的插件">
            <template #extra><n-button secondary @click="keyword = ''">清空搜索</n-button></template>
          </n-empty>
          <n-empty v-else-if="market" class="empty"
            :description="market.catalogAvailable ? '暂无上架插件' : '未找到公开的 catalog.json 市场清单'" />
        </template>
      </n-card>

      <PluginInstallModal v-if="canInstall" v-model="installSource" :to="modalTarget" @installed="handleInstalled" />
      <PluginDetailModal v-if="canView" v-model="detailId" :to="modalTarget" @configured="refreshPlugins"
        @switch-version="(row, name) => changePluginStatus({ ...row, name }, 'version')" />
    </template>
    <n-card v-else :theme-overrides="pageCardThemeOverrides">
      <n-empty class="empty" description="暂无插件列表查看权限" />
    </n-card>
  </div>
</template>

<style scoped>
.plugin-page {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  container-type: inline-size;
}

.actions, .section-title, .metadata, .metadata span {
  display: flex;
  align-items: center;
}

.overview, .actions {
  justify-content: space-between;
  gap: 12px;
}

.actions, .metadata {
  flex-wrap: wrap;
}

.tools {
  max-width: 100%;
}

.search {
  width: 220px;
  max-width: 100%;
}

.section-title {
  gap: 8px;
  margin-bottom: 12px;
}

.table-title {
  margin-bottom: 0;
}

h2 {
  font-size: inherit;
  font-weight: var(--font-weight-strong);
}

.catalog {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 320px), 1fr));
  gap: 12px;
}

.plugin-card {
  container-type: inline-size;
}

.plugin {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  height: 100%;
  box-sizing: border-box;
}

.overview {
  display: flex;
  align-items: flex-start;
  min-width: 0;
}

.metadata {
  color: var(--text-color-3);
  justify-content: space-between;
  gap: 6px 10px;
  font-size: 13px;
}

.metadata span {
  gap: 4px;
}

.description {
  overflow-wrap: anywhere;
}

.actions {
  margin-top: auto;
  border-top: 1px solid var(--divider-color);
  padding-top: 10px;
}

.card-buttons {
  margin-inline-start: auto;
}

.market-actions {
  justify-content: flex-end;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
  flex-wrap: wrap;
}

.empty {
  padding: 42px 0;
}

@container (max-width: 660px) {
  .search {
    width: 100%;
  }
}

@container (max-width: 320px) {
  .plugin {
    padding: 10px;
  }
}
</style>
