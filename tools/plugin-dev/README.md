# Whim 插件开发

本指南从创建工程讲到打包交付。安装和授权见[插件在线管理](../../docs/插件在线管理.md)，运行机制和相关文档见[插件系统设计](../../docs/插件系统开发规划.md)。

## 第一次运行

拉取 Whim 源码。使用 JDK 25 或更高版本、Maven 3.9+、Node.js 26、npm 和 `whim-vue/package.json` 指定的 pnpm。在仓库根目录执行下列命令。`<名称>` 表示插件目录名，使用小写字母开头，支持小驼峰或短横线分词。Windows PowerShell 也可以把 `node whim` 写成 `.\whim`。

```sh
node whim doctor
node whim create <名称>
```

创建命令会生成空白页面、Spring 入口、页面访问权限和项目说明。插件工程在 `plugins/<名称>/`，新模块登记到 `plugins/pom.xml`。项目不会扫描已有 ZIP 或将示例目录加入 Maven。已存在的同名目录和同标识插件不会被覆盖。

官方工程名、ZIP 文件名、插件清单的 `name` 和市场名称约定以 `whim-` 开头。菜单标题独立配置，例如 `whim-app-package` 在市场展示为「whim-软件包管理」，菜单为「软件包管理」。工程改名时保留已发布的 `pluginId`，以维持权限、数据和客户端地址的兼容性。第三方也可以使用该前缀，宿主只通过实际安装渠道判断来源。

**不用发布 Whim SDK。** Java 工程继承 [plugins/pom.xml](../../plugins/pom.xml)，通过 Maven 直接引用仓库里的 [Java SDK](../../whim-framework/whim-plugin-sdk/README.md)。前端以 `file:` 依赖关联 [Vue SDK](../../whim-vue/packages/plugin-sdk/README.md)，工具先在本地生成该包导出的 JS、样式和类型声明。Maven、pnpm 和 npm 仍需解析第三方依赖。首次构建需要可用的依赖源，缓存齐全时可追加 `--offline`。

## 在 IDEA 中开发

1. 打开 **Whim 仓库根目录**，以 Maven 项目导入根 `pom.xml`。为项目和 Maven 选用 JDK 25 或更高版本。使用默认 `dev` 配置，单独启用 `prod` 会排除本地开发插件。
2. 创建插件后，在 Maven 工具窗口执行 **Reload All Maven Projects**。在 `whim-local-plugins` 下找到新模块，确认 `src/main/java` 是源码目录。可从 `PluginApplication` 的 `@WhimPluginApplication` 跳到仓库里的 Java SDK。
3. 前端项目在插件的 `frontend/`。使用 IDEA 的 Node.js、JavaScript/TypeScript 和 Vue 支持。选择 Node.js 26，类型声明由本地 SDK 构建产生。新克隆已有插件或首次安装中断时，执行 `node whim sync <名称>` 恢复依赖和配置。
4. 在 IDEA 终端使用根目录命令开发和打包。插件命令不会写入 `.run/`。

**断点调试**。先停止需要调试的宿主，在终端执行 `node whim dev <名称> --debug-own-code`，等宿主启动后用 Debug 运行共享的「插件 JVM 调试」，连接 `127.0.0.1:5005`。安装并启用本次构建后，从页面发起实际请求即可进入对应业务方法。仅在本机调试自己的可信代码。无需给插件增加 `main` 方法。

## 本机联调

在仓库根目录执行 `node whim dev <名称>`。默认沿用宿主的 MySQL 和 Redis，无需给每个插件配置数据库。

- **后端已启动**。CLI 核对本机宿主的公开接口后复用现有进程。只启动管理端和插件前端，不启动第二个 JVM，也不会修改现有进程的配置。若端口被其他服务占用，命令会提示并退出。
- **后端未启动**。CLI 使用宿主的 `dev,pluginLocal` 配置启动回环监听的联调后端。启动时会执行 Flyway 迁移，文件和密钥目录相对仓库根目录解析。不要指向生产数据库。
- **Java 热重载**。需要由本命令启动宿主。已经在 IDEA 中运行普通后端时，先停止该进程，再执行一次 `dev`。直接复用的 JVM 继续运行原有 Java 代码。

