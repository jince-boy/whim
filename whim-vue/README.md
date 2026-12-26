# whim-vue

Docker 本地构建使用本目录的 `Dockerfile`、`compose.yaml` 和 `.env`，与后端独立构建和启动。服务器导入镜像后只需上传 `compose.yaml`，使用默认部署参数时无需 `.env`；Nginx 模板目录在首次启动时自动初始化。完整步骤见 [Docker 部署说明](../docs/部署指南.md)。HTTP 和 HTTPS 均支持请求加密；缺少浏览器 SubtleCrypto 时按需加载兼容实现，仍发送相同格式的 JWE 密文。

This template should help get you started developing with Vue 3 in Vite.

## Recommended IDE Setup

[VSCode](https://code.visualstudio.com/) + [Volar](https://marketplace.visualstudio.com/items?itemName=Vue.volar) (and disable Vetur).

## Type Support for `.vue` Imports in TS

TypeScript cannot handle type information for `.vue` imports by default, so we replace the `tsc` CLI with `vue-tsc` for type checking. In editors, we need [Volar](https://marketplace.visualstudio.com/items?itemName=Vue.volar) to make the TypeScript language service aware of `.vue` types.

## Customize configuration

See [Vite Configuration Reference](https://vite.dev/config/).

## Project Setup

使用 Node.js 26 和 pnpm 12.8.1。`package.json` 的 `packageManager` 字段锁定 pnpm 版本。

```sh
pnpm install
```

### 环境配置

首次运行前，将 `.env.example` 复制为 `.env`，然后按需修改：

```powershell
Copy-Item -LiteralPath .env.example -Destination .env
```

| 变量                   | 用途                                       |
| ---------------------- | ------------------------------------------ |
| `VITE_PORT`            | 开发服务器端口                             |
| `VITE_API_BASE_URL`    | 接口公共路径前缀，Axios 和开发代理统一使用 |
| `VITE_APP_TITLE`       | 浏览器标签、登录页、侧栏标题和默认水印     |
| `VITE_APP_DESCRIPTION` | 登录页介绍和 HTML 页面描述                 |
| `VITE_APP_COPYRIGHT`   | 登录页和页面底部的版权文案                 |

标题、描述、版权和接口前缀必须填写。仓库只提交 `.env.example`；`.env`、`.env.development`、`.env.production` 和其他 `.env.*` 文件均为本地配置，不提交到 Git。需要按环境覆盖时，在对应模式的文件中配置同名变量即可。

`VITE_API_BASE_URL` 默认配置为 `/api`，必须以 `/` 开头，不能带末尾 `/`、查询参数或片段。业务接口只填写 `/system/...`，公共 Axios 实例为普通请求和文件下载统一添加前缀。例如修改为 `/gateway` 后，登录请求会访问 `/gateway/system/auth/login`。开发代理自动匹配该前缀并将其剥离后转发到 `http://localhost:8089`；生产环境的反向代理也需要匹配配置的前缀并剥离，再转发到后端的 `/system/...` 路径。

环境变量在开发服务器启动或构建时读取；修改后需要重启开发服务器或重新构建。`VITE_` 变量会进入浏览器端构建产物，应只填写公开配置。详见 [Vite 环境变量文档](https://vite.dev/guide/env-and-mode)。用户已保存的自定义水印继续生效，恢复默认主题时使用新的项目标题。

### 真实后端登录

开发和生产环境的业务请求均连接真实后端，本地开发前需要启动后端及其依赖服务。

开发服务器将 `/api/system/auth/...` 转发到已启动的 `http://localhost:8089/system/auth/...`，登录流程与 `AuthController` 保持一致：

- 填好账号密码并点击登录后请求 `GET /system/auth/captcha`。开启验证码时按 `puzzle.type` 展示滑块拼图、旋转对齐、滑动还原、文字点选或图标点选，可用鼠标、触屏或键盘操作。过期再作答时重新取图，不在后台轮询。
- `POST /system/auth/login` 的加密前字段为 `username`、`password` 和开启验证时的 `captcha`。挑战编号和本次操作的采样点随密码一起提交，见[行为验证码模块](../whim-framework/whim-captcha/README.md)。
- 使用返回的 `tokenType` 和 `accessToken` 组成 `Authorization` 请求头。勾选“保持登录”时保存到 `localStorage`，否则保存在当前标签页的 `sessionStorage`；密码不落盘，服务端控制会话有效期。
- 登录后由导航守卫获取用户信息、授权菜单和 `GET /system/homePage/current` 返回的首页候选，并恢复登录前访问的业务地址。首页按用户、角色、有效主部门、全局默认的顺序匹配，匹配多个角色时按优先级和配置 ID 升序选择。缺少组件或无菜单访问权时继续尝试下一项。全部未命中时进入首个可访问的菜单页面，再无可用菜单时进入 `/noAccess`。
- 刷新业务地址时会重新初始化用户和菜单，并在路由注册完成后重新匹配原地址，保留查询参数和 hash。隐藏菜单保留授权路由，按钮和停用分支不生成导航，外链只生成外部链接。初始化失败时清理本地会话，避免进入缺少权限数据的页面。
- 退出时请求 `POST /system/auth/logout`，成功后清理令牌、用户资料、菜单、标签页和页面缓存。会话失效返回 401 时回到登录页。

登录需要使用数据库中的有效账号，并按系统设置完成安全验证及两步验证。

### Compile and Hot-Reload for Development

```sh
pnpm dev
```

### Type-Check, Compile and Minify for Production

```sh
pnpm build
```

TypeScript 7 用于检查 Node 配置文件；Vue 单文件组件和 ESLint 使用微软官方的 TypeScript 6 兼容包。两者通过 npm 别名同时安装，以兼容依赖编译器 API 的工具。参见 [TypeScript 官方说明](https://devblogs.microsoft.com/typescript/announcing-typescript-7-0/#running-side-by-side-with-typescript-60)。

### Lint with [ESLint](https://eslint.org/)

```sh
pnpm lint
```

### 公共组件

| `src/components/` 下的目录 | 用途 |
| --- | --- |
| `dataTable` | 数据表格、分页和行内操作 |
| `searchForm` | 列表筛选表单、查询和重置 |
| `formDialog` | 打开表单弹窗和操作确认框 |
| `richTextEditor` | 编辑富文本、处理正文图片和清理 HTML |
| `passwordInput` | 输入密码并显示强度 |
| `imageCropper` | 裁剪头像和其他图片 |
| `siteLogo` | 在登录页和导航中展示站点 Logo，加载失败时显示内置图片 |
| `appIcon` | 按名称显示图标，为菜单和按钮提供图标 |
| `iconPicker` | 在表单中搜索、预览和选择图标 |

顶栏菜单搜索位于 `src/layout/components/menuSearch`，主题设置抽屉位于 `src/layout/components/themeSettings`。

#### 富文本编辑器

从 `@/components/richTextEditor/RichTextEditor.vue` 导入组件。只需编辑文字、链接或表格时，使用 `<RichTextEditor v-model="contentHtml" />` 即可。页面可传入 `placeholder` 和 `aria-label`，传入 `maxlength` 会显示字数和超限提示，提交时的校验由表单负责。

需要插图时，传入 `:image-handlers="{ upload, load }"`。上传函数接收文件和 `AbortSignal`，返回正整数文件 ID 字符串；读取函数接收文件 ID 和 `AbortSignal`，返回图片 Blob。保存的 HTML 通过 `data-file-id` 引用图片。表单可以绑定 `v-model:busy`，在图片读取或上传期间阻止提交。

### 图标组件

图标统一使用 `@lucide/vue` 提供的 Vue 组件，不依赖图标字体、远程图标服务或手工下载的图标资源。

- 页面通过 `src/components/appIcon/AppIcon.vue` 使用图标，例如 `<AppIcon name="search" :size="20" />`。按钮和菜单的渲染函数继续使用 `createIcon('search')`。
- `src/components/appIcon/iconCatalog.ts` 提供统一图标入口。`commonIcons.ts` 直接引用页面常用组件；首次打开选择器或使用其他图标时，才加载 `lucideCatalog.ts` 中的完整目录，随后按名称加载单个组件并缓存。目录通过 Vite 懒加载 glob 从安装的 Lucide 包生成，升级依赖即可更新，无需逐个注册。不要导入整个图标库命名空间。`iconLabels.ts` 维护常用中文搜索词，其余图标可按完整英文名称搜索。
- `AppIcon` 默认尺寸为 `1em`、描边宽度为 `2`，颜色继承当前文字颜色。需要指定尺寸时使用 `size`，不要通过页面样式单独拉伸图形或补偿偏移。
- `IconPicker` 默认展示完整目录，使用与 Lucide 官网相同的 Fuse.js 搜索阈值及英文元数据权重，匹配名称、官方别名、标签、分类，并保留常用中文关键词和组合词搜索；例如 `home` 可以找到正式名称为 `house` 的图标。输入防抖为 150ms，搜索索引只在目录变化时重建。八列网格使用 `NVirtualList` 按行虚拟化，仅挂载可见行及缓冲行；滚动时卸载离屏行，关闭后卸载列表，图标组件只在需要显示时加载。保留清空、方向键、Home/End、禁用及表单校验。`iconData` 如需限制选项，传入 `IconOption` 数组，可提供 `keywords`、`aliases`、`tags` 和 `categories`；`name` 必须属于统一目录。
- `iconSearchMetadata.json` 保存与当前 `@lucide/vue` 版本对应的官方搜索数据，随完整目录延迟加载，搜索时无需访问外部网站。升级 Lucide 依赖后运行 `pnpm sync:icon-metadata`：脚本从官方版本归档同步全部图标元数据，并保留上游许可证 `lucide.LICENSE`；需要 Node.js 和系统 `tar` 命令，下载和解压各有 30 秒超时。正常构建不联网同步。官网可能使用更新版本及不同的默认排序，因此不保证结果数量、顺序完全相同。
- 菜单仍保存字符串图标名称。空值不渲染，未知名称显示问号占位。Flyway `V3__migrate_menu_icons_to_lucide.sql` 在后端下次启动时转换原目录中的历史菜单图标，部署时应先完成该迁移，再发布新前端；已有页面需刷新以重新获取菜单。

### 接口代码组织

业务接口请求按使用功能就近放置；`src/api/index.ts` 只维护公共 Axios 请求封装和统一响应类型：

- 页面接口放在对应页面的 `hooks/api.ts`，请求和响应类型放在同目录的 `types.ts`。
- 字典类型、字典数据、菜单、登录日志和操作日志各自维护接口；登录接口位于 `src/views/login/hooks/api.ts`。
- 当前用户信息由用户 store 使用，接口和类型位于 `src/stores/modules/user/`。
- 当前用户菜单由权限 store 使用，接口和导航字段类型位于 `src/stores/modules/permission/`，不依赖菜单管理页面。
- 多处使用的同一个接口从所属功能的 `api.ts` 复用，例如字典选择组件复用 `src/views/system/dictData/hooks/api.ts`。

公共 HTTP 请求、拦截器、文件下载和 `ApiResponse<T>` 由 `src/api/index.ts` 提供，业务接口通过 `@/api` 引用。`request()` 返回统一响应体，Axios 实例保留完整响应；HTTP 401 和业务码 401 会清理登录状态并跳转到登录页，其他业务码仍由调用方处理。下载会拦截 JSON 格式的业务错误，并支持 `Content-Disposition` 的 UTF-8、带引号和不带引号的文件名。

### 动态导航与应用 API

- `src/router/index.ts` 定义固定路由；`permission.ts` 负责登录守卫；`dynamicRoutes.ts` 将授权菜单转换为菜单树与 Layout 下的业务路由。
- 在菜单管理的“页面组件”中手动填写相对于 `src/views/` 的业务页面路径，例如 `system/dictType/index` 或 `system/user/UserList.vue`。`.vue` 后缀可省略。`src/router/dynamicRoutes.ts` 按菜单的 `component` 路径懒加载对应文件，并将已有的首页标识 `layout/default/index` 映射到 `home/index.vue`。
- 菜单 `path` 按完整站内地址解释；未带开头 `/` 时补齐，不按父目录重复拼接。`param` 使用查询字符串格式，例如 `tab=basic`。
- 消息和加载条统一从 `@/plugins` 导入 `message`、`loadingBar`，由 Naive UI `createDiscreteApi` 创建并同步主题，不挂载到 `window`。弹窗继续通过 Provider 和 `useModal()` 使用。
- 组件及其 hooks 使用 `useRouter()`、`useRoute()`；组件外代码导入路由实例。会话清理使用 `clearUserInfo()`、`clearTabs()`、`resetRouter()` 等明确动作，不调用 `$reset()`。
