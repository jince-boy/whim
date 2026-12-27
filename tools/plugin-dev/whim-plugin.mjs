#!/usr/bin/env node
import { createHash } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { existsSync, lstatSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs'
import * as workspace from './workspace.mjs'
import { checkLocal, localSettings, serve } from './local.mjs'
import { basename, dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const [command, ...args] = process.argv.slice(2)
// PowerShell 补全目录名时可能在末尾附带路径分隔符，仍只接受单个工程名。
if (args[0]) args[0] = args[0].replace(/[\\/]+$/, '')
const offline = args.includes('--offline')
const debug = args.includes('--debug-own-code')
const projectFile = 'plugin.project.json'
const clientFile = 'frontend/src/whim.generated.ts'
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java'
const javac = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'javac') : 'javac'
const idPattern = /^[a-z][a-zA-Z0-9]{0,63}$/
const pluginDir = 'src/main/plugin'
const registration = join(pluginDir, 'registration.json')
const read = file => readFileSync(file, 'utf8')
function json(file) {
  requireValue(existsSync(file), '缺少 ' + file + '，请检查工程目录')
  try {
    return JSON.parse(read(file))
  } catch (error) {
    throw new Error(file + ' 读取失败，' + error.message)
  }
}
const write = (path, data) => writeFileSync(path, JSON.stringify(data, null, 2) + '\n')
const digest = path => createHash('sha256').update(readFileSync(path)).digest('hex')

// 宿主和 CLI 读取同一份 API 版本与 Maven revision。
function getPlatform() {
  const { root } = workspace
  const platform = json(join(root, 'whim-modules/whim-plugin/src/main/resources/whim/plugin-platform.json'))
  platform.hostVersion = read(join(root, 'pom.xml')).match(/<revision>([^<]+)<\/revision>/)?.[1]
  return platform
}

/** 构建时先按三段数字检查目标范围，线上仍由实际运行宿主再次核验。 */
function validateCompatibility(compatibility) {
  const platform = getPlatform()
  const version = value => {
    requireValue(typeof value === 'string' && /^(?:0|[1-9]\d{0,8})(?:\.(?:0|[1-9]\d{0,8})){2}$/.test(value),
      '插件兼容版本必须使用三段数字')
    return value.split('.').map(part => part.padStart(9, '0')).join('')
  }
  requireValue(compatibility && Object.keys(compatibility).every(key =>
    ['apiVersion', 'minHostVersion', 'maxHostVersion'].includes(key)), '请检查插件兼容性声明字段')
  const required = version(compatibility.apiVersion)
  const current = version(platform.apiVersion)
  const host = version(platform.hostVersion)
  requireValue(required.slice(0, 9) === current.slice(0, 9) && required <= current,
    '插件 API 与开发宿主不兼容，当前 API 为 ' + platform.apiVersion)
  requireValue((!Object.hasOwn(compatibility, 'minHostVersion') || host >= version(compatibility.minHostVersion)) &&
    (!Object.hasOwn(compatibility, 'maxHostVersion') || host < version(compatibility.maxHostVersion)),
    '开发宿主 ' + platform.hostVersion + ' 不在插件支持范围内')
}

function requireValue(valid, reason) {
  if (!valid) throw new Error(reason)
}

// Windows 下只允许固定命令和经过严格校验的模块名进入命令解释器。
function run(program, parameters, cwd = '.', timeout = 300000, capture = false, environment = {}) {
  const label = basename(program) + ' ' + (program === 'mvn' ? parameters.at(-1) : parameters[0])
  if (program === 'npm' && process.env.npm_execpath?.endsWith('npm-cli.js')) {
    parameters = [process.env.npm_execpath, ...parameters]
    program = process.execPath
  }
  const windowsCommand = process.platform === 'win32' && ['mvn', 'npm', 'pnpm'].includes(program)
  if (windowsCommand) {
    parameters = ['/d', '/s', '/c', [program + '.cmd', ...parameters].join(' ')]
    program = process.env.ComSpec || 'cmd.exe'
  }
  const result = spawnSync(program, parameters, {
    cwd, timeout, windowsHide: true, encoding: 'utf8', stdio: capture ? 'pipe' : ['ignore', 'inherit', 'inherit'],
    windowsVerbatimArguments: windowsCommand,
    env: { ...process.env, ...environment, npm_config_fetch_timeout: '20000', npm_config_fetch_retries: '1' },
  })
  if (result.error?.code === 'ENOENT') throw new Error('无法运行 ' + label + '，请检查安装目录和 PATH')
  if (result.error?.code === 'ETIMEDOUT') throw new Error(label + ' 超时，请检查依赖源和网络连接')
  if (result.error) throw result.error
  requireValue(result.status === 0, label + ' 执行失败，请检查上方输出')
  if (capture) return result.stdout + result.stderr
}

let mavenVersion

function getMavenVersion() {
  if (!mavenVersion) mavenVersion = run('mvn', ['-v'], '.', 10000, true)
  return mavenVersion
}

function maven(...goals) {
  workspace.maven(run, offline, goals)
}

function checkId(id) {
  requireValue(typeof id === 'string' && idPattern.test(id), '请使用小写字母开头、最多 64 位的字母数字插件标识')
}

function install() {
  run('npm', [existsSync('frontend/package-lock.json') ? 'ci' : 'install',
    '--ignore-scripts', '--no-audit', '--no-fund', ...(offline ? ['--offline'] : [])], 'frontend')
  mkdirSync('.whim', { recursive: true })
  writeFileSync('.whim/frontend.sha256', dependencyHash())
}

function dependencyHash() {
  const files = ['frontend/package.json', 'frontend/package-lock.json', '../../whim-vue/packages/plugin-sdk/package.json']
  return files.filter(existsSync).map(digest).join('\n')
}

function hasDependencies() {
  return ['@whim/plugin-sdk', 'vite', 'vue-tsc'].every(name => existsSync('frontend/node_modules/' + name + '/package.json'))
}

function doctor() {
  const problems = []
  const tools = [
    ['JDK 25+', () => run(java, ['--version'], '.', 10000, true), /(?:openjdk|java) (\d+)/i, major => major >= 25],
    ['Java 编译器', () => run(javac, ['-version'], '.', 10000, true), /javac (\d+)/, major => major >= 25],
    ['Maven 3.9+', getMavenVersion, /Apache Maven (\d+)\.(\d+)/, (major, minor) => major > 3 || major === 3 && minor >= 9],
    ['npm', () => run('npm', ['--version'], '.', 10000, true), /^(\d+)\./m, major => major > 0],
  ]
  console.log('Node.js ' + process.versions.node)
  for (const [name, probe, pattern, valid] of tools) {
    try {
      const output = probe()
      const match = output.match(pattern)
      requireValue(match && valid(...match.slice(1).map(Number)), '请安装 ' + name + ' 并检查 PATH 和 JAVA_HOME')
      const line = output.split(/\r?\n/).find(item => pattern.test(item))
      console.log(name === 'npm' ? 'npm ' + line : line)
      if (name.startsWith('Maven') && !(Number(output.match(/Java version: (\d+)/)?.[1]) >= 25)) {
        problems.push('Maven 使用的 Java 版本过低，请设置 JAVA_HOME 指向 JDK 25 或更高版本')
      }
    } catch (error) {
      problems.push(name + ' 检查失败，' + error.message)
    }
  }
  try {
    const platform = getPlatform()
    console.log('宿主 ' + platform.hostVersion + '，插件 API ' + platform.apiVersion)
  } catch (error) {
    problems.push(error.message)
  }
  if (problems.length) throw new Error(problems.join('\n'))
}

function init(directory, name) {
  requireValue(!existsSync(directory), '插件目录已存在')
  const id = name.replace(/-([a-z0-9])/g, (_, next) => next.toUpperCase())
  checkId(id)
  const parent = read(join(workspace.root, 'plugins/pom.xml'))
  const version = parent.match(/<artifactId>whim-local-plugins<\/artifactId>\s*<version>([^<]+)<\/version>/)?.[1]
  requireValue(version, '无法从源码读取插件父工程版本')
  const { apiVersion } = getPlatform()
  const packageName = 'dev.whim.plugins.' + id.toLowerCase() + 'plugin'
  const source = join(here, 'template')
  mkdirSync(directory, { recursive: true })
  for (const path of readdirSync(source, { recursive: true })) {
    if (!path.endsWith('.tpl')) continue
    const target = join(directory, path.replace(/\.tpl$/, '').replace('__PACKAGE__', packageName.replaceAll('.', '/')))
    mkdirSync(dirname(target), { recursive: true })
    const text = read(join(source, path))
    writeFileSync(target, text.replaceAll('__PLUGIN_ID__', id)
      .replaceAll('__PACKAGE__', packageName)
      .replaceAll('__PARENT_VERSION__', version)
      .replaceAll('__DIRECTORY__', name)
      .replaceAll('__DATE__', new Date().toISOString().slice(0, 10).replaceAll('-', '/'))
      .replaceAll('__API_VERSION__', apiVersion)
      .replaceAll('__ARTIFACT__', id.replace(/[A-Z]/g, c => '-' + c.toLowerCase())), { flag: 'wx' })
  }
}

// 只为标准工作区骨架添加页面，手工维护的入口和已有业务代码由作者自己管理。
function addPage(page) {
  const { pluginId, backendEntry } = json(join(pluginDir, 'whim-plugin.json'))
  checkId(pluginId)
  requireValue(/^(?:[a-zA-Z_][a-zA-Z0-9_]*\.)+[a-zA-Z_][a-zA-Z0-9_]*$/.test(backendEntry), '请检查插件入口类名')
  const project = json(projectFile)
  const { pages, operations, navigation } = project
  requireValue(navigation && pages && operations && Object.keys(pages).length > 0 && !Array.isArray(pages) &&
    !Array.isArray(operations), '请先配置多页面导航，纯后端工程需要手动配置首个页面')
  const suffix = page[0].toUpperCase() + page.slice(1)
  const permission = 'view' + suffix
  for (const [items, name, limit] of [[pages, page, 32], [operations, permission, 128]]) {
    requireValue(Object.keys(items).length < limit && !Object.keys(items).some(key => key.toLowerCase() === name.toLowerCase()),
      '已存在同名页面或操作，或已达到数量限制 ' + name)
  }
  const packageName = backendEntry.slice(0, backendEntry.lastIndexOf('.'))
  const controllerName = 'View' + suffix + 'Controller'
  const controller = join('src/main/java', ...packageName.split('.'), 'controller', controllerName + '.java')
  const view = join('frontend/src/views', page, 'index.vue')
  requireValue(!existsSync(controller) && !existsSync(dirname(view)), '页面目录或控制器已经存在，未覆盖文件')
  const main = 'frontend/src/main.ts'
  const current = read(main).replaceAll('\r\n', '\n')
  const template = read(join(here, 'template', main + '.tpl')).replaceAll('\r\n', '\n').replaceAll('__PLUGIN_ID__', pluginId)
  requireValue(current === template, '已自定义 frontend/src/main.ts，请手工登记页面及对应组件')
  const source = read(join(here, 'template/src/main/java/__PACKAGE__/controller/PluginPageController.java.tpl'))
    .replaceAll('__PACKAGE__', packageName).replaceAll('__PLUGIN_ID__', pluginId)
    .replaceAll('__DATE__', new Date().toISOString().slice(0, 10).replaceAll('-', '/'))
    .replace('PluginPageController', controllerName).replace('"/view"', '"/' + page + '/view"')
    .replace(':view"', ':' + permission + '"')
  pages[page] = { title: page, entry: 'frontend/index.js', permission, operations: [permission] }
  operations[permission] = { title: '访问' + page }
  mkdirSync(dirname(controller), { recursive: true })
  mkdirSync(dirname(view), { recursive: true })
  writeFileSync(controller, source, { flag: 'wx' })
  writeFileSync(view, read(join(here, 'template/frontend/src/views/home/index.vue.tpl')), { flag: 'wx' })
  write(projectFile, project)
  console.log('已添加 ' + page + '，可以在 plugin.project.json 中调整标题、目录和排序。同步中断后请执行 sync。')
}

function generate() {
  const manifest = json(join(pluginDir, 'whim-plugin.json'))
  validateCompatibility(manifest.compatibility)
  const { pages, navigation, operations: requested, generateClient } = json(projectFile)
  requireValue(pages && !Array.isArray(pages) && typeof pages === 'object' && Object.keys(pages).length <= 32,
    'plugin.project.json 的 pages 必须是对象，最多登记 32 个页面')
  requireValue(requested && !Array.isArray(requested) && typeof requested === 'object' && Object.keys(requested).length <= 128,
    'plugin.project.json 的 operations 必须是对象，最多登记 128 个操作')
  requireValue(generateClient === undefined || typeof generateClient === 'boolean', 'generateClient 只接受 true 或 false')
  requireValue(manifest.capabilities === undefined || manifest.capabilities && !Array.isArray(manifest.capabilities) &&
    typeof manifest.capabilities === 'object', 'whim-plugin.json 的 capabilities 必须是对象')
  for (const [name, capability] of Object.entries(manifest.capabilities ?? {})) {
    requireValue(typeof capability?.required === 'boolean' && typeof capability.reason === 'string' &&
      capability.reason.trim() && capability.reason.length <= 240,
    'whim-plugin.json 的 capabilities.' + name + ' 需要布尔值 required 和 1 至 240 个字符的 reason')
  }
  requireValue(typeof manifest.pluginId === 'string' && idPattern.test(manifest.pluginId) &&
    typeof manifest.name === 'string' && manifest.name.trim() && manifest.name.length <= 50,
    '插件标识或名称无效')
  if (Object.hasOwn(manifest, 'icon')) {
    requireValue(typeof manifest.icon === 'string' && manifest.icon.length <= 64 &&
      /^[a-z][a-z0-9]*(?:-[a-z0-9]+)*$/.test(manifest.icon), 'icon 用于后台菜单，插件图片请放在 src/main/plugin/logo.png')
  }
  const logo = join(pluginDir, 'logo.png')
  if (existsSync(logo)) {
    const file = lstatSync(logo)
    requireValue(file.isFile() && file.size <= 1024 * 1024 &&
      readFileSync(logo).subarray(0, 8).equals(Buffer.from('89504e470d0a1a0a', 'hex')),
    'src/main/plugin/logo.png 必须是不超过 1 MiB 的 PNG 图片')
  }
  if (command === 'check') maven('compile')
  else maven('clean', 'compile')
  run(java, [join(here, 'PluginRoutes.java'), 'target/classes', 'target/routes.tsv'], '.', 30000)
  const routes = new Map()
  const paths = new Set()
  for (const line of read('target/routes.tsv').split(/\r?\n/).filter(Boolean)) {
    const [handler, method, path, permission, signature] = line.split('\t')
    requireValue(!routes.has(handler) && !paths.has(method + ' ' + path) &&
      /^(?:\/[a-z][a-zA-Z0-9]{0,63}){1,16}$/.test(path), '重复或无效的路由 ' + handler)
    routes.set(handler, { method, path, permission, signature })
    paths.add(method + ' ' + path)
  }
  const signatures = new Map()
  const operations = Object.create(null)
  const menu = new Set()
  for (const [name, item] of Object.entries(pages)) {
    requireValue(item && idPattern.test(name) && /^frontend\/(?:[a-zA-Z0-9_-]+\/)*[a-zA-Z0-9_-]+\.js$/.test(item.entry) &&
      typeof item.title === 'string' && item.title.trim() && Array.isArray(item.operations) && item.operations.includes(item.permission) &&
      new Set(item.operations).size === item.operations.length, '页面入口或权限无效 ' + name)
    item.operations.forEach(code => menu.add(code))
  }
  const headless = !Object.keys(pages).length
  requireValue(navigation && typeof navigation === 'object' && !Array.isArray(navigation) &&
    (!headless || Object.keys(navigation).length === 0),
  'navigation 须为对象，纯后端插件须设置 navigation 为 {}')
  requireValue(navigation.mount === undefined, '插件菜单统一归入「插件」目录，请移除 navigation.mount')
  const directories = navigation.directories ?? {}
  requireValue(typeof directories === 'object' && !Array.isArray(directories) && Object.keys(directories).length <= 32,
    'navigation.directories 最多登记 32 个目录')
  for (const group of [directories, pages]) {
    const names = new Set()
    for (const [name, node] of Object.entries(group)) {
      requireValue(idPattern.test(name) && !names.has(name.toLowerCase()) && typeof node?.title === 'string' &&
        node.title.trim() && node.title.length <= 64 && (node.icon === undefined ||
          typeof node.icon === 'string' && node.icon.length <= 64 && /^[a-z][a-z0-9]*(?:-[a-z0-9]+)*$/.test(node.icon)) &&
        (node.sort === undefined || Number.isInteger(node.sort) && node.sort >= 0 && node.sort <= 2147483647),
      '菜单名称、图标或排序无效 ' + name)
      names.add(name.toLowerCase())
      const chain = new Set()
      for (let parent = node.parent; parent !== undefined; parent = directories[parent].parent) {
        requireValue(typeof parent === 'string' && Object.hasOwn(directories, parent) && !chain.has(parent),
          '缺少上级目录或存在循环引用 ' + name)
        chain.add(parent)
      }
    }
  }
  requireValue(new Set(Object.values(pages).map(page => page.permission)).size === Object.keys(pages).length,
    '每个页面必须具有独立的入口权限')
  const codes = new Set()
  for (const [code, definition] of Object.entries(requested)) {
    const { handler, title, transport } = definition ?? {}
    const expected = 'plugin:' + manifest.pluginId + ':' + code
    requireValue(idPattern.test(code) && expected.length <= 128 && !codes.has(code.toLowerCase())
      && typeof title === 'string' && title.trim() && title.length <= 50,
      '请检查 operations.' + code + ' 的标题、标识及权限码长度')
    // 普通操作可直接按权限码匹配。公开接口没有权限注解，必须明确指定处理方法。
    const matches = handler === undefined ? [...routes].filter(([, route]) => route.permission === expected) : []
    const target = handler === undefined && matches.length === 1 ? matches[0][0] : handler
    const route = routes.get(target)
    requireValue(route, 'operations.' + code + (handler === undefined
      ? ' 需要唯一的 @SystemCheckPermission("' + expected + '") 或明确填写 handler'
      : ' 未匹配到 ' + handler + '，请核对控制器类名、方法名及映射注解'))
    const { method, path, permission } = route
    const anonymous = ['publicQuery', 'publicDownload'].includes(transport)
    const upload = ['upload', 'optionalUpload'].includes(transport)
    requireValue(transport === undefined || anonymous || upload, '传输方式无效 ' + code)
    requireValue(anonymous ? !permission && !menu.has(code) && method === 'GET' && manifest.capabilities?.['plugin.public']
      : permission === expected && (headless || menu.has(code)), anonymous
      ? target + ' 须为页面以外的公开 GET 接口，并申请 plugin.public'
      : target + ' 需要 @SystemCheckPermission("' + expected + '")，并在 pages 中登记操作 ' + code)
    if (upload) requireValue(['POST', 'PUT', 'PATCH'].includes(method) && manifest.capabilities?.['files.upload'], '缺少上传能力')
    if (transport === 'publicDownload') requireValue(manifest.capabilities?.['files.download'], '缺少下载能力')
    codes.add(code.toLowerCase())
    operations[code] = { title, method, path, transport }
    signatures.set(code, route.signature)
    routes.delete(target)
  }
  requireValue(!routes.size, '请在 plugin.project.json 登记控制器 ' + [...routes.keys()].join(', '))
  requireValue(codes.size, '请至少登记一个操作')
  for (const code of menu) requireValue(operations[code], '页面引用了未声明的操作 ' + code)
  if (!headless && generateClient === true) syncClient(operations, signatures)
  const content = { pages, operations, navigation }
  if (command === 'check') {
    requireValue(existsSync(registration) && JSON.stringify(json(registration)) === JSON.stringify(content),
      '路由登记已过期，请执行 sync 或 build')
  } else write(registration, content)
  console.log('已核对 ' + codes.size + ' 个 Spring 操作和 ' + Object.keys(pages).length + ' 个页面')
}

function archive() {
  requireValue(existsSync('target'), '尚无构建结果，请先执行 build')
  const names = readdirSync('target').filter(name => name.endsWith('.zip'))
  requireValue(names.length === 1, '请先构建唯一的 ZIP')
  const path = resolve('target', names[0])
  requireValue(statSync(path).size <= 64 * 1024 * 1024, '安装包超过 64 MiB')
  return path
}

// 请求仍走 SDK 的当前工作区和授权校验。按传输方式限制选项，不为公开接口生成后台调用。
function clientTypes() {
  const models = new Map()
  const definitions = new Map()
  const names = new Map()
  for (const line of read('target/models.tsv').split(/\r?\n/).filter(Boolean)) {
    const [model, kind, name, signature, required] = line.split('\t')
    if (kind === 'class') models.set(model, { parent: name, fields: [], values: [] })
    else if (kind === 'enum') models.get(model).values.push(JSON.stringify(name))
    else models.get(model).fields.push({ name, signature, required: required === 'true' })
  }
  // 只输出请求或响应可达的类型，先占位以支持相互引用。
  function declare(key) {
    if (names.has(key)) return names.get(key)
    let name = key.split('/').at(-1).replaceAll('$', '_')
    if ([...names.values()].includes(name) || ['Array', 'Record', 'File', 'PluginRequestOptions'].includes(name)) {
      name = key.replaceAll('/', '_')
    }
    names.set(key, name)
    const model = models.get(key)
    if (model.values.length) {
      definitions.set(key, 'export type ' + name + ' = ' + model.values.join(' | '))
    } else {
      const base = models.has(model.parent) ? ' extends ' + declare(model.parent) : ''
      const fields = model.fields.map(field =>
        '  ' + field.name + (field.required ? ': ' : '?: ') + parse(field.signature))
      definitions.set(key, ['export interface ' + name + base + ' {', ...fields, '}', ''].join('\n'))
    }
    return name
  }
  function parse(signature) {
    let index = 0
    function next() {
      const flag = signature[index++]
      if (flag === '[') return 'Array<' + next() + '>'
      if (flag === '+' || flag === '-') return next()
      if (flag === '*') return 'unknown'
      if (flag === 'T') {
        index = signature.indexOf(';', index) + 1
        return 'unknown'
      }
      if (flag !== 'L') return ({ Z: 'boolean', C: 'string', V: 'void', J: 'number | string' })[flag] ?? 'number'
      const start = index
      while (index < signature.length && !'<;'.includes(signature[index])) index++
      const key = signature.slice(start, index)
      const parameters = []
      if (signature[index] === '<') {
        index++
        while (index < signature.length && signature[index] !== '>') parameters.push(next())
        index++
      }
      index++
      if (models.has(key)) return declare(key)
      if (key === 'com/whim/web/model/Result') return parameters[0] ?? 'unknown'
      if (key.endsWith('/PageDataVO')) return '{ data: Array<' + (parameters[0] ?? 'unknown') + '>; currentPage: number; pages: number; size: number; total: number | string }'
      if (/^java\/util\/(List|Set|Collection|ArrayList|LinkedList|HashSet)$/.test(key)) return 'Array<' + (parameters[0] ?? 'unknown') + '>'
      if (key.endsWith('Map')) return 'Record<string, ' + (parameters[1] ?? 'unknown') + '>'
      if (/^java\/(time\/|util\/(UUID|Date)|lang\/(String|Character))/.test(key)) return 'string'
      if (/^java\/(lang\/Long|math\/Big(Integer|Decimal))$/.test(key)) return 'number | string'
      if (/^java\/lang\/(Byte|Short|Integer|Double|Number|Float)$/.test(key)) return 'number'
      if (key === 'java/lang/Boolean') return 'boolean'
      if (key === 'java/lang/Void') return 'void'
      return 'unknown'
    }
    return next()
  }
  return { definitions, operation(signature) {
    const match = /\(([^)]*)\)(.+)/.exec(signature)
    const type = match[1] && parse(match[1])
    return { input: type && (type === 'unknown' || !/^[A-Z]/.test(type) ? 'Record<string, unknown>' : type), output: parse(match[2]) }
  } }
}