按需在 `plugins/<名称>/.whim/dev.env` 覆盖配置。文件由样例初始化，不提交到 Git。已有系统环境变量优先，文件中的空值不覆盖宿主默认值。数据库参数仅在 CLI 启动后端时生效。

| 配置项 | 说明 |
| --- | --- |
| `MYSQL_DB`、`MYSQL_USER`、`MYSQL_PASSWORD` | 可选的开发库及其账号。口令含 `#` 时请加引号 |
| `REDIS_DB` | 可选的 Redis 逻辑库编号 |
| `MYSQL_HOST`、`MYSQL_PORT`、`REDIS_HOST`、`REDIS_PORT` | 可选的数据库和 Redis 地址与端口 |
| `WHIM_DEV_PORT` | 优先使用该端口查找或启动宿主，未指定时读取 `SERVER_PORT`，默认 8089 |

打开 `http://localhost:5173`，用开发环境账号登录。首次使用需在插件管理页本地安装终端显示的 ZIP，确认来源和风险、授权并启用。普通用户还需要角色权限。复用现有宿主时，只有已启用版本和本次验包的 SHA-256 完全一致，联调管理端才会加载 `http://127.0.0.1:5174/` 上的 Vue 源码。纯后端插件不占用 5174 端口。

保存 Vue 文件后，Vite 会更新当前页面。保存 `src/main` 中的 Java 源码或资源后，CLI 合并连续修改并重新编译。宿主核对 ZIP 摘要、插件标识、版本和完整运行清单。契约相同且原安装仍然启用时，宿主按原授权启动候选实例，提交后更换类加载器，已打开的工作区需要刷新。构建或启动失败时，原实例继续处理请求。临时构建不会写回已安装的 ZIP。

改动页面、操作、能力、任务、依赖或迁移等契约时，发布新版本并重新确认。仅需复用上次 ZIP 启动时追加 `--reuse`。按 Ctrl+C 退出联调，只停止本次命令启动的服务。

## 卸载本地工程

先停止该工程的联调，再执行 `node whim uninstall <名称>`。终端会显示目标绝对路径，输入完整工程名确认，输入其他内容取消。非交互环境中只有显式传入 `--yes` 才会删除。

该操作从 `plugins/pom.xml` 移除模块，并永久删除工程目录及其源码、本地配置、依赖和构建产物。如果已经手动删除目录，命令只清理对应的 Maven 登记。运行中的后台、已安装版本、业务表和附件不受影响，后台版本请在插件管理页中单独卸载。

## 开发第一个操作

初始页面没有示例业务。宿主要求页面至少关联一项可授权操作，因此骨架保留 `view` 作为访问权限。可以按业务替换，同时维护页面授权和控制器映射。

| 文件 | 开发者维护的内容 |
| --- | --- |
| `pom.xml` | 插件版本、自己的 Java 依赖 |
| `src/main/plugin/whim-plugin.json` | 插件标识、名称、入口、API 兼容范围及宿主能力申请 |
| `src/main/java/` | 使用 Spring 控制器、Service 和 Mapper 编写业务。普通操作标注 `@SystemCheckPermission("plugin:插件标识:操作码")` |
| `plugin.project.json` | 声明页面、操作码和标题。页面的 `permission` 必须引用该页 `operations` 中的一项 |
| `frontend/src/views/home/index.vue` | 页面实现，使用 SDK 组件及生成的请求方法 |

每个控制器方法声明唯一的 Spring 映射，最多接收一个请求对象。普通操作默认按完整权限码匹配，也可以显式填写 `handler`。公开接口必须明确指定处理方法、传输方式和所需能力，不能登记到后台页面。

运行 `node whim sync <名称>` 后，工具更新 `src/main/plugin/registration.json`。开启 `generateClient` 时，还会生成 `frontend/src/whim.generated.ts`。调用方法按操作码命名，GET 使用 `params`，写操作使用 `data`，必传附件的操作要求 `file`。公开操作不生成后台调用。工具使用 JDK Class-File API 读取方法签名及当前工程 DTO、VO 字段。生成器识别校验注解、集合、枚举及常用泛型，解开 `Result<T>`，大整数对应 `number | string`。外部类型和无法解析的泛型降级为 `unknown`。自定义序列化、别名和复杂泛型需由作者核对，可手动封装或显式指定返回类型。不要直接编辑生成文件。

