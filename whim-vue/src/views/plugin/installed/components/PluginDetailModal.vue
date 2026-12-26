<script setup lang="ts">
import AppIcon from '@/components/appIcon/AppIcon.vue'
import type { InstalledPlugin, PluginHistory } from '../hooks/types'
import { pluginRiskNotice, usePluginDetail } from '../hooks/usePluginDetail'
import PluginIdentity from './PluginIdentity.vue'
import PluginStatus from './PluginStatus.vue'
import PluginInstallationInfo from './PluginInstallationInfo.vue'

const id = defineModel<InstalledPlugin['id'] | null>({ required: true })
const emit = defineEmits<{ configured: []; switchVersion: [row: PluginHistory['versions'][number], name: string] }>()
const {
  settings, settingsError, showSettings, saveSettings,
  detail, loading, detailError, section, history, historyError, stages, canGrant, needsRiskConsent,
  selectedGrants, riskAccepted, missingGrants, activationIssues, grantDisabledReason,
  saving, configError, loadDetail, capabilityLabel, savePluginGrants, copyDigest,
} = usePluginDetail(id, emit)
</script>

<template>
  <n-modal
    :show="id !== null"
    preset="card"
    style="width: min(730px, calc(100vw - 28px)); height: min(660px, calc(100dvh - 32px)); border-radius: 14px; --detail-gutter: min(4vw, 22px)"
    aria-label="插件详情"
    :bordered="false"
    :segmented="{ footer: true }"
    :closable="!saving"
    :mask-closable="!saving"
    :close-on-esc="!saving"
    header-style="padding: 22px var(--detail-gutter) 10px"
    content-style="min-height: 0; padding: 0; display: flex; flex-direction: column"
    footer-style="padding: 14px var(--detail-gutter)"
    @update:show="id = null"
  >
    <template #header>
      <n-el v-if="detail" class="heading">
        <PluginIdentity :plugin="detail.installation" />
        <PluginStatus class="status" :enabled="detail.installation.enabled" />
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
      <n-tabs v-model:value="section" class="detail-tabs" type="line" size="small" role="tablist" aria-label="插件详情栏目">
        <n-tab name="grants" role="tab" tabindex="0" :aria-selected="section === 'grants'"
          @keydown.enter.space.prevent="section = 'grants'">{{ canGrant ? '权限设置' : '权限清单' }}</n-tab>
        <n-tab name="operations" role="tab" tabindex="0" :aria-selected="section === 'operations'"
          @keydown.enter.space.prevent="section = 'operations'">插件功能</n-tab>
        <n-tab name="package" role="tab" tabindex="0" :aria-selected="section === 'package'"
          @keydown.enter.space.prevent="section = 'package'">安装信息</n-tab>
        <n-tab v-if="showSettings" name="settings" role="tab" tabindex="0" :aria-selected="section === 'settings'"
          @keydown.enter.space.prevent="section = 'settings'">运行配置</n-tab>
        <n-tab name="versions" role="tab" tabindex="0" :aria-selected="section === 'versions'"
          @keydown.enter.space.prevent="section = 'versions'">版本与记录</n-tab>
      </n-tabs>
      <n-scrollbar :key="section" style="min-height: 0; flex: 1">
        <div v-if="section === 'grants'" class="panel">
          <n-flex align="center" :size="[10, 6]">
            <n-text depth="3" class="runtime-summary">
              <AppIcon name="cpu" /> Java · {{ Object.keys(detail.manifest.pages ?? {}).length }} 个页面 · {{ Object.keys(detail.manifest.migrations ?? {}).length }} 项迁移
            </n-text>
            <n-button text type="primary" class="refresh" :disabled="saving" @click="loadDetail">
              <template #icon><AppIcon name="refresh-cw" /></template>重新检查
            </n-button>
          </n-flex>
          <n-alert v-if="detail.runtimeError" type="error" title="上次运行异常">{{ detail.runtimeError }}</n-alert>
          <n-alert v-if="detail.retainedVersion" :type="detail.previousDigest ? 'warning' : 'info'" title="发现原版本保留的业务数据">
            启用后将接回 {{ detail.retainedVersion }} 版的业务表和附件。原权限不会自动恢复。
          </n-alert>
          <n-alert v-else-if="detail.previousDigest" type="info" title="其他版本正在运行">
            保存权限不会切换版本。当前运行版本为 {{ detail.activeVersion }}。
            <div v-if="detail.activeGrants?.length">原授权：{{ detail.activeGrants.map(capabilityLabel).join('、') }}</div>
          </n-alert>
          <n-alert v-if="activationIssues.length" type="warning">
            <div v-for="issue in activationIssues" :key="issue">{{ issue }}</div>
            <n-button secondary :disabled="saving" @click="loadDetail">
              <template #icon><AppIcon name="refresh-cw" /></template>重新检查
            </n-button>
          </n-alert>

          <n-alert v-if="needsRiskConsent" type="warning" title="本地第三方插件运行风险" class="risk-notice">
            <template #icon><AppIcon name="shield-alert" /></template>
            {{ pluginRiskNotice }}
            <div v-if="canGrant" class="consent">
              <n-checkbox v-model:checked="riskAccepted" :disabled="saving">
                我已了解风险，同意运行此安装包
              </n-checkbox>
            </div>
          </n-alert>
          <n-checkbox-group v-if="Object.keys(detail.manifest.capabilities).length"
            v-model:value="selectedGrants" :disabled="saving">
            <div class="grants">
              <n-flex v-if="canGrant" align="center" justify="space-between" :size="6">
                <strong>申请权限</strong>
                <span role="status">
                  <n-text v-if="missingGrants" type="warning">还需勾选 {{ missingGrants }} 项必需权限</n-text>
                  <n-text v-else depth="3">已选择 {{ selectedGrants.length }} 项</n-text>
                </span>
              </n-flex>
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
                <n-tag v-if="cap.required" size="small" :bordered="false"
                  :type="canGrant && !selectedGrants.includes(code) ? 'warning' : 'info'">
                  必需
                </n-tag>
                <n-tag v-else size="small" :bordered="false">可选</n-tag>
              </div>
            </div>
          </n-checkbox-group>
          <n-empty v-else description="未申请权限" />
        </div>
        <div v-else-if="section === 'settings'" class="panel">
          <n-alert v-if="settingsError" type="error">{{ settingsError }}</n-alert>
          <template v-if="settings">
            <n-text depth="3">仅保存到 {{ detail.installation.version }} 版。请勿填写口令或密钥。</n-text>
            <n-form label-placement="top" :disabled="saving">
              <n-form-item v-for="(field, key) in detail.manifest.settings" :key="key" :label="field.title">
                <n-switch v-if="field.type === 'boolean'" :value="Boolean(settings[key])"
                  @update:value="settings[key] = $event" />
                <n-input-number v-else-if="field.type === 'integer'" :value="Number(settings[key])" :precision="0"
                  :min="-2147483648" :max="2147483647" @update:value="settings[key] = $event ?? field.default" />
                <n-input v-else :value="String(settings[key])" maxlength="1024" @update:value="settings[key] = $event" />
              </n-form-item>
            </n-form>
            <n-flex justify="end"><n-button type="primary" :loading="saving" @click="saveSettings">保存配置</n-button></n-flex>
          </template>
          <n-spin v-else-if="!settingsError" />
        </div>
        <div v-else-if="section === 'operations'" class="panel">
          <n-text v-for="(job, key) in detail.manifest.jobs" :key="key">定时任务 · {{ job.title }} · {{ job.cron }}</n-text>
          <n-text v-for="(sub, key) in detail.manifest.subscriptions" :key="key">订阅 · {{ sub.title }} · {{ sub.pluginId }} / {{ sub.event }}</n-text>
          <n-text v-for="(event, key) in detail.manifest.publishes" :key="key">发布 · {{ event.title }} · {{ key }}</n-text>
          <n-text v-for="(service, key) in detail.manifest.services" :key="key">服务 · {{ service.title }} · {{ key }}</n-text>
          <n-text v-for="(dep, key) in detail.manifest.dependencies" :key="key">
            依赖 · {{ key }} · {{ dep.minVersion || '不限' }} 至 {{ dep.maxVersion || '不限' }} {{ dep.services?.join('、') }}
          </n-text>
          <n-list v-if="Object.keys(detail.manifest.operations).length">
            <n-list-item v-for="(op, code) in detail.manifest.operations" :key="code">
              <n-flex align="center" :size="8">
                <strong>{{ op.title }}</strong>
                <n-text v-if="op.method" code>{{ op.method }} {{ op.path }}</n-text>
                <n-text depth="3">{{ code }}</n-text>
                <n-tag v-if="op.transport === 'upload' || op.transport === 'optionalUpload'" size="small">可上传附件</n-tag>
                <n-tag v-if="op.transport?.startsWith('public')" type="warning" size="small">允许匿名访问</n-tag>
              </n-flex>
            </n-list-item>
          </n-list>
          <n-empty v-else description="未声明操作" />
        </div>
        <div v-else-if="section === 'versions'" class="panel">
          <n-alert v-if="historyError" type="error">{{ historyError }}</n-alert>
          <n-spin v-else-if="!history" />
          <template v-else>
            <n-text depth="3">切换前会核对权限和迁移。回退代码不会撤销已执行的 SQL。</n-text>
            <div v-for="row in history.versions" :key="row.id">
              <n-flex align="center">
                <n-text strong>{{ row.version }}</n-text>
                <n-tag v-if="row.enabled" size="small" type="success">运行版本</n-tag>
                <n-text depth="3">{{ Object.keys(row.capabilities).length }} 项能力 · {{ Object.keys(row.migrations).length }} 项迁移</n-text>
                <n-button v-if="row.id !== id" size="small" text @click="id = row.id">查看权限</n-button>
                <n-button v-if="canGrant && !row.enabled" size="small" secondary type="primary"
                  :disabled="!!row.blockedReason" @click="emit('switchVersion', row, detail.installation.name)">
                  切换到此版本
                </n-button>
              </n-flex>
              <n-text v-if="row.blockedReason" type="warning">{{ row.blockedReason }}</n-text>
            </div>
            <n-divider>操作记录</n-divider>
            <n-empty v-if="!history.operations.length" description="暂无操作记录" />
            <div v-for="(operation, index) in history.operations" :key="index">
              <n-flex align="center">
                <n-text strong>{{ operation.action }} · {{ operation.version || operation.sha256.slice(0, 12) }}</n-text>
                <n-tag size="small" :type="operation.stage === 'FAILED' ? 'error' : operation.stage === 'SUCCESS' ? 'success' : 'info'">
                  {{ stages[operation.stage] || operation.stage }}
                </n-tag>
                <n-text depth="3">{{ operation.time }} · 操作人 {{ operation.operatorId ?? '系统' }}</n-text>
              </n-flex>
              <n-text v-if="operation.failureReason" type="error">{{ operation.failureReason }}</n-text>
            </div>
          </template>
        </div>
        <div v-else class="panel">
          <PluginInstallationInfo :installation="detail.installation" :migrations="detail.manifest.migrations" @copy="copyDigest" />
        </div>
      </n-scrollbar>
    </n-el>
    <template v-if="detail" #footer>
      <n-el>
        <n-alert v-if="configError" type="error" class="save-error">{{ configError }}</n-alert>
        <n-flex justify="end" align="center">
          <n-button :disabled="saving" @click="id = null">{{ canGrant && section === 'grants' ? '取消' : '关闭' }}</n-button>
          <n-tooltip v-if="canGrant && section === 'grants'" :disabled="!grantDisabledReason" :to="false" placement="top-end">
            <template #trigger>
              <span class="submit-action">
                <n-button type="primary" class="whim-button--with-icon" :loading="saving" :disabled="!!grantDisabledReason"
                  :aria-description="grantDisabledReason" @click="savePluginGrants">
                  <template #icon><AppIcon name="check" /></template>保存授权
                </n-button>
              </span>
            </template>
            {{ grantDisabledReason }}
          </n-tooltip>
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

.status {
  margin-inline-start: auto;
}

.loading-state {
  display: grid;
  flex: 1;
  min-height: 0;
  place-items: center;
}

.detail-tabs, .load-error {
  padding-inline: var(--detail-gutter);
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
  padding: 16px calc(var(--detail-gutter) + 2px) 20px;
}

.refresh {
  margin-inline-start: auto;
}

.risk-notice {
  border-radius: 8px;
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

.submit-action {
  display: flex;
}

@media (max-width: 500px) {
  .runtime-summary {
    order: 1;
    width: 100%;
  }

  .heading {
    gap: 6px;
    margin-right: 6px;
  }
}
</style>
