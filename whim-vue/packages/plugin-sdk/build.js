import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { pageKey } from './index.js'

/** 在插件工程的构建进程收集组件声明。HTML、事件和脚本都不下发给宿主。 */
export async function buildPlugin(component) {
  const { version } = JSON.parse(await readFile('package.json', 'utf8'))
  const page = { version, actions: Object.create(null), forms: Object.create(null) }
  const app = createSSRApp(component)
  app.provide(pageKey, page)
  app.config.warnHandler = message => { throw new Error('页面编译失败：' + message) }
  const rendered = await renderToString(app)
  if (rendered.replace(/<!--[\s\S]*?-->/g, '').trim()) {
    throw new Error('请使用 SDK 的页面组件，不能传入自定义 HTML 或脚本')
  }
  if (!page.collection) throw new Error('插件未声明列表页面')
  if (!Object.keys(page.collection.view.details).length) delete page.collection.view.details
  await mkdir('dist', { recursive: true })
  await writeFile('dist/whim-page.json', JSON.stringify(page, null, 2) + '\n')
}
