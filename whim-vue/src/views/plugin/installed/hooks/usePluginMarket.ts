import { onScopeDispose, ref, watch } from 'vue'
import { useUserStore } from '@/stores/modules/user'
import { message } from '@/plugins'
import { downloadMarketPackage, fetchPluginMarket, installPlugin } from './api'
import type { MarketPlugin, PluginMarket } from './types'

/** 浏览市场版本，在安装后转到本地管理页查看授权。 */
export function usePluginMarket(openDetail: (id: string) => Promise<void>) {
  const user = useUserStore()
  const tab = ref<'market' | 'installed'>('market')
  const market = ref<PluginMarket>()
  const loadingMarket = ref(false)
  const marketError = ref('')
  const installing = ref<MarketPlugin>()
  const lifetime = new AbortController()
  let catalogRequest: AbortController | undefined
  onScopeDispose(() => {
    lifetime.abort()
    catalogRequest?.abort()
  })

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
    else catalogRequest?.abort()
  }, { immediate: true })

  async function installFromMarket(plugin: MarketPlugin) {
    if (installing.value || plugin.installed || !user.hasPermission('system:plugin:install')) return
    installing.value = plugin
    marketError.value = ''
    try {
      const file = await downloadMarketPackage(plugin, lifetime.signal)
      const result = await installPlugin(file)
      if (result.code !== 200) throw new Error(result.message)
      if (lifetime.signal.aborted) return
      message.success(result.message)
      tab.value = 'installed'
      if (user.hasPermission('system:plugin:detail')) await openDetail(result.data)
    } catch (cause) {
      if (!lifetime.signal.aborted) {
        marketError.value = cause instanceof TypeError ? '插件包下载或 SHA-256 校验失败'
          : cause instanceof Error ? cause.message : '安装插件失败'
      }
    } finally {
      installing.value = undefined
    }
  }

  return { tab, market, loadingMarket, marketError, installing, loadMarket, installFromMarket }
}
