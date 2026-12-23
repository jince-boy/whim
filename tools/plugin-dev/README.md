# Whim 独立插件开发工具

开发包包含命令行工具、Maven 和 Vue 模板、Whim 的 Maven 工件、前端 SDK、管理端静态文件与配套后端。使用 JDK 25、Maven 3.9、Node.js 26 和 npm。首次需要从自己配置的源解析第三方依赖。宿主和插件各自需要的 MySQL、Redis 及存储服务由开发者提供。只在可信本机工程中运行开发命令。

## 新建和构建

在开发包的上级目录运行以下命令。Windows 可用相同的 Node 命令。独立工程不依赖 Whim 源码。开发包会将自有 Maven 工件复制到工程的 `.whim/repository`，不改全局配置。IDE 也应使用这个仓库。命令行工具单独从 npm 包安装时，需另行提供 Maven 仓库或先安装后端 SDK。首次构建要下载第三方依赖，离线模式仅适用于已填充的对应仓库。

```sh
node whim-kit/whim-plugin.mjs doctor
node whim-kit/whim-plugin.mjs init invoice-tools invoiceTools
cd invoice-tools
node ../whim-kit/whim-plugin.mjs install
node ../whim-kit/whim-plugin.mjs build
node ../whim-kit/whim-plugin.mjs check
node ../whim-kit/whim-plugin.mjs verify ../whim-kit/whim-start.jar
```

`init` 不覆盖已有目录。第三个参数可指定其他前端 SDK 的 tgz 路径。`install` 读取锁文件，`sync` 编译控制器并生成 `src/main/plugin/registration.json`，`check` 检查登记是否过期并执行 Vue 类型检查。`build` 自动同步路由、检查类型、构建页面和 JAR，输出 `target/*.zip` 与同名 `.sha256`。依赖已缓存时可追加 `--offline`。`verify <宿主.jar> --inspect` 在宿主 JVM 内检查入口、Bean 和控制器映射。去掉 `--inspect` 将启动插件并执行就绪检查。命令不提供登录态，受保护业务须到真实工作区验证。

前端模板在 `src/main.ts` 默认导出 `definePluginApp(...)`。生产构建生成 `frontend/index.js` 和 `frontend/style.css`，在管理端原生挂载。迁移旧工程时请同步更新前端 SDK、页面入口和版本号，再执行 `build`。

`plugin.project.json` 声明页面入口、访问权限、操作标题及 `Controller.方法名`。工具用 JDK Class-File API 读取编译后的 `@RestController`、类级 `@RequestMapping`、方法的 `@GetMapping` 等单路径映射。普通操作要求 `@SystemCheckPermission("plugin:插件标识:操作码")`，每个操作最多接收一个请求对象。权限、页面、路由重复或缺失时停止打包。宿主会再次核对归档，启动时再用 Spring 实际映射检查。

## 设置插件图标

替换 [`src/main/plugin/logo.png`](template/src/main/plugin/logo.png) 即可设置插件图片。推荐 256 × 256 像素的正方形 PNG，支持透明背景，文件最大 1 MiB。无需填写 JSON 字段。使用配套的新版 SDK 构建后，ZIP 根目录应包含 `logo.png`、`whim-plugin.json` 和 `registration.json`。已经发布的包需要提高版本号并更新归档摘要。

安装时，宿主将原图等比缩放到 104 × 104 像素以内，以 PNG 格式保存在本地。已安装卡片和管理弹窗使用该缩略图。缺少图片或图片加载失败时显示插件名称的首字。清单的可选 `icon` 仅指定初次创建后台菜单时的 Lucide 图标名，已有菜单保留管理员的配置。

上架前，将同一张图片放到市场仓库，在对应版本的 `catalog.json` 条目中加入 `"logo": "logos/app-package.png"`。路径相对仓库根目录，最长 180 个字符，不能填写外部网址。用户在下载前即可在市场卡片和安装窗口看到预览图。

## 集成调试

准备独立开发库和 Redis，配置 `MYSQL_DB`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MYSQL_HOST`、`MYSQL_PORT`、`REDIS_HOST`、`REDIS_PORT` 和 `REDIS_DB`。后端会执行 Flyway，上传附件保存在本地。在线启用时默认使用宿主连接池和插件专属表前缀。已有独立库配置可继续使用 `WHIM_PLUGIN_GRANT_DIRECTORY`。

在插件根目录分别打开三个终端，保持以下三个进程运行。Ctrl+C 结束相应进程。若 8089 已占用，在启动宿主和管理端的两个终端中设置相同的 `WHIM_DEV_PORT`，例如在 PowerShell 中执行 `$env:WHIM_DEV_PORT = '23181'`。两者会一起改用该端口。

```sh
node ../whim-kit/whim-plugin.mjs host
node ../whim-kit/whim-plugin.mjs admin
node ../whim-kit/whim-plugin.mjs dev
```

访问 `http://localhost:5173`，登录真实管理端。本地上传自有第三方 ZIP，确认风险、核对权限并启用。开发宿主只为启动时指定摘要加载 `http://127.0.0.1:5174/src/main.ts`，与管理页面共用文档，支持 Vue 热更新。更改路由、权限或 Java 接口后重新打包并重启开发宿主。官方保留标识只能从配置的官方市场安装，可使用 `verify` 离线检查本地构建。

`host --debug-own-code` 将完整开发宿主的 JDWP 调试端口绑定到 `127.0.0.1:5005`。在 IDEA 创建 Remote JVM Debug，连接该地址即可调试插件和宿主。只在自有开发机对已审核的代码使用，禁止在生产和共享环境启用。

## 离线命令的独立库准备和升级

本地命令的授权文件使用 `{"javaGrants":{"完整摘要":{...}}}`。每一项包含 `services`、`database`、`migrationUsername`、`migrationPassword`。`database` 提供 host、port、schema、username、password。运行账号只有本库的 SELECT、INSERT、UPDATE、DELETE。迁移账号另需 CREATE、ALTER、DROP、INDEX、REFERENCES。宿主与工作进程信任对应的 MySQL TLS CA，主机名须与证书一致。不要将授权、口令、生产配置或私钥放入插件项目或 ZIP。

```sh
node ../whim-kit/whim-plugin.mjs verify ../whim-kit/whim-start.jar --grants /private/grants.json --prepare
node ../whim-kit/whim-plugin.mjs verify ../whim-kit/whim-start.jar --grants /private/grants.json --prepare --from /private/old.zip OLD_SHA256
```

以上分别是初装与升级两种独立用法。两者都要求空白候选库。升级时在同一文件内配置新旧两个摘要，暂停开发源库写入。命令重放历史、复制快照、应用新增迁移，保留原库。可在末尾追加成对的操作名与请求 JSON 文件。已准备的开发库复用时去掉 `--prepare` 和 `--from`。在线启用默认使用宿主库的专属表，不需要此步骤。

## 维护者构建开发包

从 Whim 根目录先构建框架、宿主、前端 SDK 与管理端，以下命令生成全新目录。打包前核实开发配置及工件来源，仅在内部交付配套开发环境。开发包不包含用户的 Maven settings、第三方依赖缓存和数据库口令文件。

```sh
mvn -B -ntp -pl whim-framework/whim-plugin-parent,whim-start -am -Dmaven.test.skip=true package
pnpm --dir whim-vue exec vite build --outDir target/production-build
npm --prefix whim-vue/packages/plugin-sdk run build
npm pack ./whim-vue/packages/plugin-sdk --pack-destination whim-vue/packages/plugin-sdk/target
node tools/plugin-dev/create-kit.mjs tools/plugin-dev/target/whim-kit
```
