# 独立插件示例：组织目录

这个目录可以整体复制到一个空仓库。插件只使用发布形态的 Maven/npm SDK，不直接引用 Whim 源码、不需要改宿主路由，也不使用模拟数据。它通过宿主自己的组织服务取到当前操作人有权看的部门树，再用宿主的 `DataTable` 展示。分页是对已授权树的客户端分页，不是部门服务的数据库分页。

## 依赖和构建

- 后端使用 Java 25，依赖 `com.whim:whim-plugin-sdk:0.1.0`，作用域为 `provided`。宿主仓库维护者可先在宿主根目录将这个 SDK 安装进本地 Maven 仓库：`mvn -pl whim-framework/whim-plugin-sdk -am install -DskipTests`。对外发布后，作者只需配置提供该坐标的制品仓库。
- 前端使用 Node.js 26，依赖 `@whim/plugin-sdk@0.1.0`。未发布到 npm 时，可在宿主的 `whim-vue/packages/plugin-sdk` 目录运行 `npm pack`，再在示例的 `frontend` 目录用 `npm install --no-save --package-lock=false <SDK tgz 的绝对路径>`，避免把本机路径写进示例源码。
- 在示例的 `backend` 运行 `mvn package`，在 `frontend` 运行 `npm install`（已用本地 tgz 安装时跳过）和 `npm run build`，然后在示例根目录运行 `python package.py`（Python 3.8+）。输出在 `dist/`，包括终端显示的 ZIP SHA-256。

打包保留类文件和 JS 的原始字节。若插件自带后端库，可将仅供插件使用的运行依赖复制到 `backend/target/dependency`，它们会进入 `lib/`；不能把宿主 SDK、Spring 或宿主提供的类型另打包一份来替换宿主版本。前端的宿主共享依赖不进入插件包，其他依赖随入口打包。当前入口只支持一个不超过 256 KiB 的自包含 JS 文件，额外静态资源应内联或由插件自己管理，不要放入未被加载的分包。

## 在独立验证环境安装

1. 构建并启动包含这两套 SDK 宿主集成的 Whim，使用独立的测试数据库。核对构建出来的包，不要把陌生包的摘要加入信任列表。
2. 在该环境的宿主配置中，将刚打出的 ZIP 摘要加到 `whim.plugin.trusted-package-digests` 列表，重新启动宿主使配置生效。列表为空时，原生 Java/JS 包默认不能启用。可信插件 Java 在 Whim 进程内运行，页面 JS 和后台同源；这不是用于隔离陌生代码的沙箱。
3. 在插件管理上传这份 ZIP，启用并批准「组织读取」，给测试角色授予插件的页面操作以及系统的部门列表权限 `system:dept:list`。另设受限部门范围，用普通账号验证只出现有权查看的部门。再用无页面操作权限、无部门列表权限的账号分别检查拒绝行为。
4. 用已构建的同一宿主完成安装，不重新编译宿主；在后台切换主题，确认组织目录沿用宿主布局和主题。用另一批准的不同版本更新后，重新打开该插件页，确认页面版本变化且无关标签不重建。另启用已有 `appPackage` 验证声明式插件路径保持可用。

这一版 Java 用 Spring 注入和类型化操作注册，通过已有插件调用接口执行，不会注册任意 Spring MVC 路由，也不接受原生插件的数据迁移目录。浏览器在停用前已执行的脚本不能被宿主撤回；切换到新版本时需重新加载该插件页面。
