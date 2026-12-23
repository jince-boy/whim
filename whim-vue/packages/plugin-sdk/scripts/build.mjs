import { execFileSync } from 'node:child_process'
import {
  cpSync,
  existsSync,
  mkdirSync,
  readFileSync,
  readdirSync,
  rmSync,
  writeFileSync,
} from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { build } from 'vite'
import Components from 'unplugin-vue-components/vite'
import { NaiveUiResolver } from 'unplugin-vue-components/resolvers'

const sdk = fileURLToPath(new URL('../', import.meta.url))
const root = join(sdk, '../..')
const target = join(sdk, 'target')
mkdirSync(target, { recursive: true })
const stage = join(target, 'source')
const dist = join(sdk, 'dist')
const manifest = JSON.parse(readFileSync(join(sdk, 'package.json'), 'utf8'))
const dependencies = Object.keys({ ...manifest.dependencies, ...manifest.peerDependencies })

// 固定源码相对路径确保相同输入的组件作用域和构建文件名稳定，并拒绝并发覆盖。
mkdirSync(stage)
try {
  cpSync(join(sdk, 'src'), stage, { recursive: true })
  const entries = []
  // 公开目录以 index.ts 定义边界。未导出的业务页面、登录模块和环境文件不进入构建目录。
  for (const group of ['components', 'hooks', 'utils']) {
    const directory = join(root, 'src', group)
    for (const name of readdirSync(directory).sort()) {
      const path = group + '/' + name
      if (!existsSync(join(directory, name, 'index.ts'))) continue
      cpSync(join(directory, name), join(stage, path), { recursive: true })
      entries.push(`export * from './${path}/index'`)
    }
  }
  // 字典模块只公开读取能力，后台的表格标签渲染函数保留在宿主端。
  const moduleExports = {
    'utils/dictionary': '{ createDictionaryReader }',
    'utils/menu': '*',
    'api/contract': '*',
    'config/NaiveTheme': '*',
    'types/navigation': '*',
  }
  for (const [path, symbols] of Object.entries(moduleExports)) {
    cpSync(join(root, 'src', path + '.ts'), join(stage, path + '.ts'))
    entries.push(`export ${symbols} from './${path}'`)
  }
  writeFileSync(
    join(stage, 'index.ts'),
    [
      ...entries,
      "export * from './runtime'",
      "export { message, usePluginContext, useDictStore, useThemeStore, useUserStore } from './context'",
      "export type * from './protocol'",
    ].join('\n'),
  )

  // 生成可移植的相对引用，声明文件和 JS 同时摆脱宿主的 @ 路径。
  const adapters = new Map([
    ['api', 'api/contract'],
    ['plugins', 'context'],
    ['stores/modules/user', 'context'],
    ['stores/modules/theme', 'context'],
    ['stores/modules/dict', 'context'],
  ])
  for (const file of readdirSync(stage, { recursive: true })) {
    if (!/\.(ts|vue)$/.test(file)) continue
    const source = join(stage, file)
    const rewritten = readFileSync(source, 'utf8').replace(
      /(['"])@\/([^'"]+)\1/g,
      (_, quote, path) => {
        const local = relative(dirname(source), join(stage, adapters.get(path) ?? path))
          .split(sep)
          .join('/')
        if (local.startsWith('../') && !join(dirname(source), local).startsWith(stage + sep)) {
          throw new Error('插件 SDK 不允许读取构建目录外的源码')
        }
        return quote + (local.startsWith('.') ? local : './' + local) + quote
      },
    )
    writeFileSync(source, rewritten)
  }

  await build({
    root,
    configFile: false,
    envDir: false,
    publicDir: false,
    plugins: [vue(), Components({ dirs: [], dts: false, resolvers: [NaiveUiResolver()] })],
    build: {
      outDir: dist,
      emptyOutDir: true,
      minify: false,
      lib: {
        entry: Object.fromEntries(
          ['index', 'host', 'vite'].map((name) => [name, join(stage, name + '.ts')]),
        ),
        formats: ['es'],
        fileName: (_, name) => name + '.js',
        cssFileName: 'style',
      },
      rolldownOptions: {
        external: (id) => dependencies.some((name) => id === name || id.startsWith(name + '/')),
        output: {
          // 整组延迟加载图标，避免两千个按图标切分的文件超出安装包条目限制。
          codeSplitting: {
            groups: [{ name: 'icons', test: /@lucide[\\/]vue[\\/]dist[\\/]esm[\\/]icons/ }],
          },
        },
      },
    },
  })

  const tsconfig = join(stage, 'tsconfig.json')
  writeFileSync(
    tsconfig,
    JSON.stringify({
      compilerOptions: {
        target: 'ES2023',
        module: 'ESNext',
        moduleResolution: 'Bundler',
        strict: true,
        noUncheckedIndexedAccess: true,
        skipLibCheck: true,
        resolveJsonModule: true,
        declaration: true,
        emitDeclarationOnly: true,
        rootDir: stage,
        outDir: dist,
        types: ['vite/client', 'naive-ui/volar'],
      },
      include: ['**/*.ts', '**/*.vue'],
    }),
  )
  execFileSync(
    process.execPath,
    [join(root, 'node_modules/vue-tsc/bin/vue-tsc.js'), '-p', tsconfig],
    {
      timeout: 90000,
      stdio: 'inherit',
    },
  )
} finally {
  rmSync(stage, { recursive: true, force: true })
}