## 菜单与页面

在仓库根目录运行 `node whim page <名称> <页面标识>`，给标准骨架添加空白页面。页面标识以小写字母开头，只含字母数字，最长 44 位。命令创建 `frontend/src/views/<页面标识>/index.vue` 和独立的 Java 权限入口，登记页面与操作，再同步注册表和请求方法。标题、父目录和排序可在 `plugin.project.json` 调整。已有页面、控制器和自定义前端入口不会被覆盖。已经安装的插件新增页面后，需要提高版本并重新安装授权。

新工程的 `plugin.project.json` 包含 `navigation`。保留空对象时，每个页面直接放在「插件」目录下，以 `/plugins/<插件标识>/<页面标识>` 进入。`navigation.directories` 按标识声明子目录，目录与页面都支持 `title`、`icon`、`sort` 和 `parent`。`parent` 只能引用本插件内的目录，省略时使用「插件」根目录。最多各 32 个目录和页面，不能循环引用。构建时请移除 `navigation.mount`，宿主会忽略旧包里的外部挂载点。

每个页面的 `permission` 必须独立并包含在该页 `operations` 中。共享操作只登记一次按钮。角色按权限码显式授权，停用再启用保留菜单主键和授权。升级按清单更新层级，保留管理员改过的标题、图标和排序。新骨架由 `frontend/src/main.ts` 自动收集 `views/*/index.vue`。自定义前端入口时，在 `definePluginApp` 的 `pages` 映射里按页面标识登记 Vue 组件。

纯后端插件设置 `pages` 和 `navigation` 为空对象，保留至少一项受保护的操作。构建跳过页面产物，按钮归入授权树的「插件」目录。仅有按钮时侧边栏不显示该目录。

## 配置与后台能力

在 `src/main/plugin/whim-plugin.json` 声明需要的扩展。各项都是以小驼峰名称为键的对象，每类最多 32 项。除依赖外，每项均须提供 `title`。任务、订阅和服务的键与插件 Spring Bean 名称一致。宿主验包后自动列出需要管理员批准的能力。

| 声明 | 含义 | Java SDK |
| --- | --- | --- |
| `settings` | 每项声明 `type` 和 `default`。支持 `string`、`integer` 和 `boolean`。文本至多 1024 字符，整数使用 32 位有符号范围，整体最多 32 KiB。只保存非敏感值 | 注入 `PluginSettings`，调用 `get` 读取当前安装版本的最新值 |
| `jobs` | `cron` 使用 Spring 六段表达式，按宿主时区触发。跨节点按调度秒去重，运行中跳过重叠触发，停机期间不补跑 | 实现 `PluginJob.run` |
| `dependencies` | 键为依赖插件的标识。`minVersion` 和 `maxVersion` 是包含边界的三段版本。`services` 是允许请求的服务名数组 | 注入 `PluginBridge`，调用 `request` |
| `services` | 声明可供已授权依赖方调用的专用服务 | 实现 `PluginEndpoint.invoke` |
| `publishes` | 按名称声明允许发布的事件 | 在受保护的业务事务内使用 `PluginBridge.publish` |
| `subscriptions` | `pluginId` 指向已声明的依赖，`event` 对应其发布名称 | 实现 `PluginEventHandler.receive` |

传输正文使用不超过 64 KiB 的 JSON 对象。任务和插件间回调不继承登录用户的权限。事件在当前事务成功提交后投递到本机仍在运行的订阅实例，连续投递最多 16 层，不保证持久送达或自动重试。关键业务需在插件业务表内自行保证幂等和补偿。启用前先启用依赖插件。停用、卸载和切换版本前需满足依赖方的版本、事件和服务约束。

## 命令清单

