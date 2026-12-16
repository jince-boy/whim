import { resolve } from 'node:path'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

const shared = {
  vue: 'WhimVue',
  'naive-ui': 'WhimNaiveUi',
  'vue-router': 'WhimVueRouter',
  '@whim/plugin-sdk': 'WhimSdk',
}

/** 生成可装入插件包的单文件入口，宿主依赖不得重复打包。 */
export function createWhimPluginConfig({ entry, outDir = 'dist' }) {
  return defineConfig({
    plugins: [
      vue(),
      {
        name: 'whim-native-single-entry',
        enforce: 'post',
        generateBundle: {
          order: 'post',
          handler(_options, bundle) {
            const names = Object.keys(bundle)
            if (names.length !== 1 || names[0] !== 'page.js') {
              this.error('Whim 原生页面只支持一个 page.js。请内联样式和其他静态资源。')
            }
            const page = bundle['page.js']
            if (page?.type !== 'chunk') this.error('Whim 原生页面入口必须是 JavaScript')
            // 在 IIFE 转换和压缩完成后添加模块导出，避免按脚本格式解析 export。
            page.code += '\nexport default __whimPage;\n'
            if (Buffer.byteLength(page.code) > 256 * 1024) {
              this.error('Whim 原生页面入口必须为 256 KiB 以内的 JavaScript。')
            }
          },
        },
      },
    ],
    build: {
      outDir,
      lib: { entry: resolve(entry), name: '__whimPage', formats: ['iife'], fileName: () => 'page.js' },
      rolldownOptions: {
        external: Object.keys(shared),
        output: {
          globals: shared,
          exports: 'default',
          banner: [
            'const __whimRuntime = globalThis.__WHIM_NATIVE_V1__;',
            'if (!__whimRuntime) throw new Error("Whim 原生插件运行接口不可用");',
            'const WhimVue = __whimRuntime.vue, WhimNaiveUi = __whimRuntime.naiveUi;',
            'const WhimVueRouter = __whimRuntime.vueRouter, WhimSdk = __whimRuntime.sdk;',
          ].join('\n'),
        },
      },
    },
  })
}
