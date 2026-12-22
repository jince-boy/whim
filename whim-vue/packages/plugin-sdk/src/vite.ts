import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig, type UserConfig } from 'vite'

/** 生成宿主可以直接导入的 ES 模块，所有静态引用相对于当前版本的资源地址。 */
export function definePluginConfig(config: UserConfig = {}): UserConfig {
  return defineConfig(
    mergeConfig(config, {
      base: './',
      plugins: [
        vue(),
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