| 根目录命令 | 用途 |
| --- | --- |
| `node whim help` | 查看命令和选项 |
| `node whim doctor` | 核对工具链、宿主版本和仓库内的 SDK |
| `node whim create <名称>` | 生成空白工程，登记 Maven 模块并准备依赖 |
| `node whim uninstall <名称>` | 确认后永久删除本地工程并清理 Maven 登记 |
| `node whim page <名称> <页面标识>` | 添加空白页面、独立入口权限和操作，自动同步工程 |
| `node whim list` | 列出已登记的本地插件目录、标识和名称 |
| `node whim sync <名称>` | 恢复依赖，编译并同步注册表和请求方法 |
| `node whim check <名称>` | 检查生成文件是否过期，执行 Vue 类型检查 |
| `node whim dev <名称>` | 优先复用本机宿主，按需启动联调服务，可追加 `--debug-own-code` 或 `--reuse` |
| `node whim build <名称>` | 构建插件，使用同一源码版本的宿主检查清单、权限、图片和 Spring 装配 |

只构建和验包不需要启动数据库。验包会加载 Java 类，只在可信工程中执行。产物为 `plugins/<名称>/target/` 下的 ZIP 和校验值。第三方作者自行交付，用户通过本地安装确认风险。

## 常见问题

- **IDEA 无法解析 SDK**。确认打开的是仓库根工程，`dev` 已启用，`plugins/pom.xml` 中有本插件，并重新加载 Maven。单独打开插件目录无法获得整个源码工程的模块关系。
- **前端提示找不到 SDK**。在根目录运行 `node whim sync <名称>`，核对 pnpm、npm 及第三方依赖源。不要把 SDK 文件复制到全局仓库。
- **无法连接调试端口**。确认由 `node whim dev <名称> --debug-own-code` 启动了后端，并使用「插件 JVM 调试」连接本机 5005。
- **页面没有热更新**。核对当前启用的归档摘要和终端中显示的 SHA-256，确认 5173、5174 只由本次联调使用。
- **团队协作**。建议一并提交插件源码、前端锁文件、生成文件和 `plugins/pom.xml`。不要提交本地口令、依赖缓存和 `.idea`。

## 业务表和迁移

业务表使用宿主连接池。将 SQL 按版本放在插件的 `src/main/plugin/database/migration/` 下，文件名使用 `V1__create_tables.sql` 这样的版本格式。宿主根据脚本自动申请 `plugin.database`，启用时按插件分配表前缀和独立迁移历史。页面同样由宿主自动申请 `plugin.frontend`。这两项无需写入 `capabilities`。

SQL 使用逻辑表名，避免手写宿主分配的前缀。已发布脚本不得删除或修改。升级时只追加版本更高的脚本。回退时仍会校验已执行的迁移，无法通过切换代码撤销已提交的 DDL。

## 版本兼容

新建工程时工具会把当前公共 API 版本写入 `src/main/plugin/whim-plugin.json`。模板中的插件版本跟随业务工程，宿主版本跟随 Whim 根工程。以下内容可放在清单顶层。

```json
{
  "compatibility": {
    "apiVersion": "1.0.0",
    "minHostVersion": "1.0.0",
    "maxHostVersion": "2.0.0"
  }
}
```

- `apiVersion` 表示插件所需的最低 API，同一主版本内宿主必须达到该版本。主版本不同不能装配。它和 Maven、npm 工件版本分别管理。
- 两个宿主边界可分别省略。包含下限，排除上限。每项必须是三段十进制数字字符串，每段最多九位，零以外的数字不能带前导零。
- 必须声明 `compatibility.apiVersion`。生成注册表、宿主验包、安装、启用和重启恢复都会校验兼容性。升级前在目标宿主源码中重新执行构建和验包。

## 设置插件图标

添加 `src/main/plugin/logo.png` 即可设置插件图片。推荐 256 × 256 像素的正方形 PNG，支持透明背景，文件最大 1 MiB。无需填写 JSON 字段。使用配套的新版 SDK 构建后，ZIP 根目录应包含 `logo.png`、`whim-plugin.json` 和 `registration.json`。已经发布的包需要提高版本号并更新归档摘要。

安装时，宿主将原图等比缩放到 104 × 104 像素以内，以 PNG 格式保存在本地。已安装卡片和管理弹窗使用该缩略图。缺少图片或图片加载失败时显示插件名称的首字。清单的可选 `icon` 仅指定初次创建后台菜单时的 Lucide 图标名，已有菜单保留管理员的配置。
