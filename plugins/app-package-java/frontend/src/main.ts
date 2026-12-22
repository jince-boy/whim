import { definePluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Releases from './views/releases/index.vue'

export default definePluginApp({ pluginId: 'appPackage', page: 'releases', root: Releases })
