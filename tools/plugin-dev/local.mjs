import { spawn } from 'node:child_process'
import { copyFileSync, existsSync, readFileSync, rmSync, watch } from 'node:fs'
import { createRequire } from 'node:module'
import { connect, createServer } from 'node:net'
import { dirname, join, resolve } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { pathToFileURL } from 'node:url'
import { parseEnv } from 'node:util'

// 文件中的凭据只交给开发宿主，不写入 process.env，也不传给前端构建工具。
export function localSettings() {
  const path = '.whim/dev.env'
  const file = existsSync(path) ? parseEnv(readFileSync(path, 'utf8')) : {}
  const keys = ['MYSQL_DB', 'MYSQL_USER', 'MYSQL_PASSWORD', 'MYSQL_HOST', 'MYSQL_PORT',
    'MYSQL_SSL_MODE', 'REDIS_HOST', 'REDIS_PORT', 'REDIS_DB', 'WHIM_DEV_PORT']
  const env = { ...process.env }
  for (const key of keys) {
    if (env[key] === undefined && file[key] !== undefined) env[key] = file[key]
  }
  const port = Number(env.WHIM_DEV_PORT ?? 8089)
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('WHIM_DEV_PORT 必须是 1 至 65535 的端口')
  return { env, port }
}

function checkPort(host, port) {
  return new Promise(resolve => {
    const server = createServer()
    server.once('error', () => resolve(false))
    server.listen({ host, port, exclusive: true }, () => server.close(() => resolve(true)))
  })
}

// 只探测 TCP 连通性，数据库身份、授权与迁移由真实宿主检查。
function reachable(host, port) {
  return new Promise(resolve => {
    const socket = connect({ host, port, timeout: 1800 })
    function finish(ok) {
      socket.destroy()
      resolve(ok)
    }
    socket.once('connect', () => finish(true))
    socket.once('timeout', () => finish(false))
    socket.once('error', () => finish(false))
  })
}

export async function checkLocal({ env, port }, debug) {
  const problems = []
  const missing = ['MYSQL_DB', 'MYSQL_USER', 'MYSQL_PASSWORD', 'REDIS_DB'].filter(key => !env[key]?.trim())
  if (missing.length) problems.push('请在 .whim/dev.env 或环境变量中设置 ' + missing.join('、'))
  if (env.REDIS_DB && !/^\d+$/.test(env.REDIS_DB)) problems.push('REDIS_DB 必须是独立开发用的非负整数库号')
  const bindings = [['管理端', 'localhost', 5173], ['插件页面', '127.0.0.1', 5174], ['宿主', '127.0.0.1', port]]
  if (debug) bindings.push(['IDE 调试', '127.0.0.1', 5005])
  if (new Set(bindings.map(item => item[2])).size !== bindings.length) problems.push('WHIM_DEV_PORT 与前端或调试端口冲突')
  for (const [label, address, number] of bindings) {
    if (!await checkPort(address, number)) problems.push(label + '端口 ' + number + ' 无法监听，请释放端口或调整宿主 WHIM_DEV_PORT')
  }
  if (!missing.length) {
    for (const [name, defaultPort] of [['MYSQL', 3306], ['REDIS', 6379]]) {
      const number = Number(env[name + '_PORT'] ?? defaultPort)
      if (!Number.isInteger(number) || number < 1 || number > 65535 ||
          !await reachable(env[name + '_HOST'] ?? '127.0.0.1', number)) {
        problems.push(name + ' 无法连接，请检查服务及 ' + name + '_HOST、' + name + '_PORT')
      }
    }
  }
  if (problems.length) throw new Error(problems.join('\n'))
  console.log('本机监听端口可用，MySQL 和 Redis 端口可连接。请确认已选用独立开发库。')
}

