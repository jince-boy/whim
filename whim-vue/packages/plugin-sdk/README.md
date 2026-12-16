# Whim 原生插件前端 SDK

使用 Whim 宿主的表格、请求拦截器、Vue、Naive UI 和路由，不需要克隆宿主源码。当前支持受信任的原生插件；页面和宿主共享浏览器执行环境，SDK 不是安全沙箱。

1. 在独立的 Vue + TypeScript 项目中安装本 SDK、Vite 和与目标宿主兼容的 Vue、Naive UI、Vue Router。使用 npm 或 pnpm 引入 SDK 安装包。
2. 在入口默认导出 Vue 页面组件。从 `@whim/plugin-sdk` 引入 `DataTable`、`useDataTable` 和 `request`，使用 `@register` 连接表格。
3. 在 Vite 配置中用 `createWhimPluginConfig({ entry: 'src/index.ts' })`（从 `@whim/plugin-sdk/vite` 导入），执行 `vite build` 得到 `dist/page.js`。在插件包中存为 `ui/page.js`。共享依赖由宿主提供；其他插件私有依赖随页面打包。将额外 CSS、图片等内联；多文件入口不属于当前协议。

组件运行在宿主的主题和布局上下文内。插件样式必须限定在自己的页面，不得重置全局样式。当前不支持在没有 Whim 宿主的普通 Vite 页面中直接预览宿主组件。
