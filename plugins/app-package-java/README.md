# 软件包管理

[安装包](../app-package-4.0.3.zip) 内含独立 Spring 业务 JAR、Vue 原生页面 `frontend/index.js`、样式 `frontend/style.css` 和两个历史迁移脚本。插件标识为 `appPackage`，发行版本为 4.0.3。

## 安装与授权

**安装与升级**　`appPackage` 是官方保留标识，只能从市场安装。升级前备份业务表和附件。V25 会核对历年已发布版本的精确摘要。官方 4.0.1 仍使用 HTML 入口，需升级到 Vue 版本。若重新打包的同名插件被标为本地，须先核实数据归属，不能用官方包直接覆盖。不要为切换来源删除业务数据。

1. 按[在线管理说明](../../docs/插件在线管理.md)更新 Whim，完成宿主迁移，配置文件存储及宿主 MySQL 的迁移权限。旧声明版与新版使用相同菜单路径，替换前先备份数据并停用旧版。不会自动导入旧声明版的发行记录或附件。
2. 核对 [catalog.json](../catalog.json) 和 ZIP 的完整 SHA-256。默认在 Whim 库创建带同一专属前缀的 `app_release`、`release_platform` 两张表，无需另建库、改 ZIP 或编写授权文件。
3. 在插件市场选择官方版本进行安装，核对文件摘要、服务权限及迁移脚本后启用。菜单权限为 `plugin:appPackage:page`，按钮权限后缀为 `add`、`update`、`publish`、`withdraw`、`delete`。通过角色管理按实际职责分配各项权限。部门数据范围和本人范围分别使用记录的部门和创建人。版本码上限按整个平台统一核对。
4. 通过管理后台上传安装文件，检查签名后上架。公开操作只能走匿名网关，不能作为后台按钮授权。授予公开下载意味着信任插件选择本安装所拥有的业务附件。不能向未经审核的插件上传私密文件后再允许其公开分发。

## 业务规则

| 平台 | 可选的安装文件 |
| --- | --- |
| Android | APK |
| iOS | IPA |
| 鸿蒙 | APP、HAP |
| Windows | EXE、MSI、MSIX、MSIXBUNDLE、APPX、APPXBUNDLE、ZIP |

- 新建草稿时上传单个非空文件，最多 20 MiB。版本码为 1 至 2147483647 的整数，必须高于同平台现有版本及历史上架上限。最低支持版本码为 0 至当前版本码，低于该值的客户端需要强制更新。
- 草稿允许修改名称、最低支持版本码、更新说明和附件。平台与版本码固定。上架后需先下架才可删除。重新上架保留首次上架 UTC 时间。编辑和状态变更均检查修订号。旧标签页不得覆盖新状态。
- 文件由宿主托管。每个附件归属空间至多 100 份，替换或删除发行记录不会自动物理清除旧文件。升级保留原始文件和安装归属，保护回退所需数据。卸载时默认保留同库业务表和附件，重装启用时自动接回。选择永久删除会一并删除该组业务附件。文件索引和插件业务库分别提交，进程中断时请同时核对版本记录和存储索引，避免重复上传。
- 扩展名用于初步检查平台匹配。管理员仍应检查文件来源、签名以及内容。插件只读取受限文件元数据，不接收宿主存储账号。

## 客户端调用

在管理页点击「更新地址」取得带部署前缀的完整地址。下面展示后端路径。

```text
GET /pluginPublic/query?pluginId=appPackage&operation=checkUpdate&platform=ANDROID&versionCode=0
GET /pluginPublic/download?pluginId=appPackage&operation=download&platform=ANDROID
```

检查接口返回 `data.updateAvailable`、`forceUpdate`、`versionName`、`versionCode`、`minimumVersionCode`、`releaseNotes` 和 `downloadUrl`。以完整查询请求地址为基准解析相对下载路径。下载时重新选择最高上架版本，下架后自动回退。没有发行版本时查询返回无更新，下载返回 404。缺少公开或下载授权时拒绝访问。

## 从源码构建

按[开发工具说明](../../tools/plugin-dev/README.md)安装后端依赖，将 `whim-plugin-sdk-0.7.0-dev.0.tgz` 放入 `frontend/`，在本目录执行以下命令。

```sh
node ../../tools/plugin-dev/whim-plugin.mjs install
node ../../tools/plugin-dev/whim-plugin.mjs build
node ../../tools/plugin-dev/whim-plugin.mjs check
```

本地 `target/app-package-4.0.3.zip` 仅用于开发验证。发布内容有变动时须升版，并更新官方清单，不要覆盖已发布归档。下面的命令仅用于额外的离线验证。

```sh
node ../../tools/plugin-dev/whim-plugin.mjs verify ../../whim-start/target/whim-start-0.0.1.jar --grants /private/grants.json --prepare checkUpdate requests/checkUpdate.json download requests/download.json
```

`verify` 在一次性空库上初始化并执行匿名查询。命令行授权须使用 `javaGrants` 外层及本次归档摘要，详见开发工具说明。业务权限验证使用真实后台账号。`requests/page.json` 可用于核对无登录上下文时后台分页被拒绝。

## 旧版运行环境验收记录

- 4.0.3 兼容 MySQL 8.0.12 的表级运行账号。在临时库接回 4.0.2 的表，上传 Windows 草稿，保留卸载并重装后核对原记录和附件。永久删除后重新启用，列表为空。

- 4.0.2 在临时后台用真实登录会话加载，浏览器验证了新增版本、客户端更新地址、Esc 关闭和切换页面后重开。遮罩覆盖侧栏、顶栏和页脚。

- 在 Linux 容器的 MySQL 8.4 独立库初始化 4.0.0 后，通过正式迁移器将快照复制到 4.0.1 空候选库。核对了四个平台行及创建时间，并检查到两个新增数据范围索引。非空候选库再次准备被拒绝，原库仍可读取。
- 同一份 4.0.1 ZIP 在 Windows AppContainer 与 Linux 容器分别连接独立 MySQL。两边均完成启动、空库检查更新、下载查询和停机。无登录身份时，后台分页被拒绝。
- 使用 Windows 本机的独立管理端与插件站点，管理员和只读账号已验证权限、上传、编辑、发布、实际下载、下架回退、删除和历史版号限制。4.0.0 带发行记录升级到 4.0.1 后，原附件摘要不变。修复重复操作按钮后重新生成的包与本地目录摘要一致。不同构建的记录见[本地验收记录](../../docs/插件本地联调验收.md)。
