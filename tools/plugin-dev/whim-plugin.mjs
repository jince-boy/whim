#!/usr/bin/env node
import { createHash } from 'node:crypto'
import { spawn, spawnSync } from 'node:child_process'
import { copyFileSync, cpSync, existsSync, lstatSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { basename, dirname, join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const [command, ...args] = process.argv.slice(2)
const offline = args.includes('--offline')
const hostPort = Number(process.env.WHIM_DEV_PORT ?? 8089)
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java'
const idPattern = /^[a-z][a-zA-Z0-9]{0,63}$/
const pluginDir = 'src/main/plugin'
const registration = join(pluginDir, 'registration.json')
const read = file => readFileSync(file, 'utf8')
const json = file => JSON.parse(read(file))
const write = (path, data) => writeFileSync(path, JSON.stringify(data, null, 2) + '\n')
const digest = path => createHash('sha256').update(readFileSync(path)).digest('hex')

function requireValue(valid, reason) {
  if (!valid) throw new Error(reason)
}

// 仅固定的 npm 和 Maven 命令通过 Windows 命令解释器启动，不插入工程路径或用户参数。
function run(program, parameters, cwd = '.', timeout = 180000) {
  if (program === 'npm' && process.env.npm_execpath?.endsWith('npm-cli.js')) {
    parameters = [process.env.npm_execpath, ...parameters]
    program = process.execPath
  }
  const windowsCommand = process.platform === 'win32' && ['mvn', 'npm'].includes(program)
  if (windowsCommand) {
    parameters = ['/d', '/s', '/c', [program + '.cmd', ...parameters].join(' ')]
    program = process.env.ComSpec || 'cmd.exe'
  }
  const result = spawnSync(program, parameters, {
    cwd, timeout, windowsHide: true, stdio: ['ignore', 'inherit', 'inherit'],
    windowsVerbatimArguments: windowsCommand,
    env: { ...process.env, npm_config_fetch_timeout: '20000', npm_config_fetch_retries: '1' },
  })
  if (result.error) throw result.error
  requireValue(result.status === 0, program + ' 执行失败或超时')
}

function maven(...goals) {
  const repository = existsSync('.whim/repository') ? ['-Dmaven.repo.local=.whim/repository'] : []
  run('mvn', ['-B', '-ntp', ...repository, ...(offline ? ['-o'] : []), '-Daether.connector.connectTimeout=10000',
    '-Daether.connector.requestTimeout=30000', ...goals])
}

function init() {
  const [directory, id, supplied] = args
  const bundled = readdirSync(here).find(name => /^whim-plugin-sdk-.+\.tgz$/.test(name))
  const sdk = supplied || (bundled && join(here, bundled))
  requireValue(directory && id && idPattern.test(id) && !existsSync(directory),
    '请提供尚不存在的目录和小驼峰插件标识')
  if (sdk) requireValue(sdk.endsWith('.tgz') && statSync(sdk).isFile(), '请指定前端 SDK 压缩包')
  const source = join(here, 'template')
  mkdirSync(directory, { recursive: true })
  for (const path of readdirSync(source, { recursive: true })) {
    if (!statSync(join(source, path)).isFile()) continue
    const target = join(directory, path.replace(/\.tpl$/, ''))
    mkdirSync(dirname(target), { recursive: true })
    // 只有模板文本需要替换占位符，图片等静态文件按原始字节复制。
    if (!path.endsWith('.tpl')) {
      copyFileSync(join(source, path), target)
      continue
    }
    writeFileSync(target, read(join(source, path)).replaceAll('__PLUGIN_ID__', id)
      .replaceAll('__ARTIFACT__', id.replace(/[A-Z]/g, c => '-' + c.toLowerCase())), { flag: 'wx' })
  }
  if (sdk) {
    const file = join(directory, 'frontend/package.json')
    const pkg = json(file)
    copyFileSync(sdk, join(directory, 'frontend', basename(sdk)))
    pkg.dependencies['@whim/plugin-sdk'] = 'file:' + basename(sdk)
    write(file, pkg)
  }
  if (existsSync(join(here, 'repository'))) {
    cpSync(join(here, 'repository'), join(directory, '.whim/repository'), { recursive: true })
    mkdirSync(join(directory, '.mvn'), { recursive: true })
    writeFileSync(join(directory, '.mvn/maven.config'), '-Dmaven.repo.local=.whim/repository\n')
  }
  console.log('已创建独立工程 ' + resolve(directory) + '，进入该目录后执行 whim-plugin install 和 whim-plugin build')
}

/** 校验插件清单并根据已编译的控制器和页面声明生成注册表。 */
function generate() {
  const manifest = json(join(pluginDir, 'whim-plugin.json'))
  const { pages, operations: requested } = json('plugin.project.json')
  requireValue(idPattern.test(manifest.pluginId) && manifest.name?.trim() && manifest.name.length <= 50,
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
    const [handler, method, path, permission] = line.split('\t')
    requireValue(!routes.has(handler) && !paths.has(method + ' ' + path) &&
      /^(?:\/[a-z][a-zA-Z0-9]{0,63}){1,16}$/.test(path), '重复或无效的路由 ' + handler)
    routes.set(handler, { method, path, permission })
    paths.add(method + ' ' + path)
  }
  const operations = Object.create(null)
  const menu = new Set()
  for (const [name, item] of Object.entries(pages)) {
    requireValue(idPattern.test(name) && /^frontend\/(?:[a-zA-Z0-9_-]+\/)*[a-zA-Z0-9_-]+\.js$/.test(item.entry) &&
      item.title?.trim() && Array.isArray(item.operations) && item.operations.includes(item.permission) &&
      new Set(item.operations).size === item.operations.length, '页面入口或权限无效 ' + name)
    item.operations.forEach(code => menu.add(code))
  }
  const codes = new Set()
  for (const [code, { handler, title, transport }] of Object.entries(requested)) {
    const route = routes.get(handler)
    requireValue(route && idPattern.test(code) && !codes.has(code.toLowerCase()) && title?.trim() && title.length <= 50,
      '操作与控制器不匹配或标识重复 ' + code)
    const { method, path, permission } = route
    const anonymous = ['publicQuery', 'publicDownload'].includes(transport)
    const upload = ['upload', 'optionalUpload'].includes(transport)
    requireValue(transport === undefined || anonymous || upload, '传输方式无效 ' + code)
    requireValue(anonymous ? !permission && !menu.has(code) && method === 'GET' && manifest.capabilities?.['plugin.public']
      : permission === 'plugin:' + manifest.pluginId + ':' + code && menu.has(code), '页面或权限注解不匹配 ' + code)
    if (upload) requireValue(['POST', 'PUT', 'PATCH'].includes(method) && manifest.capabilities?.['files.upload'], '缺少上传能力')
    if (transport === 'publicDownload') requireValue(manifest.capabilities?.['files.download'], '缺少下载能力')
    codes.add(code.toLowerCase())
    operations[code] = { title, method, path, transport }
    routes.delete(handler)
  }
  requireValue(!routes.size && menu.size && [...menu].every(code => operations[code]) && codes.size <= 128,
    '存在未登记的控制器、无效页面引用或操作过多 ' + [...routes.keys()].join(', '))
  const content = { pages, operations }
  if (command === 'check') {
    requireValue(existsSync(registration) && JSON.stringify(json(registration)) === JSON.stringify(content),
      '路由登记已过期，请执行 sync 或 build')
  } else write(registration, content)
  console.log('已核对 ' + codes.size + ' 个 Spring 操作和 ' + Object.keys(pages).length + ' 个页面')
}

function archive() {
  const names = readdirSync('target').filter(name => name.endsWith('.zip'))
  requireValue(names.length === 1, '请先构建唯一的 ZIP')
  const path = resolve('target', names[0])
  requireValue(statSync(path).size <= 64 * 1024 * 1024, '安装包超过 64 MiB')
  return path
}

function serve() {
  const host = command === 'host'
  const jar = args.find(arg => !arg.startsWith('--')) || join(here, 'whim-start.jar')
  if (host) {
    requireValue(Number.isInteger(hostPort) && hostPort > 0 && hostPort <= 65535, 'WHIM_DEV_PORT 必须是有效端口')
    requireValue(existsSync(jar), '请指定完整的 Whim 宿主 JAR')
    requireValue(process.env.MYSQL_DB && process.env.MYSQL_USER && process.env.MYSQL_PASSWORD,
      '请通过 MYSQL_DB、MYSQL_USER、MYSQL_PASSWORD 指向独立开发环境的宿主数据库')
  }
  const parameters = host ? [
    '-Dwhim.development.trustedDigest=' + digest(archive()),
    '-Dwhim.development.debugOwnCode=' + args.includes('--debug-own-code'),
    '-jar', resolve(jar), '--spring.profiles.active=dev,pluginLocal', '--server.address=127.0.0.1', '--server.port=' + hostPort,
    '--whim.plugin.admin-origin=http://localhost:5173', '--whim.plugin.site-origin=http://{digest}.localhost:8090',
  ] : ['node_modules/vite/bin/vite.js', '--host', '127.0.0.1', '--port', '5174', '--strictPort']
  if (host && args.includes('--debug-own-code')) console.warn('仅调试你信任的自有代码，进程使用本机开发者权限，IDE 地址 127.0.0.1:5005')
  const child = spawn(host ? java : process.execPath, parameters, {
    cwd: host ? '.' : 'frontend', windowsHide: true, stdio: 'inherit',
  })
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => child.kill(signal))
  child.once('error', error => { console.error(error.message); process.exitCode = 1 })
  child.once('exit', code => { process.exitCode = code ?? 1 })
}

// 使用开发包内的管理端产物。请求仍由完整的 Whim 后端认证、授权并访问数据库。
async function admin() {
  requireValue(Number.isInteger(hostPort) && hostPort > 0 && hostPort <= 65535, 'WHIM_DEV_PORT 必须是有效端口')
  const root = resolve(args[0] || join(here, 'admin'))
  requireValue(existsSync(join(root, 'index.html')), '请指定已构建的管理前端目录')
  const require = createRequire(resolve('frontend/package.json'))
  const { preview } = await import(pathToFileURL(require.resolve('vite')).href)
  const server = await preview({
    configFile: false, root, publicDir: false, envFile: false, build: { outDir: root },
    preview: {
      host: 'localhost', port: 5173, strictPort: true, cors: false,
      proxy: {
        '^/api(?:/|$)': {
          target: 'http://127.0.0.1:' + hostPort, changeOrigin: true, proxyTimeout: 120000,
          rewrite: path => path.slice(4) || '/',
          configure(proxy) {
            proxy.on('proxyReq', (outgoing, incoming) => {
              outgoing.setHeader('X-Forwarded-For', incoming.socket.remoteAddress ?? '127.0.0.1')
              for (const key of ['X-Forwarded-Host', 'X-Forwarded-Port', 'X-Forwarded-Proto']) outgoing.removeHeader(key)
            })
          },
        },
      },
    },
  })
  server.printUrls()
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => server.httpServer.close())
}

