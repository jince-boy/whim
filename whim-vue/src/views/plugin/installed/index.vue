<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { useIcon } from '@/components/appIcon/hooks/useIcon'
import { DataTable } from '@/components/dataTable'
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import { pageCardThemeOverrides, pageTabThemeOverrides } from '@/config/NaiveTheme'
import { formatFileSize } from '@/views/system/file/utils'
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
  tab, view, canViewPage, canInstall, canView, canUninstall, workspaceRoutes,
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
            {{ error }}
            <template #action><n-button secondary @click="reload">重试</n-button></template>
          </n-alert>
          <PageLoading v-else-if="loading && !installed.length" />
          <n-spin v-else-if="installed.length" :show="loading" :size="28">
            <div class="catalog">
              <n-card v-for="plugin in installed" :key="plugin.id" class="plugin-card"
                :theme-overrides="pageCardThemeOverrides" content-style="padding: 0">
                <article class="plugin">
                  <div class="overview">
                    <PluginIdentity :plugin="plugin" />
                    <PluginStatus :enabled="plugin.enabled" />
                  </div>
                  <div class="metadata">
                    <span><AppIcon name="shield-check" />已授权 {{ plugin.grantedCapabilityCount }} 项</span>
                    <span><AppIcon name="hard-drive" />{{ formatFileSize(plugin.packageSize) }}</span>
                  </div>
                  <div class="actions">
                    <n-text depth="3" class="date"><AppIcon name="clock-3" />{{ plugin.createTime }}</n-text>
                    <n-flex align="center" :size="8">
                      <n-button v-if="plugin.enabled && workspaceRoutes.has('/plugins/' + plugin.pluginId)"
                        type="info" secondary @click="openWorkspace(plugin)">
                        <template #icon><AppIcon name="external-link" /></template>打开
                      </n-button>
                      <n-button v-if="canView" type="info" secondary @click="detailId = plugin.id">
                        <template #icon><AppIcon name="settings-2" /></template>管理
                      </n-button>
                      <n-tooltip v-if="canUninstall">
                        <template #trigger>
                          <n-button secondary type="error" aria-label="卸载"
                            :render-icon="createIcon('trash-2')" @click="confirmUninstall(plugin)" />
                        </template>
                        卸载
                      </n-tooltip>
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
            {{ marketError }}
            <template #action><n-button secondary @click="loadMarket">重试</n-button></template>
          </n-alert>
          <PageLoading v-else-if="loadingMarket" />
          <div v-else-if="plugins.length" class="catalog">
            <n-card v-for="plugin in plugins" :key="plugin.pluginId + '@' + plugin.version"
              class="plugin-card" :theme-overrides="pageCardThemeOverrides" content-style="padding: 0">
              <article class="plugin market-plugin">
                <PluginIdentity :plugin="plugin" />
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
      <PluginDetailModal v-if="canView" v-model="detailId" :to="modalTarget" :workspace-routes="workspaceRoutes"
        @configured="refreshPlugins" @open="openWorkspace" @uninstall="confirmUninstall" />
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

.overview, .actions, .section-title, .metadata, .date, .metadata span {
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
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 360px), 1fr));
  gap: 12px;
}

.plugin-card {
  container-type: inline-size;
}

.plugin {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  height: 100%;
  box-sizing: border-box;
}

.overview {
  min-width: 0;
}

.metadata {
  color: var(--text-color-2);
  gap: 8px 24px;
}

.metadata span, .date {
  gap: 6px;
}

.description {
  overflow-wrap: anywhere;
}

.actions {
  margin-top: auto;
  border-top: 1px solid var(--divider-color);
  padding-top: 12px;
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

@container (min-width: 900px) {
  .market-plugin {
    display: grid;
    grid-template-columns: minmax(250px, 28%) 1fr auto;
    align-items: center;
    gap: 32px;
  }

  .market-actions {
    margin-top: 0;
    padding-top: 0;
    border: 0;
    gap: 24px;
  }
}

@container (max-width: 660px) {
  .search {
    width: 100%;
  }
}

@container (max-width: 380px) {
  .plugin {
    padding: 14px;
  }
}
</style>
