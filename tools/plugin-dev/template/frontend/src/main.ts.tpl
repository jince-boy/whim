import { definePluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import type { Component } from 'vue'

const views = import.meta.glob<Component>('./views/*/index.vue', { eager: true, import: 'default' })
const pages = Object.fromEntries(Object.entries(views).map(([path, component]) => [path.split('/')[2]!, component]))

export default definePluginApp({ pluginId: '__PLUGIN_ID__', pages })
