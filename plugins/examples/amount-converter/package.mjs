import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs'
import { homedir } from 'node:os'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('.', import.meta.url))
const host = resolve(root, '../../../whim-start/target')
const jar = existsSync(host) && readdirSync(host).find(name => /^whim-start-[0-9.]+\.jar$/.test(name))
const lombok = process.env.LOMBOK_JAR || join(homedir(), '.m2/repository/org/projectlombok/lombok/1.18.46/lombok-1.18.46.jar')
if (!jar) throw new Error('请先从仓库根目录构建 whim-start 及其依赖')
if (!existsSync(lombok)) throw new Error('请将 LOMBOK_JAR 指向本机的 Lombok 1.18.46 JAR')

const windows = process.platform === 'win32'
const target = join(root, 'target')
const output = join(target, 'amount-converter.zip')
const options = { cwd: root, timeout: 30000, windowsHide: true, stdio: 'inherit' }
const tool = name => process.env.JAVA_HOME
  ? join(process.env.JAVA_HOME, 'bin', windows ? name + '.exe' : name)
  : name

mkdirSync(join(target, 'backend'), { recursive: true })
const sources = 'backend/src/main/java/example/whim/amount'
// 从本次宿主构建物提取编译依赖，避免把框架类打入业务 JAR。
const runtime = mkdtempSync(join(target, 'compile-'))
try {
  execFileSync(tool('jar'), ['--extract', '--file', join(host, jar), 'BOOT-INF/lib'], { ...options, cwd: runtime })
  execFileSync(tool('javac'), [
    '--release', '25', '-encoding', 'UTF-8', '-parameters',
    '-processorpath', lombok, '-classpath', [join(runtime, 'BOOT-INF/lib/*'), lombok].join(windows ? ';' : ':'),
    '-d', 'target/classes', sources + '/AmountPlugin.java', sources + '/model/dto/AmountDTO.java',
    sources + '/controller/AmountController.java',
  ], options)
} finally {
  rmSync(runtime, { recursive: true })
}

// 固定归档条目时间，让源码未变的重复构建保持相同的摘要。
const create = ['--create', '--date=2026-12-22T00:00:00Z', '--no-manifest', '--file']
execFileSync(tool('jar'), [...create, 'target/backend/amount.jar', '-C', 'target/classes', 'example'], options)
execFileSync(tool('jar'), [...create, output, 'whim-plugin.json', 'registration.json',
  ...(existsSync(join(root, 'logo.png')) ? ['logo.png'] : []),
  '-C', 'target', 'backend/amount.jar'], options)
console.info(output)
console.info('SHA-256', createHash('sha256').update(readFileSync(output)).digest('hex'))
