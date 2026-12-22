import type { Component } from 'vue'

/** 由开发者在前端项目根目录调用，生成 dist/whim-page.json。 */
export function buildPlugin(component: Component): Promise<void>
