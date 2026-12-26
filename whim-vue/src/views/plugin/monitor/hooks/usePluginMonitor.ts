import { computed, ref } from 'vue'
import dayjs from 'dayjs'
import type { DataTableColumns } from 'naive-ui'
import { useMonitorSampling } from '@/hooks/useMonitorSampling'
import { message } from '@/plugins'
import { useUserStore } from '@/stores/modules/user'
import { getPluginMonitor, resetPluginCircuit } from './api'
import type { PluginIncident } from './types'

/** 监控按插件标识切换，发布新版本时继续展示同一插件的窗口数据。 */
export function usePluginMonitor() {
  const user = useUserStore()
  const { samples, canView, loading, failed, refresh } = useMonitorSampling('monitor:plugin:query', getPluginMonitor, false)
  const selected = ref<string>()
  const saving = ref(false)
  const plugins = computed(() => samples.value.at(-1)?.plugins ?? [])
  const options = computed(() => plugins.value.map(item => ({
    label: item.name + ' · ' + item.version + (item.blockedUntil ? ' · 熔断' : !item.enabled ? ' · 未启用' : ''),
    value: item.pluginId,
  })))
  const current = computed(() => plugins.value.find(item => item.pluginId === selected.value) ?? plugins.value[0])
  const stats = computed(() => {
    const item = current.value
    if (!item) return []
    return [
      ['请求量', item.requests], ['成功', item.requests - item.failures], ['失败', item.failures],
      ['失败率', item.requests ? (100 * item.failures / item.requests).toFixed(2) + '%' : '—'],
      ['平均耗时', item.requests ? item.average.toFixed(1) + ' ms' : '—'],
      ['P95 / P99', item.requests ? item.p95 + ' / ' + item.p99 + ' ms' : '—'],
      ['当前并发 / 上限', item.concurrent + ' / ' + item.limit], ['慢请求', item.slow], ['限流或熔断拦截', item.rejected],
    ] as const
  })
  const trends = computed(() => (['requests', 'failures', 'slow', 'rejected'] as const).map((field, index) => ({
    title: ['请求量', '失败请求', '慢请求', '拦截量'][index]!,
    points: current.value?.trend.map<[number, number]>(point => [point.time, point[field]]) ?? [],
  })))
  const columns: DataTableColumns<PluginIncident> = [
    { title: '时间', key: 'time', render: item => dayjs(item.time).format('HH:mm:ss') },
    { title: '操作', key: 'operation', ellipsis: { tooltip: true } },
    { title: '耗时', key: 'elapsed', render: item => item.elapsed + ' ms' },
    { title: '诊断', key: 'reason', ellipsis: { tooltip: true } },
  ]
  const canReset = computed(() => user.hasPermission('monitor:plugin:reset'))
  const circuit = computed(() => {
    const item = current.value
    if (!item?.blockedUntil) return ''
    if (item.probing) return '正在验证恢复情况'
    if (item.blockedUntil <= Date.now()) return '等待下一次请求验证恢复情况'
    return '连续运行故障已触发熔断，' + dayjs(item.blockedUntil).format('HH:mm:ss') + ' 后允许一次恢复探测'
  })

  /** 只在操作确认后解除，保留采样历史。 */
  async function reset() {
    if (!canReset.value || !current.value || saving.value) return
    saving.value = true
    try {
      const response = await resetPluginCircuit(current.value.id)
      if (response.code === 200) {
        message.success(response.message)
        refresh()
      }
    } finally {
      saving.value = false
    }
  }

  return { canView, loading, failed, refresh, selected, options, current, stats, trends, columns, saving, canReset, circuit, reset }
}
