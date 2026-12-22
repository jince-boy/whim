import { computed, shallowRef } from 'vue'
import { darkTheme, lightTheme, type MessageApi } from 'naive-ui'
import { getThemeOverrides } from '@/config/NaiveTheme'
import { createDictionaryReader } from '@/utils/dictionary'
import type { PluginContext } from './protocol'

// 每个版本的 iframe 独占模块实例，刷新授权时整份替换，不持久化身份信息。
export const currentContext = shallowRef<PluginContext>()

function readContext(): PluginContext {
  if (!currentContext.value) throw new Error('插件页面尚未连接')
  return currentContext.value
}

export function usePluginContext() {
  return computed(readContext)
}

export function useUserStore() {
  const permissions = computed(() => {
    const { pluginId, operations } = readContext()
    return operations.map((name) => 'plugin:' + pluginId + ':' + name)
  })
  return {
    get displayName() {
      return readContext().displayName
    },
    get roleCode() {
      return readContext().roleCode ?? []
    },
    // 即使登录人是超级管理员，当前插件也只能使用已授予的操作。
    superAdministrator: false,
    get permissionCode() {
      return permissions.value
    },
    hasPermission(permission: string) {
      return permissions.value.includes(permission)
    },
  }
}

export function useDictStore() {
  return createDictionaryReader((type) => {
    const items = readContext().dictionaries
    return items && Object.hasOwn(items, type) ? items[type]! : []
  })
}

export function useThemeStore() {
  return {
    get config() {
      return readContext().theme
    },
    get getTheme() {
      return readContext().theme.dark ? darkTheme : lightTheme
    },
    get getThemeOverrides() {
      const { dark, primaryColor } = readContext().theme
      return getThemeOverrides(dark, primaryColor)
    },
  }
}

export const currentMessage = shallowRef<MessageApi>()

/** 复用已挂载在插件自身主题下的消息组件。 */
export const message: MessageApi = new Proxy({} as MessageApi, {
  get(_, key) {
    if (!currentMessage.value) throw new Error('插件消息组件尚未挂载')
    return Reflect.get(currentMessage.value, key)
  },
})
