#!/usr/bin/env node
import { createHash } from 'node:crypto'
import { lstat, mkdir, readFile, writeFile } from 'node:fs/promises'
import { basename, join, resolve } from 'node:path'
import { zipSync } from 'fflate'

const root = resolve(process.argv[2] || '.')
const project = process.argv[3] === '--project'

// 仅按固定路径读取普通数据文件。打包不导入插件模块，也不执行插件工程的脚本。
async function readSource(relative, maxSize = 256 * 1024) {
  const path = join(root, relative)
  const stat = await lstat(path)
  if (!stat.isFile() || stat.size > maxSize) throw new Error('声明文件类型或大小不符合要求：' + relative)
  return new TextDecoder('utf-8', { fatal: true }).decode(await readFile(path)).replace(/\r\n?/g, '\n')
}

let source = await readSource('whim-plugin.json')
const manifest = JSON.parse(source)
if (manifest.manifestVersion !== 2 || JSON.stringify(manifest.supportedApiVersions) !== '[4]'
  || manifest.backendEntry || manifest.frontendEntry || manifest.runtime || manifest.migrationDirectory
  || typeof manifest.version !== 'string' || !/^\d+\.\d+\.\d+(?:-[a-zA-Z0-9.-]+)?(?:\+[a-zA-Z0-9.-]+)?$/.test(manifest.version)) {
  throw new Error('需要 API 4 声明式清单和有效版本号')
}
if (project) {
  const { assembleProject } = await import('./project.mjs')
  const backend = JSON.parse(await readSource('backend/target/whim-operations.json', 512 * 1024))
  const page = JSON.parse(await readSource('frontend/dist/whim-page.json'))
  source = assembleProject(manifest, backend, page)
} else if (!manifest.operations) {
  throw new Error('工程清单需要先构建 Java 和 Vue，请在 frontend 目录运行 npm run package')
}
const bytes = new TextEncoder().encode(source)
if (bytes.length > 256 * 1024) throw new Error('安装清单超过 256 KiB')
const files = { 'whim-plugin.json': bytes }
const logo = join(root, 'logo.png')
const image = await lstat(logo).catch(error => {
  if (error.code !== 'ENOENT') throw error
})
if (image) {
  if (!image.isFile() || image.size > 1024 * 1024) throw new Error('logo.png 必须是大小不超过 1 MiB 的普通文件')
  const content = await readFile(logo)
  if (!content.subarray(0, 8).equals(Buffer.from('89504e470d0a1a0a', 'hex'))) throw new Error('logo.png 需要使用 PNG 格式')
  files['logo.png'] = content
}
const archive = zipSync(files, { level: 9, mtime: new Date(2000, 0, 1) })
if (archive.length > 64 * 1024 * 1024) throw new Error('安装包超过 64 MiB')
const name = basename(root) + '-' + manifest.version + '.zip'
await mkdir(join(root, 'dist'), { recursive: true })
if (project) await writeFile(join(root, 'dist', 'whim-plugin.json'), bytes)
await writeFile(join(root, 'dist', name), archive)
console.info(name, 'SHA-256', createHash('sha256').update(archive).digest('hex'))