function syncClient(operations, signatures) {
  const types = clientTypes()
  const header = '// 由 Whim CLI 自动生成，请修改 Java 控制器或 plugin.project.json 后运行 sync。'
  const lines = [header, "import { request, RequestMethod, type PluginRequestOptions } from '@whim/plugin-sdk'", '',
    'export const api = {']
  for (const [code, { method, path, transport }] of Object.entries(operations)) {
    if (transport === 'publicQuery' || transport === 'publicDownload') continue
    const payload = method === 'GET' ? 'params' : 'data'
    const file = transport === 'optionalUpload' ? " | 'file'" : ''
    const { input, output } = types.operation(signatures.get(code))
    const body = input ? ' & { ' + payload + ': ' + input + ' }' : ''
    const options = "Pick<PluginRequestOptions, 'signal'" + file + ">" + body
    const required = transport === 'upload' ? ' & { file: File }' : input ? '' : ' = {}'
    lines.push('  ' + code + '<T = ' + output + '>(options: ' + options + required + ') {',
      "    return request<T>('" + path + "', RequestMethod." + method + ', options)', '  },')
  }
  const content = [...lines, '}', '', ...types.definitions.values(), ''].join('\n')
  const previous = existsSync(clientFile) ? read(clientFile).replaceAll('\r\n', '\n') : undefined
  if (content === previous) return
  requireValue(command !== 'check', clientFile + ' 已过期，请执行 sync')
  requireValue(previous === undefined || previous.startsWith(header), clientFile + ' 已有手写内容，请先移走再生成')
  writeFileSync(clientFile, content)
}

