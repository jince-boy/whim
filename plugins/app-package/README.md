# 软件包管理 3.0.0

插件标识 `appPackage`，使用平台 API 4 和 SDK 0.4.0。用 IDEA 打开 [backend/pom.xml](backend/pom.xml) 查看 Java 工程，在 [frontend](frontend/) 中开发 Vue 页面。开发时由两个工程生成声明，宿主只接收[安装包](../app-package-3.0.0.zip)内的 `whim-plugin.json`。

## 从源码看一次上架

1. [AppPackagePlugin.java](backend/src/main/java/com/whim/plugins/apppackage/AppPackagePlugin.java) 实现 `WhimPlugin`。`start` 用 `registerCommand("publish", ReleaseActionDTO::new, releases::publishRelease)` 绑定操作码、请求模型和业务方法。
2. [ReleaseActionDTO.java](backend/src/main/java/com/whim/plugins/apppackage/model/dto/ReleaseActionDTO.java) 声明主键和修订号。[ReleaseService.java](backend/src/main/java/com/whim/plugins/apppackage/service/ReleaseService.java) 的 `publishRelease` 要求下载授权和本次安装的有效附件，决定何时推进发布上限、何时保留首次发布时间。
3. [ReleaseMapper.java](backend/src/main/java/com/whim/plugins/apppackage/mapper/ReleaseMapper.java) 和 [PlatformMapper.java](backend/src/main/java/com/whim/plugins/apppackage/mapper/PlatformMapper.java) 用固定模板和参数引用描述数据访问。真实请求到达后，宿主校验安装权限、角色、数据范围及版本并执行事务。
4. [index.vue](frontend/src/views/releases/index.vue) 用 `PluginAction` 绑定上架按钮。[hooks/api.ts](frontend/src/views/releases/hooks/api.ts) 保存操作码和状态值。按钮只在草稿和已下架记录上出现。实际变更仍需通过后端校验。

| 想改的功能 | 对应源码 |
| --- | --- |
| 平台与附件扩展名 | [PlatformDTO.java](backend/src/main/java/com/whim/plugins/apppackage/model/dto/PlatformDTO.java) |
| 列表、筛选和统计 | [页面](frontend/src/views/releases/index.vue)、[概览](frontend/src/views/releases/components/ReleaseOverview.vue)、[查询条件](backend/src/main/java/com/whim/plugins/apppackage/model/dto/ReleaseQueryDTO.java)、[返回值](backend/src/main/java/com/whim/plugins/apppackage/model/vo/ReleasePageVO.java) |
| 草稿字段、附件和版本号 | [表单](frontend/src/views/releases/form.vue)、[新增请求](backend/src/main/java/com/whim/plugins/apppackage/model/dto/ReleaseAddDTO.java)、[修改请求](backend/src/main/java/com/whim/plugins/apppackage/model/dto/ReleaseUpdateDTO.java)、[业务方法](backend/src/main/java/com/whim/plugins/apppackage/service/ReleaseService.java) |
| 强制更新和下载地址 | [ReleaseService.checkUpdate](backend/src/main/java/com/whim/plugins/apppackage/service/ReleaseService.java)、[ClientUpdateVO.java](backend/src/main/java/com/whim/plugins/apppackage/model/vo/ClientUpdateVO.java) |
| 插件身份、能力及表字段申请 | [工程清单](whim-plugin.json) |

## 构建

在仓库根目录使用 JDK 25、Maven 和 Node.js 22.12+。首次构建或更新 SDK 后执行以下命令。

```powershell
mvn -pl whim-framework/whim-plugin-contract -am clean install -DskipTests
mvn -f whim-framework/whim-plugin-sdk/legacy/pom.xml clean install -DskipTests
Set-Location plugins/app-package/frontend
npm ci --ignore-scripts
npm run package
```

日常在 `frontend` 运行 `npm run package` 即可重建 Java 和 Vue 并打包。单独开发后端可在 `backend` 执行 `mvn clean package`，前端执行 `npm run build`。前端 SDK 通过本仓库的本地依赖安装，修改 SDK 后需重新执行 `npm ci --ignore-scripts`。

| 构建输出 | 用途 |
| --- | --- |
| `backend/target/whim-operations.json` | 由 Java 入口、请求模型和业务方法生成的操作定义 |
| `frontend/dist/whim-page.json` | Vue 组件生成的分组、列、表单与按钮定义 |
| `dist/whim-plugin.json` | 打包工具合并两份定义与工程清单后生成的完整运行声明，供核对 |
| `dist/app-package-3.0.0.zip` | 唯一需要交给管理员安装的文件 |

构建会在开发机执行工程的 Java 和 Vue 代码，只构建可信源码。安装包不含 JAR、JS 或页面脚本。修改功能后同步递增清单、Maven 工程和 npm 工程版本，再审核新归档的范围与摘要。

## 安装与授权