// 两个前端共用工程安装的 Vite，管理端只读取配套静态文件。
export async function serve({ adminRoot, java, jar, hash, settings, debug, headless, zip, sdkDist, rebuild }) {
  const { env, port } = settings
  const servers = []
  let child
  let stopping = false
  let watcher
  let timer
  let building = false
  let pending = false
  // 与 Vite 分离，编译只影响本插件。连续保存合并执行，失败后等待下一次保存。
  function compileChanges() {
    if (stopping) return
    if (building) {
      pending = true
      return
    }
    building = true
    console.log('Java 源码或资源已变更，正在编译插件…')
    const compiler = spawn(process.execPath, rebuild, {
      stdio: 'inherit', windowsHide: true, env: { ...process.env, WHIM_REBUILD_LOCAL: '1' },
    })
    compiler.on('error', error => console.error('无法启动编译进程', error.message))
    compiler.once('close', code => {
      building = false
      if (code) console.error('本次构建失败，宿主仍保留上次成功载入的版本。')
      if (pending && !stopping) {
        pending = false
        compileChanges()
      }
    })
  }
  async function stop() {
    if (stopping) return
    stopping = true
    watcher?.close()
    clearTimeout(timer)
    if (child && child.exitCode === null && child.signalCode === null) child.kill()
    await Promise.allSettled(servers.map(server => server.close()))
  }
  try {
    const require = createRequire(headless ? resolve(adminRoot, '../../package.json') : resolve('frontend/package.json'))
    const vite = await import(pathToFileURL(require.resolve('vite')).href)
    if (!headless) {
      const dev = await vite.createServer({
        root: resolve('frontend'),
        // 即便上层存在工作区标记，也只为插件前端提供源码，避免暴露工程根目录里的本地配置。
        server: { host: '127.0.0.1', port: 5174, strictPort: true, fs: { strict: true, allow: [resolve('frontend'), sdkDist] } },
      })
      servers.push(dev)
      await dev.listen()
      dev.printUrls()
    }
    if (!existsSync(join(adminRoot, 'index.html'))) throw new Error('请指定已构建的管理前端目录')
    const admin = await vite.preview({
      configFile: false, root: dirname(adminRoot), publicDir: false, envDir: false, build: { outDir: adminRoot },
      preview: {
        host: 'localhost', port: 5173, strictPort: true, cors: false,
        proxy: {
          '^/api(?:/|$)': {
            target: 'http://127.0.0.1:' + port, changeOrigin: true, proxyTimeout: 120000,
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
    servers.push(admin)
    admin.printUrls()
    for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, stop)
    if (debug) console.warn('仅调试本机可信代码，IDE 地址 127.0.0.1:5005')
    // Maven 打包会改写目标 JAR。联调进程持有自己的副本，其他工程构建时仍可继续按需加载类。
    const runtime = resolve('.whim', 'whim-start-' + process.pid + '.jar')
    copyFileSync(jar, runtime)
    child = spawn(java, [
      '-Dwhim.development.trustedDigest=' + hash,
      '-Dwhim.development.archive=' + resolve(zip),
      '-Dwhim.development.adminOrigin=http://localhost:5173',
      ...(debug ? ['-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005'] : []),
      '-jar', runtime, '--spring.profiles.active=dev,pluginLocal', '--server.address=127.0.0.1', '--server.port=' + port,
    ], { env, windowsHide: true, stdio: 'inherit' })
    child.once('close', () => {
      try {
        rmSync(runtime, { force: true })
      } catch (error) {
        console.warn('联调宿主副本清理失败', error.message)
      }
    })
    child.once('error', error => {
      console.error('宿主启动失败，' + error.message)
      process.exitCode = 1
      void stop()
    })
    child.once('exit', code => {
      if (stopping) return
      process.exitCode = code ?? 1
      console.log('宿主已退出，正在关闭联调服务')
      void stop()
    })
    while (!stopping) {
      await delay(500)
      if (!stopping && await reachable('127.0.0.1', port)) {
        console.log('宿主已监听，打开 http://localhost:5173 登录。Ctrl+C 停止联调。')
        watcher = watch('src/main', { recursive: true }, (_event, name) => {
          if (!name || !/\.(?:java|xml|properties|ya?ml|sql|json)$/.test(name) || name.endsWith('registration.json')) return
          clearTimeout(timer)
          timer = setTimeout(compileChanges, 750)
        })
        watcher.on('error', error => console.error('源码监听异常，请重启联调', error.message))
        console.log('正在监听本机 Java 工程。已授权且契约一致的构建将自动载入。')
        console.log('首次使用请本地安装以下 ZIP，确认风险、授权并启用。')
        console.log(zip + '\nSHA-256 ' + hash)
        break
      }
    }
  } catch (error) {
    await stop()
    throw error
  }
}
