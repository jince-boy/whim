# 软件包管理 2.0.0

插件标识 `appPackage`。后端使用 Java SDK 0.3.0 和 MyBatis-Plus，前端使用 Vue SDK 0.3.0，运行协议为 API 3。

| 代码位置 | 职责 |
| --- | --- |
| [清单](whim-plugin.json) | 菜单、操作、能力、Mapper 及申请访问的表和字段 |
| [后端服务](backend/src/main/java/com/whim/plugins/apppackage/service/) | 草稿、发布、版本上限、下载及升级决策 |
| [Vue 页面](frontend/src/views/releases/) | 平台切换、汇总、筛选分页和版本表单 |
| [迁移工具](migration/import-releases.mjs) | 离线审核旧发行数据并生成导入 SQL，不连接数据库 |

## 使用

按 [部署说明](../../whim-framework/whim-plugin-sdk/docs/package.md) 准备执行镜像及 SDK。数据库操作由宿主审核后通过现有数据源执行。编译后端后在 `frontend` 运行 `npm run build` 和 `npm run package`，安装 `dist/app-package-2.0.0.zip`。带 `-source` 的包仅供阅读源码。

必需授权为 `plugin.storage`。选择 `plugin.files` 后可上传和分发文件，撤销后只对外分发有效外链。选择 `plugin.public` 后开放以下路由，客户端查询与后台权限分开。

- 检查更新使用 `/pluginPublic/query?pluginId=appPackage&operation=checkUpdate&platform=ANDROID&versionCode=1`。
- 获取当前安装包使用 `/pluginPublic/download?pluginId=appPackage&operation=download&platform=ANDROID`。文件直接返回，外链使用 HTTP 302。

四个平台使用 HARMONY、IOS、ANDROID、WINDOWS。已发布版本不能直接编辑，先下架才能删除。修改、上架、下架和删除都带上一次查询的修订号。业务表与平台发布上限在同一事务中更新，删除已发布历史也不会降低上限。

## 从旧版迁移

V14 不解析旧版二进制快照。停用旧插件并备份 `plugin_workspace` 中 `plugin_id='appPackage'` 的原始 `database_image` 和对应附件目录。由旧环境把完整 `releases` 表导出为 UTF-8 JSON 数组，包含已删除记录。管理页面列表省略附件键，不能作为导入文件。

每行保留 `id, platform, versionName, versionCode, minimumVersionCode, releaseNotes, fileKey, fileName, downloadUrl, status, revision, publishTime, deleted`。无值字段用 null。超出 JavaScript 安全整数范围的主键使用十进制字符串。下列命令仅生成待审核的 SQL 文件，末尾两个参数由管理员指定为历史记录的创建账号和所属部门，部门可省略。

```text
node migration/import-releases.mjs releases.json import.sql 创建人ID 部门ID
```

工具拒绝重复版本、非法附件、无效版本范围或覆盖已有输出。确认目标发行表为空、权限归属正确，核对各平台数量、最高发布版本和原附件路径后，在维护窗口用迁移账号执行，出错时停止并回滚。保留原插件 ID 和附件目录，切换后复核实际下载及版本查询。原始快照不自动删除。
