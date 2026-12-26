<script setup lang="ts">
import { pageCardThemeOverrides } from '@/config/NaiveTheme'
import PageLoading from '@/components/pageLoading/PageLoading.vue'
import AppIcon from '@/components/appIcon/AppIcon.vue'
import MonitorTrend from '@/components/monitorTrend/MonitorTrend.vue'
import { usePluginMonitor } from './hooks/usePluginMonitor'

defineOptions({ name: 'MonitorPlugin' })
const { canView, loading, failed, refresh, selected, options, current, stats, trends, columns, saving, canReset, circuit, reset } = usePluginMonitor()
</script>

<template>
  <div class="plugin-monitor">
    <n-card :theme-overrides="pageCardThemeOverrides" title="插件运行概况">
      <template v-if="canView" #header-extra>
        <n-button secondary type="info" size="small" :loading="loading" @click="refresh">
          <template #icon><AppIcon name="refresh-cw" /></template>刷新
        </n-button>
      </template>
      <n-empty v-if="!canView" description="暂无插件监控查询权限" />
      <n-alert v-else-if="failed" type="warning">采集失败，已暂停自动刷新。点击刷新重试。</n-alert>
      <PageLoading v-else-if="loading && !current" />
      <n-empty v-else-if="!current" description="暂无已安装插件" />
      <template v-if="current">
        <n-flex align="center" class="summary">
          <n-select :value="current.pluginId" :options="options" filterable style="width: min(100%, 280px)"
            @update:value="selected = $event" />
          <n-tag :type="circuit || current.runtimeError ? 'error' : current.enabled ? 'success' : 'default'" size="small">
            {{ circuit ? '熔断中' : current.runtimeError ? '异常' : current.enabled ? '已启用' : '未启用' }}
          </n-tag>
          <n-text depth="3">当前宿主 · 最近 60 分钟 · 每 5 秒刷新</n-text>
        </n-flex>
        <n-alert v-if="current.runtimeError" type="error">{{ current.runtimeError }}</n-alert>
        <n-alert v-if="circuit" type="error">
          <n-flex align="center">
            {{ circuit }}
            <n-popconfirm v-if="canReset && current.enabled" @positive-click="reset">
              <template #trigger><n-button size="small" :loading="saving">解除熔断</n-button></template>
              确认故障已排除并立即允许请求？
            </n-popconfirm>
          </n-flex>
        </n-alert>
        <n-alert v-else-if="current.consecutiveFailures" type="warning">连续运行故障 {{ current.consecutiveFailures }} 次</n-alert>
        <div class="metrics">
          <n-statistic v-for="[label, value] in stats" :key="label" :label="label" :value="value" tabular-nums />
        </div>
        <n-text depth="3">请求量不含拦截。分位数取窗口内最近 2048 次调用，宿主重启后重新采集。</n-text>
      </template>
    </n-card>
    <template v-if="current && canView">
      <div class="trends">
        <MonitorTrend v-for="trend in trends" :key="trend.title" :title="trend.title" unit="次/分"
          :points="trend.points" :sample-interval="60000" :min-interval="1" />
      </div>
      <n-card :theme-overrides="pageCardThemeOverrides" title="近期异常与慢请求" size="small">
        <n-data-table v-if="current.incidents.length" size="small" :bordered="false" :data="current.incidents"
          :columns="columns" :scroll-x="660" :pagination="{ pageSize: 10, size: 'small' }" :paginate-single-page="false" />
        <n-empty v-else description="统计窗口内没有异常或慢请求" />
      </n-card>
    </template>
  </div>
</template>

<style scoped>
.plugin-monitor, .trends, .metrics { display: grid; gap: 16px; min-width: 0; grid-template-columns: minmax(0, 1fr); }
.summary { margin-bottom: 12px; }
.trends { grid-template-columns: repeat(auto-fit, minmax(min(100%, 430px), 1fr)); }
.metrics { grid-template-columns: repeat(auto-fit, minmax(145px, 1fr)); margin: 20px 0; }
</style>
