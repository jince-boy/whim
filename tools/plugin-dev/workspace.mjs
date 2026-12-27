import { createHash, randomUUID } from 'node:crypto'
import { existsSync, lstatSync, mkdirSync, readdirSync, readFileSync, realpathSync, renameSync, rmSync, statSync, unlinkSync, writeFileSync } from 'node:fs'
import { basename, dirname, join, resolve } from 'node:path'
import { createInterface } from 'node:readline/promises'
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
  create <名称>                  创建空白插件，登记 Maven 模块并准备依赖
  uninstall <名称> [--yes]       永久删除本地工程并移除 Maven 登记，不影响后台安装和数据
  page <名称> <页面标识>         增加空白页面、菜单和独立访问权限
  list                           列出已登记的本地开发插件
  sync <名称>                    准备本地依赖，同步路由和前端请求方法
  check <名称>                   检查生成文件和 TypeScript 类型
  build <名称>                   构建 ZIP，用当前源码宿主验包
  dev <名称>                     构建并启动联调，支持 --reuse 和 --debug-own-code
依赖缓存完整时可加 --offline。`

function pluginNames(xml = read(modules)) {
  const section = xml.replace(/<!--[\s\S]*?-->/g, '').match(/<modules>([\s\S]*?)<\/modules>/)
  if (!section) throw new Error('请检查 plugins/pom.xml 中的 modules 配置')
  return [...section[1].matchAll(/<module>\s*([^<\s]+)\s*<\/module>/g)].map(match => match[1])
}

function checkName(name) {
  if (!name || !namePattern.test(name) || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(name)) {
    throw new Error('请使用小写字母开头的插件名，支持字母、数字和单个短横线分词')
  }
}

// 创建和卸载共用聚合 POM 的写锁，始终在同一目录中原子替换文件。
function updateModules(name, removal) {
  const pending = modules + '.pending'
  writeFileSync(pending, '', { flag: 'wx' })
  try {
    const xml = read(modules)
    let updated
    if (removal) {
      // 只匹配实际的模块元素，注释和其他模块保持原样。
      const names = pluginNames(xml)
      if (names.filter(value => value === name).length !== 1) throw new Error('插件登记已变更，请重新执行 list 确认')
      updated = xml.replace(/<!--[\s\S]*?-->|^[ \t]*<module>\s*([^<\s]+)\s*<\/module>[ \t]*(?:\r?\n|$)/gm,
        (line, moduleName) => moduleName === name ? '' : line)
      if (pluginNames(updated).includes(name)) throw new Error('请在 plugins/pom.xml 中将目标 module 单独写在一行')
    } else {
      const newline = xml.includes('\r\n') ? '\r\n' : '\n'
      updated = xml.replace(/^([ \t]*)<\/modules>/m, '$1    <module>' + name + '</module>' + newline + '$1</modules>')
      if (updated === xml) throw new Error('请在 plugins/pom.xml 中单独一行保留 </modules>')
    }
    writeFileSync(pending, updated)
    // 先在原盘暂存目录，文件被占用时不撤销登记。提交失败则恢复目录。
    if (removal?.directory) renameSync(removal.directory, removal.staged)
    try {
      renameSync(pending, modules)
    } catch (error) {
      if (removal?.directory) renameSync(removal.staged, removal.directory)
      throw error
    }
  } finally {
    if (existsSync(pending)) unlinkSync(pending)
  }
}

// 卸载仅作用于登记的直接子目录，不能接受任意路径，也不通过链接删除其他工程。
export async function uninstallProject([name, ...options]) {
  checkName(name)
  if (options.length > 1 || options.some(option => option !== '--yes')) throw new Error('用法：node whim uninstall <名称> [--yes]')
  if (!lstatSync(plugins).isDirectory() || !lstatSync(modules).isFile()) throw new Error('请检查本地插件工作区和聚合 POM')
  if (!pluginNames().includes(name)) throw new Error('未登记的插件，请执行 node whim list 查看本地工程')
  const directory = join(plugins, name)
  const original = lstatSync(directory, { throwIfNoEntry: false })
  if (original && (!original.isDirectory() || dirname(realpathSync(directory)) !== realpathSync(plugins))) {
    throw new Error('只允许卸载 plugins 下的普通工程目录')
  }
  console.log(original ? '将永久删除 ' + directory + ' 下的源码、配置、依赖及构建产物，并移除 Maven 登记。'
    : '工程目录已不存在，将移除 ' + name + ' 的 Maven 登记。')
  console.log('后台已安装的版本和业务数据不受影响。')
  if (!options.includes('--yes')) {
    if (!process.stdin.isTTY) throw new Error('非交互环境未执行删除。如已确认永久删除，请明确传入 --yes')
    const prompt = createInterface({ input: process.stdin, output: process.stdout })
    try {
      if (await prompt.question('输入工程名 ' + name + ' 确认卸载，其他输入取消：') !== name) {
        console.log('已取消卸载')
        return
      }
    } finally {
      prompt.close()
    }
  }
  const current = lstatSync(directory, { throwIfNoEntry: false })
  if (current?.ino !== original?.ino || current?.dev !== original?.dev || (current && !current.isDirectory())) {
    throw new Error('确认期间工程目录已变化，已取消卸载')
  }
  const staged = join(plugins, '.uninstall-' + randomUUID())
  updateModules(name, { directory: original && directory, staged })
  if (original) {
    try {
      rmSync(staged, { recursive: true, maxRetries: 3, retryDelay: 200 })
    } catch (error) {
      throw new Error('已移除 Maven 登记，但临时目录未清理完毕，请关闭占用文件的进程后检查 ' + staged + '（' + error.code + '）')
    }
  }
  console.log('已卸载本地插件工程 ' + name + '，请在 IDE 中重新加载 Maven 项目。')
}

// 从受版本管理的源码构建 SDK 和联调管理端，输入未变时复用本地构建结果。
export function prepareFrontend(run, offline) {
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
  return version
}

// 复用普通宿主时，只有本次验包通过且已安装的同摘要版本可使用本机 Vue 入口。
export function prepareAdmin(run, frontendVersion, developmentDigest) {
  const version = frontendVersion + ':' + developmentDigest
  const marker = join(vue, 'target/plugin-admin.sha256')
  if (existsSync(marker) && read(marker) === version && existsSync(join(vue, 'target/plugin-admin/index.html'))) return
  // 仅在本次构建进程内补足必填文案，保留开发者已有的 .env 和生产构建目录。
  const defaults = parseEnv(read(join(vue, '.env.example')))
  const env = { VITE_API_BASE_URL: '/api', VITE_WHIM_DEV_DIGEST: developmentDigest }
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
    updateModules(name)
    console.log('已登记 plugins/' + name + '，请在 IDEA 重新加载 Maven 项目。依赖准备中，失败可执行 node whim sync ' + name + ' 重试。')
  } else if (!names.includes(name)) {
    throw new Error('未登记的插件，请执行 node whim list 查看本地工程')
  }
  if (!existsSync(directory) || !lstatSync(directory).isDirectory()) throw new Error('请检查插件工程目录 plugins/' + name)
  process.chdir(directory)
  if (!existsSync('.whim/dev.env')) {
    mkdirSync('.whim', { recursive: true })
    writeFileSync('.whim/dev.env', read('dev.env.example'), { flag: 'wx' })
  }
  return true
}