try {
  requireValue(process.versions.node.split('.')[0] === '26', '开发工具需要 Node.js 26')
  switch (command) {
    case 'init': init(); break
    case 'doctor':
      run(java, ['--version'], '.', 10000)
      run('mvn', ['-v'], '.', 10000)
      run('npm', ['--version'], '.', 10000)
      break
    case 'install':
      run('npm', [existsSync('frontend/package-lock.json') ? 'ci' : 'install',
        '--ignore-scripts', '--no-audit', '--no-fund', ...(offline ? ['--offline'] : [])], 'frontend')
      break
    case 'check':
    case 'sync':
    case 'build':
      generate()
      if (command !== 'sync') run('npm', ['run', command === 'build' ? 'build' : 'type-check'], 'frontend')
      if (command === 'build') {
        requireValue(existsSync('frontend/dist/style.css') &&
          Object.values(json(registration).pages).every(page =>
            existsSync('frontend/dist/' + page.entry.slice('frontend/'.length))),
        '未生成原生页面入口或样式，请检查插件前端 SDK 和 Vite 配置')
        maven('package')
        const path = archive()
        const hash = digest(path)
        writeFileSync(path + '.sha256', hash + '  ' + basename(path) + '\n')
        console.log(path + '\nSHA-256 ' + hash)
      }
      break
    case 'verify':
      run(java, ['-jar', resolve(args[0]), '--plugin-runner', archive(), digest(archive()), ...args.slice(1)])
      break
    case 'admin': await admin(); break
    case 'dev':
    case 'host': serve(); break
    default: throw new Error('支持 init <目录> <标识> [SDK.tgz]、doctor、install、sync、check、build、dev、admin [前端目录]、host [宿主.jar]、verify <宿主.jar>')
  }
} catch (error) {
  console.error(error.message)
  process.exitCode = 1
}
