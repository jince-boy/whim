import { mountPluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Home from './views/home/index.vue'

mountPluginApp({ pluginId: '__PLUGIN_ID__', page: 'home', root: Home }).catch(error => {
  const root = document.getElementById('app')
  if (root) root.textContent = error.message
})
