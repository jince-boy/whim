# 软件包管理插件

[安装包](../app-package-1.1.0.zip)包含原生页面描述和服务端版本规则。插件复用 Whim 的菜单、标签页、主题、公共表格和表单弹窗。运行此版本需要支持 `whim.table.v1` 的 Whim 前后端。

从 1.0.0 升级时，可以先上传 1.1.0，然后停用旧版本并给新版本勾选授权。两版使用相同的插件标识、操作码和数据结构，原有版本记录、附件及角色操作授权继续使用。

1. 在一级菜单「插件市场」安装软件包管理，或在「已安装」标签页上传 ZIP，打开详情。
2. 勾选「保存插件自己的业务数据」。需要上传 APK、IPA 等安装文件时勾选附件权限，需要供客户端查询和下载时勾选公开分发权限。点击「启用插件」。
3. 点击「打开插件」或通过「系统管理 → 软件包管理」进入。普通账号由管理员在角色管理中勾选软件包页面和所需的新增、编辑、上架、下架、删除操作。已有会话刷新菜单后可看到新入口。
4. 选择鸿蒙、iOS、安卓或 Windows，新增草稿并填写版本码、最低支持版本码和更新说明。选择安装文件或 HTTP/HTTPS 商店链接。上架后，客户端获取该平台版本码最高的已上架版本。下架当前版后会回到上一条仍在架的版本。

通过浏览器打开插件的「客户端更新地址」可复制当前部署的地址。安卓示例（路径以实际 API 前缀为准）：

- `GET /pluginPublic/query?pluginId=appPackage&operation=checkUpdate&platform=ANDROID&versionCode=1`
- `GET /pluginPublic/download?pluginId=appPackage&operation=download&platform=ANDROID`

附件下载通过宿主分发。使用外链时下载接口返回 302。客户端版本低于最低支持版本码时，更新结果中的 `forceUpdate` 为真。停用插件会关闭后台和公开接口，保留版本记录和附件；重新启用时重新选择授权。

开发环境需要 Python 3.11 或更高版本，并带 sqlite3 的 `serialize`、`deserialize` 和 `setlimit`。Windows 默认使用 `py -3`，Linux 使用 `python3`，可以通过 `WHIM_PLUGIN_PYTHON` 指定可执行文件的绝对路径。部署镜像包含 Python。每个插件的版本记录数据库上限为 2 MiB，附件单独存放在 `whim.plugin.directory`，单次上传上限为 200 MiB。备份和多实例部署需同时覆盖 MySQL 及共享的插件附件目录。

改动插件后更新 `whim-plugin.json` 中的版本，并执行 `python package.py` 生成对应 ZIP。

发布到插件市场时，将版本化 ZIP 和 [catalog.json](../catalog.json) 放在市场仓库默认分支的根目录。清单里的 `pluginId`、`name`、`version` 与包内清单一致，`file` 填写 ZIP 文件名，`sha256` 填写该文件的 SHA-256 十六进制摘要。将 ZIP 和对应的清单变更一起提交，管理员刷新「插件市场」即可看到新版本。市场仓库地址在宿主的 `application.yml` 中通过 `whim.plugin.market-repository` 配置。
