<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import { useUserStore } from '@/stores/modules/user'
import { formatFileSize } from '@/views/system/file/utils'
import type { InstalledPlugin } from '../hooks/types'
import { usePluginDetail } from '../hooks/usePluginDetail'
import PluginIdentity from './PluginIdentity.vue'
import PluginStatus from './PluginStatus.vue'
import PluginDatabase from './PluginDatabase.vue'

const id = defineModel<InstalledPlugin['id'] | null>({ required: true })
const props = defineProps<{ workspaceRoutes: ReadonlySet<string> }>()
const emit = defineEmits<{
  configured: []
  uninstall: [plugin: InstalledPlugin]
  open: [plugin: InstalledPlugin]
}>()
const user = useUserStore()
const {
  detail, loading, detailError, section, canActivate, canConfigure, canGrant, needsRiskConsent,
  selectedGrants, riskAccepted, replaceAccepted, missingGrants, databaseWrites, activationIssues, enableDisabled,
  saving, configError, loadDetail, capabilityLabel, enablePlugin, confirmDisable,
} = usePluginDetail(id, emit)
</script>

<template>
  <n-modal
    :show="id !== null"
    preset="card"
    style="width: min(730px, calc(100vw - 28px)); height: min(660px, calc(100dvh - 32px)); border-radius: 14px"
    aria-label="插件详情"
    :bordered="false"
    :segmented="{ footer: true }"
    :closable="!saving"
    :mask-closable="!saving"
    :close-on-esc="!saving"
    header-style="padding: 22px 22px 10px"
    content-style="min-height: 0; padding: 0 22px; display: flex; flex-direction: column"
    footer-style="padding: 14px 22px"
    @update:show="id = null"
  >
    <template #header>
      <n-el v-if="detail" class="heading">
        <PluginIdentity :plugin="detail.installation" />
        <PluginStatus :enabled="detail.installation.enabled" />
      </n-el>
      <span v-else>插件详情</span>
    </template>
    <div v-if="loading" class="loading-state">
      <n-spin aria-label="正在加载插件详情" />
    </div>
    <n-result v-else-if="detailError" status="error" title="加载失败" :description="detailError" class="load-error">
      <template #footer><n-button secondary @click="loadDetail">重试</n-button></template>
    </n-result>
    <n-el v-else-if="detail" class="detail-body">
      <n-tabs v-model:value="section" type="line" size="small" role="tablist" aria-label="插件详情栏目">
        <n-tab name="grants" role="tab" tabindex="0" :aria-selected="section === 'grants'"
          @keydown.enter.space.prevent="section = 'grants'">{{ canGrant ? '权限设置' : '权限清单' }}</n-tab>
        <n-tab name="operations" role="tab" tabindex="0" :aria-selected="section === 'operations'"
          @keydown.enter.space.prevent="section = 'operations'">插件功能</n-tab>
        <n-tab name="package" role="tab" tabindex="0" :aria-selected="section === 'package'"
          @keydown.enter.space.prevent="section = 'package'">安装信息</n-tab>
      </n-tabs>
      <n-scrollbar :key="section" style="min-height: 0; flex: 1">
        <div v-if="section === 'grants'" class="panel">
          <n-flex v-if="detail.manifest.runtime === 'java'" align="center">
            <n-tag size="small" :bordered="false" :type="detail.processId ? 'success' : detail.installation.enabled ? 'error' : 'default'">
              {{ detail.processId ? '运行中 · PID ' + detail.processId : detail.installation.enabled ? '进程未就绪' : '未启用' }}
            </n-tag>
            <n-text depth="3">Java · {{ Object.keys(detail.manifest.pages ?? {}).length }} 个页面 · {{ Object.keys(detail.manifest.migrations ?? {}).length }} 项迁移</n-text>
            <n-button text type="primary" :disabled="saving" @click="loadDetail">重新检查</n-button>
          </n-flex>
          <n-alert v-if="detail.runtimeError" type="error" title="上次运行异常">{{ detail.runtimeError }}</n-alert>
          <n-alert v-if="detail.retainedVersion" :type="detail.previousDigest ? 'warning' : 'info'" title="发现上次卸载时保留的数据">
            启用后将接回 {{ detail.retainedVersion }} 版的业务表和附件。原权限不会自动恢复。
            <div v-if="detail.previousDigest" class="consent">
              <n-checkbox v-model:checked="replaceAccepted" :disabled="saving || !canGrant">
                安装包已变化，我确认允许当前版本接管原数据
              </n-checkbox>
            </div>
          </n-alert>
          <n-alert v-else-if="detail.previousDigest" type="warning" title="切换活动版本">
            当前版本 {{ detail.activeVersion }} 将在新版本就绪后停用。迁移期间本插件的请求可能短暂等待，已打开的页面需要重新加载。
            <div v-if="detail.activeGrants?.length">原授权：{{ detail.activeGrants.map(capabilityLabel).join('、') }}</div>
            <div class="consent">
              <n-checkbox v-model:checked="replaceAccepted" :disabled="saving || !canGrant">
                确认从 {{ detail.activeVersion }} 切换到 {{ detail.installation.version }}
              </n-checkbox>
            </div>
          </n-alert>
          <n-alert v-if="activationIssues.length || detail.databaseIssue"
            :type="activationIssues.length ? 'warning' : 'info'">
            <div v-for="issue in activationIssues" :key="issue">{{ issue }}</div>
            <div v-if="detail.databaseIssue && !detail.manifest.capabilities['plugin.storage']?.required">
              <template v-if="!selectedGrants.includes('plugin.storage')">{{ detail.databaseIssue }}。</template>
              不勾选数据库访问仍可使用其他功能。
            </div>
            <n-button secondary :disabled="saving" @click="loadDetail">
              <template #icon><AppIcon name="refresh-cw" /></template>重新检查
            </n-button>
          </n-alert>

          <n-checkbox-group v-if="Object.keys(detail.manifest.capabilities).length"
            v-model:value="selectedGrants" :disabled="saving">
            <div class="grants">
              <div v-for="(cap, code) in detail.manifest.capabilities" :key="code" class="grant"
                :class="{ selected: selectedGrants.includes(code) }" :title="code">
                <n-checkbox v-if="canGrant" :value="code" class="grant-choice">
                  <span class="grant-label">{{ capabilityLabel(code) }}</span>
                  <span class="reason">{{ cap.reason }}</span>
                </n-checkbox>
                <div v-else>
                  <span class="grant-label">{{ capabilityLabel(code) }}</span>
                  <span class="reason">{{ cap.reason }}</span>
                </div>
                <n-tag size="small" :bordered="false" :type="cap.required ? 'info' : 'default'">
                  {{ cap.required ? '必需' : '可选' }}
                </n-tag>
              </div>
            </div>
          </n-checkbox-group>
          <n-empty v-else description="未申请权限" />
          <PluginDatabase v-if="detail.manifest.database" :manifest="detail.manifest" :writes="databaseWrites" />
          <n-alert v-if="needsRiskConsent" type="warning" title="第三方插件未通过官方核验">
            <template v-if="detail.manifest.capabilities['plugin.frontend']">
              插件脚本会直接在后台运行，可读取页面内容和浏览器存储，并以当前登录用户的身份发起请求。请只启用可信来源的插件。
            </template>
            <template v-else>请先核对来源和权限范围，确认仅对当前安装包生效。</template>
            <div v-if="canGrant" class="consent">
              <n-checkbox v-model:checked="riskAccepted" :disabled="saving">
                我已了解风险，同意运行此版本的插件
              </n-checkbox>
            </div>
          </n-alert>
        </div>
        <div v-else-if="section === 'operations'" class="panel">
          <n-list v-if="Object.keys(detail.manifest.operations).length">
            <n-list-item v-for="(op, code) in detail.manifest.operations" :key="code">
              <n-flex align="center" :size="8">
                <strong>{{ op.title }}</strong>
                <n-text v-if="op.method" code>{{ op.method }} {{ op.path }}</n-text>
                <n-text depth="3">{{ code }}</n-text>
                <n-tag v-if="op.acceptFile" size="small">可上传附件</n-tag>
                <n-tag v-if="op.public" type="warning" size="small">允许匿名访问</n-tag>
              </n-flex>
              <n-text v-if="op.action" depth="2">
                {{ op.action === 'page' ? '宿主工作区' : capabilityLabel(op.action) }}
              </n-text>
            </n-list-item>
          </n-list>
          <n-empty v-else description="未声明操作" />
        </div>
        <div v-else class="panel">
          <n-descriptions :column="2" label-placement="top" size="small">
            <n-descriptions-item label="安装时间">{{ detail.installation.createTime }}</n-descriptions-item>
            <n-descriptions-item label="包大小">{{ formatFileSize(detail.installation.packageSize) }}</n-descriptions-item>
            <n-descriptions-item label="已授权能力">{{ detail.installation.grantedCapabilityCount }} 项</n-descriptions-item>
            <n-descriptions-item label="来源">
              {{ detail.installation.official ? '官方 GitHub 仓库已核验' : '未核验为官方包' }}
            </n-descriptions-item>
            <n-descriptions-item label="SHA-256" :span="2"><code>{{ detail.installation.sha256 }}</code></n-descriptions-item>
            <n-descriptions-item v-for="(digest, file) in detail.manifest.migrations" :key="file" :label="String(file)" :span="2">
              <code>{{ digest }}</code>
            </n-descriptions-item>
          </n-descriptions>
        </div>
      </n-scrollbar>
    </n-el>
    <template v-if="detail" #footer>
      <n-el>
        <n-alert v-if="configError" type="error" class="save-error">{{ configError }}</n-alert>
        <n-flex justify="space-between" align="center">
          <n-flex :size="8">
            <n-button v-if="user.hasPermission('system:plugin:uninstall')" type="error"
              secondary :disabled="saving" @click="emit('uninstall', detail.installation)">
              <template #icon><AppIcon name="trash-2" /></template>卸载
            </n-button>
            <n-button v-if="canConfigure && detail.installation.enabled" type="warning"
              secondary :disabled="saving" @click="confirmDisable">停用</n-button>
          </n-flex>
          <n-flex :size="8" align="center">
            <n-button v-if="canActivate && detail.installation.enabled && props.workspaceRoutes.has('/plugins/' + detail.installation.pluginId)" type="info"
              secondary :disabled="saving" @click="emit('open', detail.installation)">
              <template #icon><AppIcon name="external-link" /></template>打开插件
            </n-button>
            <template v-if="canGrant && section === 'grants'">
              <n-text v-if="missingGrants" type="warning">还有 {{ missingGrants }} 项必需权限</n-text>
              <n-text v-else-if="needsRiskConsent && !riskAccepted" type="warning">请确认第三方插件风险</n-text>
              <n-button type="primary" class="whim-button--with-icon" :loading="saving" :disabled="enableDisabled" @click="enablePlugin">
                <template #icon><AppIcon :name="detail.installation.enabled ? 'check' : 'power'" /></template>
                {{ detail.retainedVersion ? '启用并恢复数据' : detail.previousDigest ? '切换版本' : detail.installation.enabled ? '保存授权' : '启用插件' }}
              </n-button>
            </template>
            <n-button v-else :disabled="saving" @click="id = null">关闭</n-button>
          </n-flex>
        </n-flex>
      </n-el>
    </template>
  </n-modal>
</template>

<style scoped>
.heading {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-right: 12px;
}

.loading-state {
  display: grid;
  flex: 1;
  min-height: 0;
  place-items: center;
}

.load-error {
  margin-block: auto;
  min-height: 0;
  overflow-y: auto;
  overflow-wrap: anywhere;
}

.detail-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}

.panel, .grants {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  overflow-wrap: anywhere;
}

.panel {
  padding: 16px 2px 20px;
}

.grants {
  gap: 8px;
}

.grant {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  border: 1px solid var(--divider-color);
  border-radius: 8px;
  padding: 13px 14px;
}

.grant-choice {
  flex: 1;
  min-width: 0;
}

.grant:focus-within, .grant.selected {
  border-color: color-mix(in srgb, var(--primary-color) 60%, transparent);
  background: color-mix(in srgb, var(--primary-color) 5%, transparent);
}

.grant-label {
  font-weight: var(--font-weight-strong);
  unicode-bidi: isolate;
}

.reason {
  display: block;
  margin-top: 4px;
  color: var(--text-color-3);
}

.consent {
  margin-top: 10px;
}

.save-error {
  margin-bottom: 12px;
}

code {
  user-select: all;
}
</style>
