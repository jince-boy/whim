import { definePluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Devices from './views/devices/index.vue'

export default definePluginApp({ pluginId: 'deviceLoan', page: 'devices', root: Devices })