function build() {
  generate()
  if (['sync', 'create', 'page'].includes(command)) return
  const headless = !Object.keys(json(registration).pages).length
  if (!headless && !process.env.WHIM_REBUILD_LOCAL) run('npm', ['run', command === 'check' ? 'type-check' : 'build'], 'frontend')
  if (command === 'check') return
  if (!headless) requireValue(existsSync('frontend/dist/style.css') &&
    Object.values(json(registration).pages).every(page => existsSync('frontend/dist/' + page.entry.slice('frontend/'.length))),
  '未生成插件页面入口或样式，请检查插件前端 SDK 和 Vite 配置')
  maven(...(headless ? ['-Dwhim.plugin.frontend.exclude=**/*'] : []), 'package')
  const path = archive()
  const hash = digest(path)
  writeFileSync(path + '.sha256', hash + '  ' + basename(path) + '\n')
  console.log(path + '\nSHA-256 ' + hash)
}

function prepareDependencies() {
  if (!Object.keys(json(projectFile).pages ?? {}).length) return
  if (!hasDependencies() || !existsSync('.whim/frontend.sha256') ||
      read('.whim/frontend.sha256') !== dependencyHash()) install()
}

function checkExistingArchive() {
  const path = archive()
  requireValue(existsSync(path + '.sha256') && read(path + '.sha256').split(/\s/)[0] === digest(path),
    '已有 ZIP 缺少匹配的校验文件，请去掉 --reuse 重新构建')
  console.log('复用已有 ZIP，未重新构建，Java 代码以该 ZIP 为准。' + path)
}

