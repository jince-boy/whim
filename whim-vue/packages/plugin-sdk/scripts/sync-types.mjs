import { readFile, writeFile } from 'node:fs/promises'

/** 打包时复用宿主的组件类型，发布产物只引用 npm 包内的声明。 */
for (const component of ['dataTable', 'searchForm', 'formDialog']) {
  const source = new URL(`../../../src/components/${component}/types.ts`, import.meta.url)
  const output = new URL(`../types/${component}.d.ts`, import.meta.url)
  const declaration = (await readFile(source, 'utf8'))
    .replaceAll('\r\n', '\n')
    .replaceAll("from '@/api'", "from './http.js'")
    .replaceAll("from '../searchForm/types'", "from './searchForm.js'")
  if (/from ['"](?:@\/|\.\.\/)/.test(declaration)) {
    throw new Error(`${component} 存在未导出的宿主类型，请先补齐 SDK 类型依赖`)
  }
  await writeFile(output, declaration, 'utf8')
}
