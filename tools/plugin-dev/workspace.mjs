import { createHash } from 'node:crypto'
import { existsSync, lstatSync, mkdirSync, readdirSync, readFileSync, renameSync, statSync, unlinkSync, writeFileSync } from 'node:fs'
import { basename, dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseEnv } from 'node:util'

export const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const plugins = join(root, 'plugins')
const modules = join(plugins, 'pom.xml')
const vue = join(root, 'whim-vue')
const sdk = join(vue, 'packages/plugin-sdk')
export const adminRoot = join(vue, 'target/plugin-admin')
export const sdkDist = join(sdk, 'dist')
const read = path => readFileSync(path, 'utf8')
const namePattern = /^[a-z][a-zA-Z0-9]*(?:-[a-z0-9][a-zA-Z0-9]*)*$/
const help = `在 Whim 仓库根目录执行 node whim <命令>，Windows 也可使用 .\\whim
  doctor                         检查本地工具链和源码
  create <名称>                  创建空白插件，登记 Maven 模块和 IDEA 配置
  page <名称> <页面标识>         增加空白页面、菜单和独立访问权限
  list                           列出已登记的本地开发插件
  sync <名称>                    准备本地依赖，同步路由和前端请求方法
  check <名称>                   检查生成文件和 TypeScript 类型
  build <名称>                   构建 ZIP，用当前源码宿主验包
  dev <名称>                     构建并启动联调，支持 --reuse 和 --debug-own-code
依赖缓存完整时可加 --offline。`

function pluginNames() {
  const section = read(modules).replace(/<!--[\s\S]*?-->/g, '').match(/<modules>([\s\S]*?)<\/modules>/)
  if (!section) throw new Error('请检查 plugins/pom.xml 中的 modules 配置')
  return [...section[1].matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)].map(match => match[1])
}

function checkName(name) {
  if (!name || !namePattern.test(name) || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(name)) {
    throw new Error('请使用小写字母开头的插件名，支持字母、数字和单个短横线分词')
  }
}

// 只修改一个固定聚合 POM，不需要编辑 IDEA 私有配置。并发创建时避免覆盖另一份模块列表。
function register(name) {
  const pending = modules + '.pending'
  writeFileSync(pending, '', { flag: 'wx' })
  try {
    const xml = read(modules)
    const newline = xml.includes('\r\n') ? '\r\n' : '\n'
    const updated = xml.replace(/^([ \t]*)<\/modules>/m, '$1    <module>' + name + '</module>' + newline + '$1</modules>')
    if (updated === xml) throw new Error('请在 plugins/pom.xml 中单独一行保留 </modules>')
    writeFileSync(pending, updated)
    renameSync(pending, modules)
  } finally {
    if (existsSync(pending)) unlinkSync(pending)
  }
}

function ideaConfigurations(name) {
  const directory = join(root, '.run')
  mkdirSync(directory, { recursive: true })
  for (const [script, title] of [['dev', '开发'], ['debug', '调试启动'], ['build', '打包']]) {
    const path = join(directory, 'whim-' + name + '-' + script + '.run.xml')
    if (existsSync(path)) continue
    writeFileSync(path, `<component name="ProjectRunConfigurationManager">
  <configuration default="false" name="插件 · ${name} · ${title}" type="js.build_tools.npm">
    <package-json value="$PROJECT_DIR$/plugins/${name}/frontend/package.json" />
    <command value="run" />
    <scripts><script value="whim:${script}" /></scripts>
    <node-interpreter value="project" />
    <package-manager value="npm" />
    <method v="2" />
  </configuration>
</component>
`, { flag: 'wx' })
  }
}

// 从受版本管理的源码构建 SDK 和联调管理端，输入未变时复用本地构建结果。
export function prepareFrontend(run, offline, admin) {
  if (!existsSync(join(vue, 'node_modules/vite/bin/vite.js')) || !existsSync(join(vue, 'node_modules/vue-tsc/bin/vue-tsc.js'))) {
    run('pnpm', ['install', '--frozen-lockfile', ...(offline ? ['--offline'] : [])], vue)
  }
  const hash = createHash('sha256')
  for (const base of ['src', 'packages/plugin-sdk/src', 'packages/plugin-sdk/scripts', 'public']) {
    const path = join(vue, base)
    for (const file of readdirSync(path, { recursive: true }).sort()) {
      const absolute = join(path, file)
      if (statSync(absolute).isFile()) hash.update(base + '/' + file).update(readFileSync(absolute))
    }
  }
  for (const file of ['package.json', 'packages/plugin-sdk/package.json', 'pnpm-lock.yaml', 'index.html', 'vite.config.ts', '.env.example']) {
    hash.update(readFileSync(join(vue, file)))
  }
  const version = hash.digest('hex')
  const stamp = join(sdk, 'target/workspace.sha256')
  if (!existsSync(stamp) || read(stamp) !== version ||
      ['index.js', 'index.d.ts', 'vite.js', 'style.css'].some(file => !existsSync(join(sdk, 'dist', file)))) {
    run(process.execPath, ['packages/plugin-sdk/scripts/build.mjs'], vue)
    writeFileSync(stamp, version)
  }
  if (!admin) return
  const marker = join(vue, 'target/plugin-admin.sha256')
  if (existsSync(marker) && read(marker) === version && existsSync(join(vue, 'target/plugin-admin/index.html'))) return
  // 仅在本次构建进程内补足必填文案，保留开发者已有的 .env 和生产构建目录。
  const defaults = parseEnv(read(join(vue, '.env.example')))
  const env = { VITE_API_BASE_URL: '/api' }
  for (const key of ['VITE_APP_TITLE', 'VITE_APP_DESCRIPTION', 'VITE_APP_COPYRIGHT']) {
    env[key] = process.env[key] ?? defaults[key]
  }
  run(process.execPath, ['node_modules/vite/bin/vite.js', 'build', '--outDir', 'target/plugin-admin'], vue, 300000, false, env)
  writeFileSync(marker, version)
}

