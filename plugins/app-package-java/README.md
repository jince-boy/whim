# 软件包管理

[安装包](../app-package-4.0.1.zip) 里的 `backend/` 是独立 Spring 业务 JAR，`frontend/` 是 Vue 产物，`database/migration/` 包含两个按顺序执行的迁移。插件标识为 `appPackage`。4.0.1 是本插件的发行版本。构建工具版本和平台协议各自独立。

## 安装与授权

1. 按[在线管理说明](../../docs/插件在线管理.md)更新 Whim，应用宿主迁移至 V17，配置独立站点、可用的文件存储和授权目录。旧的声明版与新版使用相同的菜单路径，替换前先备份数据并停用旧版。本项目使用新独立库，不自动导入旧发行记录、旧授权或附件。
2. 用本地计算的完整 SHA-256 核对 [catalog.json](../catalog.json)，按此摘要命名授权文件。下面的配置使用占位值，需要由部署者替换并保存于仓库外。两个账号均限定在该版本的同一个独立库内。启用和升级都要用空候选库，现有活动版本原库保留。
3. 在「插件管理 → 已安装」上传 ZIP，检查文件摘要、服务权限及迁移脚本，按需确认第三方风险并启用。菜单权限为 `plugin:appPackage:page`，按钮权限后缀为 `add`、`update`、`publish`、`withdraw`、`delete`。通过角色管理按实际职责分配各项权限。部门数据范围和本人范围分别使用记录的部门和创建人。版本码上限按整个平台统一核对。
4. 通过管理后台上传安装文件，检查签名后上架。公开操作只能走匿名网关，不能作为后台按钮授权。授予公开下载意味着信任插件选择本安装所拥有的业务附件。不能向未经审核的插件上传私密文件后再允许其公开分发。

```json
{
  "services": ["plugin.public", "files.upload", "files.download"],
  "database": {
    "host": "packages-db.example.net",
    "port": 3306,
    "schema": "packages401",
    "username": "packages401app",
    "password": "替换为独立业务账号密码"
  },
  "migrationUsername": "packages401ddl",
  "migrationPassword": "替换为独立迁移账号密码"
}
```

## 业务规则

| 平台 | 可选的安装文件 |
| --- | --- |
| Android | APK |
| iOS | IPA |
| 鸿蒙 | APP、HAP |
| Windows | EXE、MSI、MSIX、MSIXBUNDLE、APPX、APPXBUNDLE、ZIP |

- 新建草稿时上传单个非空文件，最多 20 MiB。版本码为 1 至 2147483647 的整数，必须高于同平台现有版本及历史上架上限。最低支持版本码为 0 至当前版本码，低于该值的客户端需要强制更新。
- 草稿允许修改名称、最低支持版本码、更新说明和附件。平台与版本码固定。上架后需先下架才可删除。重新上架保留首次上架 UTC 时间。编辑和状态变更均检查修订号。旧标签页不得覆盖新状态。
- 文件由宿主托管。每个附件归属空间至多 100 份，替换或删除发行记录不会自动物理清除旧文件。升级保留原始文件和安装归属，保护回退所需数据。卸载数据所属版本后重装不继承原附件。文件索引和插件业务库分别提交，进程中断时请同时核对版本记录和存储索引，避免重复上传。
- 扩展名用于初步检查平台匹配。管理员仍应检查文件来源、签名以及内容。插件只读取受限文件元数据，不接收宿主存储账号。

## 客户端调用

在管理页点击「更新地址」取得带部署前缀的完整地址。下面展示后端路径。

```text
GET /pluginPublic/query?pluginId=appPackage&operation=checkUpdate&platform=ANDROID&versionCode=0
GET /pluginPublic/download?pluginId=appPackage&operation=download&platform=ANDROID
```

检查接口返回 `data.updateAvailable`、`forceUpdate`、`versionName`、`versionCode`、`minimumVersionCode`、`releaseNotes` 和 `downloadUrl`。以完整查询请求地址为基准解析相对下载路径。下载时重新选择最高上架版本，下架后自动回退。没有发行版本时查询返回无更新，下载返回 404。缺少公开或下载授权时拒绝访问。

## 从源码构建

按[开发工具说明](../../tools/plugin-dev/README.md)安装后端依赖，将 `whim-plugin-sdk-0.5.0-dev.0.tgz` 放入 `frontend/`，在本目录执行以下命令。

```sh
node ../../tools/plugin-dev/whim-plugin.mjs install
node ../../tools/plugin-dev/whim-plugin.mjs build
node ../../tools/plugin-dev/whim-plugin.mjs check
node ../../tools/plugin-dev/whim-plugin.mjs verify ../../whim-start/target/whim-start-0.0.1.jar --grants /private/grants.json --prepare checkUpdate requests/checkUpdate.json download requests/download.json
```

`verify` 在一次性空库上初始化并执行匿名查询。命令行授权须使用 `javaGrants` 外层及本次归档摘要，详见开发工具说明。业务权限验证使用真实后台账号。`requests/page.json` 可用于核对无登录上下文时后台分页被拒绝。

## 验收记录

- 在 Linux 容器的 MySQL 8.4 独立库初始化 4.0.0 后，通过正式迁移器将快照复制到 4.0.1 空候选库。核对了四个平台行及创建时间，并检查到两个新增数据范围索引。非空候选库再次准备被拒绝，原库仍可读取。
- 同一份 4.0.1 ZIP 在 Windows AppContainer 与 Linux 容器分别连接独立 MySQL。两边均完成启动、空库检查更新、下载查询和停机。无登录身份时，后台分页被拒绝。
- 使用 Windows 本机的独立管理端与插件站点，管理员和只读账号已验证权限、上传、编辑、发布、实际下载、下架回退、删除和历史版号限制。4.0.0 带发行记录升级到 4.0.1 后，原附件摘要不变。修复重复操作按钮后重新生成的包与本地目录摘要一致。不同构建的记录见[本地验收记录](../../docs/插件本地联调验收.md)。
