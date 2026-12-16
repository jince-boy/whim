import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 构建产物仅供开发机提取声明，安装包不包含前端模块。
export default defineConfig({
  plugins: [vue()],
  build: { target: 'es2023', rollupOptions: { output: { entryFileNames: 'index.js' } } },
})