export function maven(run, offline, goals) {
  const name = basename(process.cwd())
  checkName(name)
  const project = 'plugins/' + name
  const options = ['-B', '-ntp', ...(offline ? ['-o'] : []), '-Dmaven.test.skip=true']
  // 只清理插件自己的旧 class，保留其他模块的 IDE 输出和宿主归档。
  if (goals.includes('clean')) run('mvn', [...options, '-pl', project, 'clean'], root)
  const packaging = goals.includes('package')
  const selected = packaging && !process.env.WHIM_REBUILD_LOCAL ? project + ',whim-start' : project
  run('mvn', [...options, '-pl', selected, '-am', ...(packaging ? ['-Dwhim.plugin.archive=true'] : []),
    ...goals.filter(item => item.startsWith('-D')), goals.at(-1)], root)
}

export function getHostJar(version, run, offline) {
  const jar = join(root, 'whim-start/target/whim-start-' + version + '.jar')
  if (!existsSync(jar)) {
    run('mvn', ['-B', '-ntp', ...(offline ? ['-o'] : []), '-pl', 'whim-start', '-am', '-Dmaven.test.skip=true', 'package'], root)
  }
  return jar
}

export function checkWorkspace(run) {
  const version = run('pnpm', ['--version'], vue, 20000, true).trim()
  console.log('pnpm ' + version)
  for (const path of ['whim-framework/whim-plugin-sdk/pom.xml', 'tools/plugin-dev/assembly.xml',
    'whim-vue/packages/plugin-sdk/package.json', 'plugins/pom.xml']) {
    if (!existsSync(join(root, path))) throw new Error('缺少仓库文件 ' + path)
  }
}

// 只有聚合工程中明确列出的直接子目录可以成为命令的工作目录。
export function openProject(command, args, init) {
  if (!command || ['help', '--help', '-h'].includes(command)) return console.log(help)
  const names = pluginNames()
  if (command === 'list') {
    if (!names.length) console.log('尚未创建开发插件')
    for (const name of names) {
      checkName(name)
      const path = join(plugins, name, 'src/main/plugin/whim-plugin.json')
      const manifest = existsSync(path) ? JSON.parse(read(path)) : null
      console.log(name + (manifest ? '  ' + manifest.pluginId + '  ' + manifest.name : '  工程文件缺失'))
    }
    return
  }
  if (!['create', 'page', 'sync', 'check', 'build', 'dev'].includes(command)) throw new Error(help)
  const [name, ...options] = args
  checkName(name)
  if (command === 'page') {
    const page = options.shift()
    if (!page || !/^[a-z][a-zA-Z0-9]{0,43}$/.test(page) || /^(con|prn|aux|nul|com\d|lpt\d|constructor)$/i.test(page)) {
      throw new Error('请提供小写字母开头、最多 44 位的非保留字母数字页面标识')
    }
  }
  if (options.some(value => value !== '--offline' && !(command === 'dev' && ['--reuse', '--debug-own-code'].includes(value)))) {
    throw new Error(help)
  }
  const directory = join(plugins, name)
  if (!lstatSync(plugins).isDirectory()) throw new Error('plugins 必须是仓库内的普通目录')
  if (command === 'create') {
    const key = name.replaceAll('-', '').toLowerCase()
    // 工程可以改名，已发布的插件仍沿用清单中的标识。
    for (const existing of names) {
      checkName(existing)
      const manifest = join(plugins, existing, 'src/main/plugin/whim-plugin.json')
      const id = existsSync(manifest) ? JSON.parse(read(manifest)).pluginId : existing.replaceAll('-', '')
      if (id.toLowerCase() === key) throw new Error('插件标识与已有工程 ' + existing + ' 冲突，不能重复创建')
    }
    init(directory, name)
    register(name)
    console.log('已登记 plugins/' + name + '，请在 IDEA 重新加载 Maven 项目。依赖准备中，失败可执行 node whim sync ' + name + ' 重试。')
  } else if (!names.includes(name)) {
    throw new Error('未登记的插件，请执行 node whim list 查看本地工程')
  }
  if (!existsSync(directory) || !lstatSync(directory).isDirectory()) throw new Error('请检查插件工程目录 plugins/' + name)
  ideaConfigurations(name)
  process.chdir(directory)
  if (!existsSync('.whim/dev.env')) {
    mkdirSync('.whim', { recursive: true })
    writeFileSync('.whim/dev.env', read('dev.env.example'), { flag: 'wx' })
  }
  return true
}