async function runWorkspace() {
  process.chdir(workspace.root)
  if (command === 'uninstall') return workspace.uninstallProject(args)
  if (command === 'doctor') {
    doctor()
    return workspace.checkWorkspace(run)
  }
  if (!workspace.openProject(command, args, init)) return
  if (command === 'page') addPage(args[1])
  const settings = command === 'dev' ? localSettings() : undefined
  const headless = !Object.keys(json(projectFile).pages ?? {}).length
  if (settings) await checkLocal(settings, debug, headless)
  let frontendVersion
  if (!process.env.WHIM_REBUILD_LOCAL) {
    if (settings || !headless) frontendVersion = workspace.prepareFrontend(run, offline)
    prepareDependencies()
  }
  if (args.includes('--reuse')) checkExistingArchive()
  else build()
  if (command === 'create') {
    console.log('工程已就绪，执行 node whim dev ' + args[0] + ' 开始联调')
  }
  if (!['build', 'dev'].includes(command)) return
  const jar = workspace.getHostJar(getPlatform().hostVersion, run, offline)
  const path = archive()
  const hash = digest(path)
  run(java, ['-jar', jar, '--plugin-runner', path, hash, '--inspect'])
  console.log('宿主验包通过')
  if (settings) {
    workspace.prepareAdmin(run, frontendVersion, settings.attached && !headless ? hash : '')
    await serve({ adminRoot: workspace.adminRoot, java, jar, hash, settings,
      debug, headless, zip: archive(), sdkDist: workspace.sdkDist, rebuild: [join(here, 'whim-plugin.mjs'), 'build',
        basename(process.cwd()), ...(offline ? ['--offline'] : [])] })
  }
}

try {
  requireValue(process.versions.node.split('.')[0] === '26', '开发工具需要 Node.js 26')
  await runWorkspace()
} catch (error) {
  console.error(error.message)
  process.exitCode = 1
}
