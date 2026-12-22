import { mountPluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Releases from './views/releases/index.vue'

mountPluginApp({ pluginId: 'appPackage', page: 'releases', root: Releases }).catch(error => {
  const root = document.getElementById('app')
  if (root) root.textContent = error.message
})
