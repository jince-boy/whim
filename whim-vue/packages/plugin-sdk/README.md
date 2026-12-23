# Whim Vue 插件 SDK

`@whim/plugin-sdk` 提供隔离的 Vue 页面入口、Whim 公共组件与 Hooks、请求和授权上下文。`0.6.0-dev.1` 是当前 npm 开发包的版本号。它不代表插件系统已经发布稳定协议。使用旧版 JSON 声明的项目可查阅[原工具说明](../plugin-sdk-legacy/README.md)。

## 构建和安装

在 Whim 根目录执行以下命令。Node 26、pnpm 和前端依赖版本与 [whim-vue](../../package.json) 保持一致。

```sh
pnpm --dir whim-vue install --frozen-lockfile
cd whim-vue/packages/plugin-sdk
npm pack --pack-destination ../../../plugins/examples/device-loan/frontend
```

`npm pack` 自动执行 SDK 构建。生成的 `whim-plugin-sdk-0.6.0-dev.1.tgz` 可复制到任意独立工程安装。独立工程使用 npm 包中的 ESM、CSS 和类型声明，构建时无需访问宿主源码。示例已经声明本地包依赖，后续命令见[设备领用](../../../plugins/examples/device-loan/README.md)。要单独生成 `dist/`，在 `whim-vue` 下运行 `pnpm build:plugin-sdk`。

## 创建页面

在 `vite.config.ts` 使用 `definePluginConfig()`。Vite 以 `src/main.ts` 为库入口，输出 `dist/index.js`、`dist/style.css` 和页面依赖。在 `plugin.project.json` 的页面注册项填写 `"entry": "frontend/index.js"`。

```ts
import { definePluginConfig } from '@whim/plugin-sdk/vite'

export default definePluginConfig()
```

[入口](../../../plugins/examples/device-loan/frontend/src/main.ts)默认导出 `definePluginApp` 的返回值。插件 ID 和页面名必须与清单、注册表一致。宿主创建沙箱，模块和样式只在沙箱文档内加载。SDK 提供独立 Pinia、内存路由和 Naive UI 上下文。用 `routes` 注册插件内部路由，用 `setup(app, pinia, router)` 安装私有依赖。

```ts
import { definePluginApp } from '@whim/plugin-sdk'
import '@whim/plugin-sdk/style.css'
import Devices from './views/devices/index.vue'

export default definePluginApp({ pluginId: 'deviceLoan', page: 'devices', root: Devices })
```

| 功能 | 开发方式 |
| --- | --- |
| 表格和表单 | 通过 `DataTable`、`TableAction`、`SearchForm`、`useDataTable`、`useSearchForm` 和 `useFormDialog` 沿用后台写法。表单暴露 `formRef`、`formModel` |
| 公共组件 | 同包导出图标、图标选择、图片裁剪、密码输入、页面加载等公开入口。Naive UI 组件从 `naive-ui` 按需导入 |
| 登录与权限 | `useUserStore().hasPermission('plugin:deviceLoan:add')` 读取当前页面获准操作。`displayName`、`roleCode` 只含宿主主动授权的内容。界面隐藏按钮不替代服务端鉴权 |
| 状态和主题 | `usePluginContext().value` 读取页面、语言和菜单快照。`useThemeStore()` 提供主题与表格边框。使用插件自己的 Pinia 保存业务状态 |
| 字典和消息 | `useDictStore()` 提供 `getDictOptions`、`getDictNumberOptions`、`getDictData`。`message`、`useModal` 等在沙箱内运行，纯文本全局消息使用 `notifyHost` |

## 请求和系统服务

[业务请求](../../../plugins/examples/device-loan/frontend/src/views/devices/hooks/api.ts)用方法和路径匹配[操作注册表](../../../plugins/examples/device-loan/src/main/plugin/registration.json)。GET 传 `params`，其余方法传 `data`，可传 `signal` 取消。业务结果是 `ApiResponse<T>`，检查 `code`。连接失败、未授权、超时等错误会拒绝 Promise。

```ts
import { request, RequestMethod, type TablePage } from '@whim/plugin-sdk'
import type { Device } from './types'

const result = await request<TablePage<Device>>('/device/page', RequestMethod.GET, {
  params: { pageNum: 1, pageSize: 20 },
})
```

比如 `/device/departments` 匹配 `departments`，宿主按已安装版本调用插件 Java 控制器。控制器通过注入的 `OrganizationService` 获取允许读取的部门，宿主执行系统权限和数据范围检查。前端不需要宿主 Cookie、令牌或系统服务 URL。避免在 JSON 中把长整型主键转换为 JS 数字。

