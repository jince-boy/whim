#!/usr/bin/env node
import { createHash } from 'node:crypto'
import { lstat, mkdir, readFile, readdir, writeFile } from 'node:fs/promises'
import { basename, join, resolve } from 'node:path'
import { zipSync } from 'fflate'

const root = resolve(process.argv[2] || '.')
const sourceOnly = process.argv.includes('--source')
const files = Object.create(null)
let total = 0
let count = 0

/** 只收集项目内明确选定的构建产物或源文件，拒绝符号链接和未审核的数据库脚本。 */
async function collect(path, name) {
  const stat = await lstat(path)
  if (stat.isDirectory()) {
    for (const item of (await readdir(path)).sort()) {
      if (['target', 'node_modules', 'dist', '.git', '.idea', '.vscode'].includes(item) || item.startsWith('.env')) continue
      await collect(join(path, item), name + '/' + item)
    }
    return
  }
  if (!stat.isFile() || /\.sql$/i.test(name) || name.includes('\\') || name.includes(':') || files[name]) {
    throw new Error('不允许的插件包条目 ' + name)
  }
  total += stat.size
  if (++count > 4096 || total > 256 * 1024 * 1024) throw new Error('文件数量或展开大小超过宿主限制')
  files[name] = await readFile(path)
}

await collect(join(root, 'whim-plugin.json'), 'whim-plugin.json')
const manifest = JSON.parse(files['whim-plugin.json'].toString('utf8'))
if (!manifest.supportedApiVersions?.includes(3) || manifest.runtime || manifest.migrationDirectory
  || !/^\d+\.\d+\.\d+(?:-[a-zA-Z0-9.-]+)?$/.test(manifest.version)) {
  throw new Error('需要 API 3 清单和有效的发布版本')
}
if (sourceOnly) {
  const sources = new Set(['README.md', 'backend', 'frontend', 'migration'])
  for (const name of (await readdir(root)).sort()) {
    if (sources.has(name)) await collect(join(root, name), name)
  }
} else {
  if (manifest.backendEntry) {
    await collect(join(root, 'backend/target/classes'), 'classes')
    for (const type of [manifest.backendEntry, ...(manifest.mappers || [])]) {
      const file = files['classes/' + type.replaceAll('.', '/') + '.class']
      if (!file || file.readUInt32BE(0) !== 0xcafebabe) throw new Error('缺少已编译的 Java 类型 ' + type)
    }
  }
  if (manifest.frontendEntry) {
    if (manifest.frontendEntry !== 'ui/page.js') throw new Error('Vue 入口须为 ui/page.js')
    await collect(join(root, 'frontend/dist/page.js'), manifest.frontendEntry)
    if (files[manifest.frontendEntry].length > 256 * 1024) throw new Error('Vue 产物超过 256 KiB')
  }
}
const archive = zipSync(files, { level: 9, mtime: new Date(2000, 0, 1) })
if (archive.length > 64 * 1024 * 1024) throw new Error('安装包超过 64 MiB')
const name = basename(root) + '-' + manifest.version + (sourceOnly ? '-source' : '') + '.zip'
await mkdir(join(root, 'dist'), { recursive: true })
await writeFile(join(root, 'dist', name), archive)
console.info(name, 'SHA-256', createHash('sha256').update(archive).digest('hex'))