1. 按[部署说明](../../whim-framework/whim-plugin-sdk/docs/package.md)更新前后端。宿主管理隔离子进程，无需单独部署运行器。确保附件存储为私有，下载统一经过宿主。
2. 在插件管理中上传 `app-package-3.0.0.zip`。核对来源和 SHA-256，再选择权限并启用。仓库中的[本地目录](../catalog.json)和宿主的 `whim.plugin.database-digests` 已登记此包。包摘要为 `945abb3b16ebdd5e86e85258210954597022fc4726d736629fb9331a2a19753b`。
3. 为普通账号分配页面权限 `plugin:appPackage:page` 及所需按钮权限。按钮权限后缀为 `add`、`update`、`publish`、`withdraw`、`delete`。操作仍受对应角色的数据范围限制。

| 管理员授权 | 允许的操作 |
| --- | --- |
| `plugin.storage`（必需） | 查看平台列表和详情、下架。只允许审核过的业务表、字段和固定模板。 |
| `files.upload` | 新增或编辑草稿、替换文件和删除记录。每次安装最多 100 个有效附件，单个非空文件不超过 20 MiB。 |
| `files.download` | 上架本次安装上传的业务附件。无需公开分发时可只上架。 |
| `plugin.public` | 与下载授权同时具备时，允许匿名查询更新并下载当前发行版。关闭任一授权后，原地址也会拒绝新的请求。 |

## 发布流程

选择平台，新增版本并上传对应文件。安卓（ANDROID）支持 APK，鸿蒙（HARMONY）支持 APP 和 HAP，iOS（IOS）支持 IPA，Windows（WINDOWS）支持 EXE、MSI、MSIX、MSIXBUNDLE、APPX、APPXBUNDLE 和 ZIP。文件扩展名只用于校验平台匹配，发布者仍需核验安装文件的来源、内容和签名。

- 版本码为 1 至 2147483647 的整数，须高于同平台现有版本和历史发布上限。最低支持版本码不能超过版本码。编辑草稿时平台和版本码固定，可以保留原附件。
- 仅草稿可编辑。已上架版本先下架才能删除。重新上架保留首次发布时间（UTC）。删除不会降低历史发布上限。修改时以记录的 `revision` 做并发校验，发生冲突后重新加载。
- 当前发行版取同平台已上架、未删除、附件属于本次安装的最高版本。下架后自动回退到仍可分发的版本。没有可用版本时查询返回无更新，下载返回 404。

## 客户端

管理页面的“更新地址”可复制包含网关前缀的地址。直接访问后端时，使用以下 GET 请求。

- 检查更新用 `/pluginPublic/query?pluginId=appPackage&operation=checkUpdate&platform=ANDROID&versionCode=1`。
- 下载当前发行版用 `/pluginPublic/download?pluginId=appPackage&operation=download&platform=ANDROID`。

客户端版本码可从 0 开始。低于当前版本码时 `data.updateAvailable` 为真，低于最低支持版本码时 `data.forceUpdate` 也为真。有更新时，使用完整的检查更新请求 URL 作为基准解析 `data.downloadUrl` 相对路径。下载直接返回附件，无外链跳转。未授权返回 403。

## 升级与历史数据

保留旧数据库和附件备份。V15 停用旧插件并清除旧授权，3.0.0 复用 V14 的发行记录和发布上限。历史记录按原状态计数，旧附件与外链不参与当前发行版计算。卸载后重装也会生成新的安装记录，不能继续分发先前安装的文件。

- 旧草稿在编辑时重新选择并上传文件，然后上架。
- 已发布版本需用更高版本码新建草稿，上传核验过的安装包并上架。核实客户端检查和下载后，将旧记录下架。

### V14 之前的旧快照

V14 不解析旧版二进制快照。停用旧插件并备份 `plugin_workspace` 中 `plugin_id='appPackage'` 的原始 `database_image` 和对应附件目录。由旧环境把完整 `releases` 表导出为 UTF-8 JSON 数组，包含已删除记录。管理页面列表省略附件键，不能作为导入文件。

每行保留 `id, platform, versionName, versionCode, minimumVersionCode, releaseNotes, fileKey, fileName, downloadUrl, status, revision, publishTime, deleted`。无值字段用 null。超出 JavaScript 安全整数范围的主键使用十进制字符串。下列命令仅生成待审核的 SQL 文件，末尾两个参数由管理员指定为历史记录的创建账号和所属部门，部门可省略。

```text
node migration/import-releases.mjs releases.json import.sql 创建人ID 部门ID
```

工具拒绝重复版本、非法附件、无效版本范围或覆盖已有输出。确认目标发行表为空、权限归属正确，核对各平台数量、最高发布版本和原附件路径后，在维护窗口用迁移账号执行，出错时停止并回滚。该工具只恢复记录及发布上限，不会为旧附件生成本次安装的授权。原始快照不自动删除。
