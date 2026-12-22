import { definePluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Home from './views/home/index.vue'

export default definePluginApp({ pluginId: '__PLUGIN_ID__', page: 'home', root: Home })
