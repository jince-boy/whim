import { computed } from 'vue'
import { usePermissionStore } from '@/stores/modules/permission'
import { findMenuPath, getVisibleMenus } from '@/utils/menu'
import { capabilities } from '../homeContent'

/** 框架介绍对所有首页用户可见，快捷入口跟随当前账号的授权菜单。 */
export function useHome() {
  const navigation = usePermissionStore()

  const sections = computed(() => {
    const menus = getVisibleMenus(navigation.menus)
    const routes = new Map(navigation.dynamicRoutes.map((route) => [route.menuId, route]))

    return capabilities.map((item) => ({
      ...item,
      links: item.menuIds.flatMap((id) => {
        // 只有已注册且可见的页面才提供快捷入口，内嵌页面也使用侧栏生成的站内目标。
        const route = routes.get(id)
        if (!route?.viewPath) return []
        const menu = findMenuPath(menus, route.name).at(-1)
        if (!menu?.target || menu.disabled || menu.directory) return []
        return [{ key: id, name: menu.name, target: menu.target }]
      }),
    }))
  })

  return { sections }
}
