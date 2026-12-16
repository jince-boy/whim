<script setup lang="ts">
import { DataTable } from '@/components/dataTable'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { pageTabThemeOverrides } from '@/config/NaiveTheme'
import { formatFileSize } from '@/views/system/file/utils'
import { useInstalledPlugins } from './hooks/useInstalledPlugins'
import { usePluginMarket } from './hooks/usePluginMarket'

defineOptions({ name: 'InstalledPlugins' })
const {
  restrictedPlugin, canConfigure, missingGrants, hasPage, needsRiskConsent, riskAccepted, enableDisabled, databaseWrites, activationIssues,
  user, picker, uploading, installError, detail, showDetail, loadingDetail, detailError, selectedGrants,
  saving, configError, router, workspaceRoute, capabilityLabel, register, upload, openDetail, saveConfiguration, confirmUninstall,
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
              <template #icon><AppIcon name="external-link" /></template>官方 GitHub 仓库
            </n-button>
            <n-button secondary :loading="loadingMarket" :disabled="!!installing" @click="loadMarket">
              <template #icon><AppIcon name="refresh-cw" /></template>刷新
            </n-button>
          </n-space>
        </div>
      </n-card>
      <n-alert v-if="tab === 'installed'" type="info">仅支持 API 4 声明式 ZIP。插件不能执行 Java 类或页面脚本，所有授权都在启用时逐项确认。</n-alert>
      <template v-if="tab === 'market'">
        <n-alert v-if="marketError" type="error">{{ marketError }}</n-alert>
        <n-card v-if="loadingMarket" :bordered="false"><n-spin size="small" /> 正在读取市场清单…</n-card>
        <div v-else-if="market?.plugins.length" class="market-grid">
          <n-card v-for="plugin in market.plugins" :key="plugin.pluginId + '@' + plugin.version" :title="plugin.name">
            <template #header-extra>
              <n-space :size="6">
                <n-tag size="small" type="success" :bordered="false">官方</n-tag>
                <n-tag size="small">{{ plugin.version }}</n-tag>
              </n-space>
            </template>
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
            <n-descriptions-item label="来源">
              <n-tag v-if="detail.installation.official" type="success" size="small">官方 · GitHub 仓库已核验</n-tag>
              <n-tag v-else type="warning" size="small">第三方 · 未核验为官方包</n-tag>
            </n-descriptions-item>
            <n-descriptions-item label="状态">{{ detail.installation.enabled ? '已启用' : '已安装，未启用' }}</n-descriptions-item>
            <n-descriptions-item label="已授权能力">{{ detail.installation.grantedCapabilityCount }} 项</n-descriptions-item>
            <n-descriptions-item label="包大小">{{ formatFileSize(detail.installation.packageSize) }}</n-descriptions-item>
            <n-descriptions-item label="SHA-256"><code>{{ detail.installation.sha256 }}</code></n-descriptions-item>
            <n-descriptions-item label="支持的平台 API">{{ detail.manifest.supportedApiVersions.join('、') }}</n-descriptions-item>
          </n-descriptions>
          <n-alert v-if="restrictedPlugin && (activationIssues.length || detail.databaseIssue)"
            :type="activationIssues.length ? 'warning' : 'info'"
            :title="activationIssues.length ? '启用前需要处理' : '可不授予数据库权限'">
            <n-space vertical size="small">
              <span v-for="issue in activationIssues" :key="issue">{{ issue }}</span>
              <span v-if="detail.databaseIssue && !detail.manifest.capabilities['plugin.storage']?.required">
                <template v-if="!selectedGrants.includes('plugin.storage')">{{ detail.databaseIssue }}。</template>
                不勾选数据库访问仍可使用其他功能。
              </span>
              <n-button size="small" :disabled="saving" @click="openDetail(detail.installation.id)">重新检查</n-button>
            </n-space>
          </n-alert>
          <section>
            <h3>插件提供的操作</h3>
            <n-list v-if="Object.keys(detail.manifest.operations).length" bordered>
              <n-list-item v-for="(op, code) in detail.manifest.operations" :key="code">
                <n-thing :title="op.title" :description="code">
                  <template v-if="op.action">
                    <span v-if="op.action === 'page'">宿主工作区</span>
                    <span v-else class="scope">{{ capabilityLabel(op.action) }}</span>
                    <n-tag v-if="op.acceptFile" size="small">可上传附件</n-tag>
                    <n-tag v-if="op.public" type="warning" size="small">允许匿名访问</n-tag>
                  </template>
                </n-thing>
              </n-list-item>
            </n-list>
            <n-text v-else depth="3">未声明操作</n-text>
          </section>
          <section>
            <h3>申请的宿主权限</h3>
            <n-list v-if="Object.keys(detail.manifest.capabilities).length" bordered>
              <n-list-item v-for="(cap, code) in detail.manifest.capabilities" :key="code">
                <n-thing :title="capabilityLabel(code)" :description="code">
                  <template #header-extra><n-tag size="small">{{ cap.required ? '必需' : '可选' }}</n-tag></template>
                  {{ cap.reason }}
                </n-thing>
              </n-list-item>
            </n-list>
            <n-text v-else depth="3">未申请数据能力</n-text>
          </section>
          <section v-if="detail.manifest.database" class="database-policy">
            <h3>MySQL 访问范围</h3>
            <n-alert :type="databaseWrites ? 'warning' : 'info'" class="database-notice"
              :title="databaseWrites ? '申请写入权限 · ' + databaseWrites : '仅申请查询权限'">
              授权后，宿主逐条审核并执行数据库操作。访问系统表、删表、清空表、物理删除和批量修改都会被拦截。
              <span v-if="databaseWrites">请展开下方表名，核对允许写入的字段和操作。</span>
            </n-alert>
            <n-collapse>
              <n-collapse-item v-for="(table, name) in detail.manifest.database" :key="name" :title="name">
                <n-text depth="2">
                  {{ { role: '按操作对应的角色范围过滤', owner: '只允许本人数据', sequence: '共享版本计数，只增不减' }[table.scope] }}
                </n-text>
                <n-list>
                  <n-list-item v-for="(rule, code) in table.operations" :key="code">
                    <strong>{{ detail.manifest.operations[code]?.title || code }}</strong>
                    <n-tag v-if="rule.public" size="small" type="warning">公开只读 · 仅限已发布</n-tag>
                    <div v-if="rule.select">查询　{{ rule.select.join('、') }}</div>
                    <div v-if="rule.insert">新增　{{ rule.insert.join('、') }}</div>
                    <div v-if="rule.update">修改　{{ rule.update.join('、') }}</div>
                    <div v-if="rule.delete">允许按主键逻辑删除</div>
                  </n-list-item>
                </n-list>
              </n-collapse-item>
            </n-collapse>
          </section>
          <section v-if="canConfigure && restrictedPlugin && Object.keys(detail.manifest.capabilities).length" class="scope">
            <h3>启用授权</h3>
            <p>仅批准勾选的权限。网络仅允许读取所列地址，不跟随跳转。个人附件限当前版本和上传账号。</p>
            <n-checkbox-group v-model:value="selectedGrants" :disabled="saving">
              <n-space vertical>
                <n-checkbox v-for="(cap, code) in detail.manifest.capabilities" :key="code" :value="code">
                  {{ capabilityLabel(code) }}（{{ cap.required ? '必需' : '可选' }}）
                </n-checkbox>
              </n-space>
            </n-checkbox-group>
            <n-text v-if="missingGrants.length" type="warning">
              请确认必需授权 {{ missingGrants.join('、') }}
            </n-text>
          </section>
          <n-alert v-if="needsRiskConsent" type="warning" title="第三方插件运行风险">
            <n-space vertical>
              <span>请核对来源、操作和申请范围。确认仅对本次安装包有效，无法授予原生调用或任意文件、网络访问。</span>
              <n-checkbox v-if="canConfigure" v-model:checked="riskAccepted" :disabled="saving">
                我已了解风险，同意运行此版本的插件
              </n-checkbox>
            </n-space>
          </n-alert>
          <section v-if="canConfigure">
            <n-alert v-if="configError" type="error">{{ configError }}</n-alert>
            <n-space style="margin-top: 12px">
              <n-button v-if="restrictedPlugin" type="primary" :loading="saving" :disabled="enableDisabled" @click="saveConfiguration(true)">
                {{ detail.installation.enabled ? '保存授权' : '启用插件' }}
              </n-button>
              <n-button v-if="detail.installation.enabled" :disabled="saving" @click="saveConfiguration(false)">停用</n-button>
            </n-space>
          </section>
          <n-alert v-if="!restrictedPlugin" type="info">
            此版本使用旧协议，已禁止执行。原安装记录和业务数据保留，仅支持 API 4 声明式安装包。
          </n-alert>
          <n-button v-if="hasPage && detail.installation.enabled && workspaceRoute"
            @click="router.push({ name: workspaceRoute })">打开插件</n-button>
          <n-button v-if="user.hasPermission('system:plugin:uninstall')" type="error" secondary
            :disabled="saving" @click="confirmUninstall(detail.installation)">卸载此版本</n-button>
        </n-space>
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<style scoped>
.scope, .scope :deep(.n-checkbox__label), :deep(.n-thing-header__title) { overflow-wrap: anywhere; unicode-bidi: isolate; }
.database-policy { overflow-wrap: anywhere; line-height: 1.8; }
.database-notice { margin-bottom: 12px; }
.plugin-page { display: grid; gap: 12px; min-width: 0; }
.market-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
.market-tabs { width: 224px; max-width: 100%; }
.market-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 300px), 1fr)); gap: 12px; }
h3 { margin: 0 0 8px; font-size: 15px; }
code { overflow-wrap: anywhere; }
</style>
