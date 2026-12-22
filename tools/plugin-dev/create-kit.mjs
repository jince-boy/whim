import { cpSync, copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createHash } from 'node:crypto'

const here = dirname(fileURLToPath(import.meta.url))
const root = resolve(here, '../..')
const output = resolve(process.argv[2] || join(here, 'target/whim-kit'))
if (existsSync(output)) throw new Error('请选择尚不存在的开发包输出目录')
const read = path => readFileSync(path, 'utf8')
const hash = path => createHash('sha256').update(readFileSync(path)).digest('hex')
const sdk = join(root, 'whim-vue/packages/plugin-sdk')
const version = JSON.parse(read(join(sdk, 'package.json'))).version
const npm = 'whim-plugin-sdk-' + version + '.tgz'
const jar = readdirSync(join(root, 'whim-start/target')).filter(name => /^whim-start-[0-9.]+\.jar$/.test(name))
if (jar.length !== 1) throw new Error('请先构建唯一的 Whim 宿主 JAR')
mkdirSync(output, { recursive: true })
for (const name of ['whim-plugin.mjs', 'PluginRoutes.java', 'template', 'README.md']) {
  cpSync(join(here, name), join(output, name), { recursive: true })
}
copyFileSync(join(sdk, 'target', npm), join(output, npm))
copyFileSync(join(root, 'whim-start/target', jar[0]), join(output, 'whim-start.jar'))
cpSync(join(root, 'whim-vue/target/production-build'), join(output, 'admin'), { recursive: true })

// 只收集当前 reactor 明确输出的 POM 和框架依赖，绝不归档用户的 Maven 仓库、配置或授权文件。
const framework = join(root, 'whim-framework')
const pom = directory => read(join(directory, 'target/.flattened-pom.xml'))
const modules = Array.from(pom(framework).matchAll(/<module>([a-zA-Z0-9_-]+)<\/module>/g), match => match[1])
if (!modules.includes('whim-plugin-sdk') || !modules.includes('whim-plugin-parent')) throw new Error('未找到完整的后端 SDK')
for (const directory of [root, framework, ...modules.map(name => join(framework, name))]) {
  const xml = pom(directory)
  const header = xml.split('</parent>').at(-1).split(/<properties>|<dependencies>|<modules>|<build>/)[0]
  const artifact = header.match(/<artifactId>([\w.-]+)<\/artifactId>/)?.[1]
  const revision = header.match(/<version>([\w.-]+)<\/version>/)?.[1] ??
    xml.match(/<parent>[\s\S]*?<version>([\w.-]+)<\/version>/)?.[1]
  if (!artifact || !revision) throw new Error('模块坐标尚未解析 ' + directory)
  const path = join(output, 'repository/com/whim', artifact, revision)
  mkdirSync(path, { recursive: true })
  const base = artifact + '-' + revision
  writeFileSync(join(path, base + '.pom'), xml)
  if (!header.includes('<packaging>pom</packaging>')) {
    copyFileSync(join(directory, 'target', base + '.jar'), join(path, base + '.jar'))
  }
}
const sums = [npm, 'whim-start.jar', 'whim-plugin.mjs', 'PluginRoutes.java']
writeFileSync(join(output, 'SHA256SUMS'), sums.map(file => hash(join(output, file)) + '  ' + file).join('\n') + '\n')
console.log('开发包已生成 ' + output)
