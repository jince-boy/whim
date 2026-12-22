import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { useUserStore } from '@/stores/modules/user'
import { fetchPluginMarket } from './api'
import type { PluginMarket } from './types'

/** 只在进入插件市场时读取清单，直接检索已返回的完整市场数据。 */
export function usePluginMarket(tab: Ref<'installed' | 'market'>) {
  const user = useUserStore()
  const market = ref<PluginMarket>()
  const keyword = ref('')
  const loadingMarket = ref(false)
  const marketError = ref('')
  const plugins = computed(() => {
    const term = keyword.value.trim().toLowerCase()
    const items = market.value?.plugins ?? []
    if (!term) return items
    return items.filter(plugin => [plugin.name, plugin.pluginId, plugin.version, plugin.description]
      .some(value => value.toLowerCase().includes(term)))
  })

  let catalogRequest: AbortController | undefined
  onScopeDispose(() => catalogRequest?.abort())

  /** 每次进入市场都重新核对已安装状态，避免旧版本标记残留。 */
  async function loadMarket() {
    catalogRequest?.abort()
    const controller = new AbortController()
    catalogRequest = controller
    loadingMarket.value = true
    marketError.value = ''
    try {
      const result = await fetchPluginMarket(controller.signal)
      if (result.code !== 200) throw new Error(result.message)
      if (!controller.signal.aborted) market.value = result.data
    } catch (cause) {
      if (!controller.signal.aborted) {
        market.value = undefined
        marketError.value = cause instanceof Error ? cause.message : '加载插件市场失败'
      }
    } finally {
      if (!controller.signal.aborted) loadingMarket.value = false
    }
  }

  watch(() => tab.value === 'market' && user.hasPermission('system:plugin:page'), visible => {
    if (visible) void loadMarket()
    else {
      catalogRequest?.abort()
      loadingMarket.value = false
    }
  }, { immediate: true })

  return { market, keyword, plugins, loadingMarket, marketError, loadMarket }
}
