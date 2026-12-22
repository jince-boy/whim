import { mountPluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Devices from './views/devices/index.vue'

mountPluginApp({ pluginId: 'deviceLoan', page: 'devices', root: Devices }).catch(
  (error: unknown) => {
    const target = document.getElementById('app')
    if (target) target.textContent = error instanceof Error ? error.message : '设备领用页面加载失败'
  },
)
