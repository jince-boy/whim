import vue from '@vitejs/plugin-vue'
import { defineConfig, mergeConfig, type UserConfig } from 'vite'

/** 插件在独立站点的安装目录内加载，约束入口和资源均使用相对路径。 */
export function definePluginConfig(config: UserConfig = {}): UserConfig {
  return defineConfig(
    mergeConfig(config, {
      base: './',
      plugins: [vue()],
      build: {
        outDir: 'dist',
        emptyOutDir: true,
        sourcemap: false,
        assetsDir: 'assets',
      },
    }),
  )
}
