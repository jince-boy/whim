# Whim Vue 插件开发 SDK 0.4.0

旧版声明式插件的前端工程使用 Vue 3.5、Vite 和 `@whim/plugin-sdk`。Vue 入口从 `@whim/plugin-sdk/build` 导入 `buildPlugin` 并传入根组件。构建阶段执行 Vue 组件以提取声明，页面只允许使用下述 SDK 布局。宿主不加载插件脚本。

| 组件 | 职责 |
| --- | --- |
| `PluginCollection` | 关联后台列表操作，指定标题、分组字段、初始分组和当前记录标题 |
| `PluginState` | 状态值及其显示名称 |
| `PluginColumn`、`PluginDetail` | 按声明顺序显示的列和额外详情 |
| `PluginMetric` | 引用列表查询的统计输出 |
| `PluginAction` | 将新增、编辑、发布、撤回、删除按钮绑定到后台操作，可按状态显示 |
| `PluginForm`、`PluginField` | 多个操作共享表单，字段可声明多行输入或编辑时锁定 |

开发工程的 Vue 代码可复用子组件、常量与 TypeScript 类型。按钮显示和输入框锁定只控制页面交互，操作前提、授权与写入条件由 Java 工程声明并由宿主执行。表单字段类型、限制和标题来自请求模型。SDK 会核对字段、操作码、状态、分组和统计引用。

## 构建与打包

在配置了旧版 SDK 构建脚本的前端工程中执行 `npm ci --ignore-scripts` 后，`npm run build` 做类型检查、编译 Vue 并生成 `dist/whim-page.json`。`npm run package` 会先构建后端和前端，再调用 `whim-plugin .. --project`。请仅在开发机上构建可信源码。

打包命令支持两种输入。

- `whim-plugin <工程目录> --project` 读取工程清单、`backend/target/whim-operations.json` 和 `frontend/dist/whim-page.json`，生成 `dist/whim-plugin.json` 供审核。
- `whim-plugin <清单目录>` 使用已有的完整 API 4 清单，适用于单文件插件。

两种模式都会把 `whim-plugin.json` 和同目录下可选的 `logo.png` 放入安装包 `dist/<目录名>-<版本号>.zip`，打印 SHA-256。Logo 推荐使用 256 × 256 像素的 PNG，最大 1 MiB。打包前将 UTF-8 清单的换行统一为 LF。宿主在安装时重新验证结构与能力依赖。

参见[旧清单结构与授权说明](../../../whim-framework/whim-plugin-sdk/docs/legacy.md)。新开发的 Vue 页面使用[独立应用 SDK](../plugin-sdk/README.md)。
