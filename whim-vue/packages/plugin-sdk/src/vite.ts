import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig, type UserConfig, type Plugin } from 'vite'

/** 将生产包的公共依赖绑定到宿主实例，开发服务器仍使用工程自己的依赖进行热更新。 */
function sharedDependencies(): Plugin {
  const dependencies = new Set(['vue', 'vue-router', 'pinia', 'naive-ui', 'axios'])
  const prefix = '\0whim:'
  return {
    name: 'whim-shared-dependencies',
    enforce: 'pre',
    apply: 'build',
    resolveId(source) {
      return dependencies.has(source) ? prefix + source : null
    },
    async load(id) {
      if (!id.startsWith(prefix)) return null
      const name = id.slice(prefix.length)
      const exports = Object.keys(await import(/* @vite-ignore */ name))
        .filter(key => /^[a-zA-Z_$][a-zA-Z0-9_$]*$/.test(key))
      // 生成静态具名导出，构建器只保留插件真正引用的成员。
      return [
        'const shared = globalThis[Symbol.for("whim.dependencies.v1")][' + JSON.stringify(name) + ']',
        ...exports.map((key, index) => 'const member' + index + ' = shared.' + key +
          '; export { member' + index + ' as ' + key + ' }'),
      ].join('\n')
    },
  }
}

/** 以浏览器原生模块和单份样式表构建插件。 */
export function definePluginConfig(config: UserConfig = {}): UserConfig {
  return defineConfig(
    mergeConfig(config, {
      base: './',
      plugins: [
        vue(),
        sharedDependencies(),
        {
          name: 'whim-native-browser',
          apply: 'build',
          // 库模式默认保留 Node 环境变量，浏览器直接加载的模块必须在构建时完成替换。
          config: () => ({ define: { 'process.env.NODE_ENV': JSON.stringify('production') } }),
        },
      ],
      server: { cors: { origin: 'http://localhost:5173' } },
      build: {
        lib: {
          entry: 'src/main.ts',
          formats: ['es'],
          fileName: () => 'index.js',
          cssFileName: 'style',
        },
        cssCodeSplit: false,
        outDir: 'dist',
        emptyOutDir: true,
        sourcemap: false,
        assetsDir: 'assets',
      },
    }),
  )
}