## 文件和公开地址

在[独立工程](../../../tools/plugin-dev/README.md)中为需要文件的写操作登记 `transport` 为 `upload` 或 `optionalUpload`，并申请 `files.upload`。前端调用 `request('/release/add', RequestMethod.POST, { data, file })`。`file` 是独立的浏览器 File，限定为非空且最多 20 MiB。保留旧文件时省略 `file` 并使用可选上传操作。不要在 `data` 中传递 `attachment` 或存储位置。

需要展示客户端访问地址时，使用 `usePluginContext().value.publicBase` 作为带网关前缀的公开地址。公开操作不进入管理页注册表。具体写法见[更新地址](../../../plugins/app-package-java/frontend/src/views/releases/components/UpdateLinks.vue)。

## 弹窗和通知

复杂表单继续使用 `useFormDialog()`、`useModal()` 或 `NModal`。组件在 iframe 内维护草稿、焦点和提交锁。外层遮罩由宿主补齐，点击外层时会交回最上层弹窗判定能否关闭。自定义弹层可在可见遮罩元素上标记 `data-whim-overlay`，退出动画结束后移除该元素。

纯文本提示和简单确认可以交给宿主。确认框显示插件名称和固定按钮，返回布尔值。每次只允许一个，已有插件模态窗口时直接返回 false。不能传 HTML 或渲染函数。需要等业务提交成功再关闭的操作仍使用 `useFormDialog`。

```ts
import { confirmWithHost, notifyHost } from '@whim/plugin-sdk'

if (await confirmWithHost('确认放弃本地草稿吗？')) {
  // 在插件内清理草稿后提示用户。
  notifyHost('info', '已放弃草稿')
}
```

生产页面没有宿主存储权限。通过 SDK 请求业务数据，禁止依赖宿主 DOM、浏览器存储、跨文档 Teleport 和直接连接后台。关闭工作区时会销毁 iframe，业务提交不能依赖离场回调。

## 宿主接入

`@whim/plugin-sdk/host` 供管理后台调用。`mountPluginPage(container, options)` 接收 `apiBase`、`resourceBase`、`title`、纯文本 `notify` 与 `confirm`、插件 ID、SHA-256 小写摘要、页面、注册表、当前访问范围和 `invoke` 函数。类型见[宿主入口](src/host.ts)和[页面接口](src/protocol.ts)。

- 资源目录由 `apiBase` 和工作区的 `/pluginPublic/assets/{digest}/` 组成。只允许完整摘要匹配的路径。生产 iframe 仅允许脚本运行。本机开发工具为指定工程提供独立的回环 Vite 页面。
- `access.operations` 必须是宿主按当前账号、插件授权和版本计算的操作名。SDK 再与 `pages[page].operations` 取交集。每页最多 16 个并发，单次 JSON 请求 64 KiB、响应 1 MiB。模块加载限时 15 秒，普通请求 30 秒，上传 120 秒。
- `invoke({ pluginId, digest, page, operation, input, signal })` 由宿主接入已授权的运行器网关。仅转发固定操作和单个参数对象。网关必须重新检查启用状态、摘要、页面、当前用户、操作和请求参数。禁止把插件传来的字段展开成宿主 HTTP 配置。取消请求无法保证已提交的写入回滚。
- 主题、语言、授权或字典变化时调用返回值的 `update(access)`。撤销操作会中止对应请求。退出登录、切换账号、关闭页面、切换版本、停用或卸载时立即 `dispose()`，并在服务端撤销授权。已发送的数据无法从第三方代码中收回。
- 管理后台已接入上传、启用、工作区和操作网关。部署方式见[在线管理说明](../../../docs/插件在线管理.md)。页面可在注册表中用 `title` 指定名称，用 `permission` 选择本页访问操作，省略时取本页第一个操作。首个页面的访问操作同时作为插件菜单权限。

## 扩展公共能力

[构建脚本](scripts/build.mjs)自动发现 `whim-vue/src/` 下的 `components/*/index.ts`、`hooks/*/index.ts` 和 `utils/*/index.ts`。单文件模块在 `moduleExports` 中登记相对 `src/` 的路径（不含 `.ts`）和导出范围。例如 [dictionary.ts](../../src/utils/dictionary.ts) 只公开 `createDictionaryReader`，[menu.ts](../../src/utils/menu.ts) 公开全部具名导出。调整清单后重新构建 SDK 并检查导出。

页面私有文件留在业务目录。框架作者需审查新增入口的依赖，涉及宿主状态或数据的功能要提供隔离适配或使用已授权服务。构建使用插件的请求、用户、字典、主题和消息适配，独立执行类型检查。
