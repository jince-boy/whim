# 设备领用插件

本目录包含独立 Maven 和 Vue 工程。Java 依赖由 [Whim 插件父项目](../../../whim-framework/whim-plugin-parent/pom.xml) 提供，前端依赖通过 npm 安装。准备好两个 SDK 后可将整个工程复制到独立仓库。

## 构建

先按[后端 SDK 说明](../../../whim-framework/whim-plugin-sdk/README.md)安装包含前端组装规则的最新开发版依赖，再按[前端 SDK 说明](../../../whim-vue/packages/plugin-sdk/README.md)把 `whim-plugin-sdk-0.7.0-dev.0.tgz` 放在 `frontend/` 下。使用 JDK 25 和 Node 26，在本目录执行以下命令。

```sh
cd frontend
npm ci --ignore-scripts
npm run package
```

`npm run package` 先执行 Vue 类型检查和 Vite 构建，然后从上级 Maven 工程生成 `target/device-loan-0.1.1.zip`。包内包含入口清单、[页面及操作注册表](src/main/plugin/registration.json)、业务 JAR、`frontend/index.js`、`frontend/style.css` 和[业务表迁移](src/main/plugin/database/migration/V1__device_loan.sql)。在线启用由 Whim 自动分配专属表前缀和迁移历史，禁止用宿主账号手工执行插件 SQL。单独执行 Maven 只会收集已有的 `frontend/dist`。替换同版本开发包后，先用 `npm install ./whim-plugin-sdk-0.7.0-dev.0.tgz --ignore-scripts` 更新锁文件。

## 页面与请求

[设备台账](frontend/src/views/devices/index.vue) 按授权展示分页、可领用数量、[新增表单](frontend/src/views/devices/form.vue)和领用确认。部门树从插件后端的 `OrganizationService` 获取。[页面逻辑](frontend/src/views/devices/hooks/useDevice.ts) 使用 `useDataTable`、`TableAction` 和 `useFormDialog`。[请求函数](frontend/src/views/devices/hooks/api.ts) 调用注册表中的五个操作。按[在线管理部署说明](../../../docs/插件在线管理.md) 完成部署后，在已安装插件页面上传 ZIP 并启用。Vue 页面直接在后台文档中运行，只有信任该包时才授予 `plugin.frontend`。

## 业务与权限

[DevicePlugin](src/main/java/example/whim/device/DevicePlugin.java) 声明入口及 Mapper 目录。[DeviceController](src/main/java/example/whim/device/controller/DeviceController.java) 直接注入系统部门接口和插件自己的设备服务。[DeviceService](src/main/java/example/whim/device/service/DeviceService.java) 使用真实的 MyBatis-Plus、事务和操作级数据权限。

| 操作 | 业务行为 | 宿主当前用户的操作权限 |
| --- | --- | --- |
| `available` | 在插件的只读事务中查询可借数量 | `plugin:deviceLoan:available` |
| `departments` | 查询宿主可见部门。另需服务授权 `organization.read` 与用户权限 `system:dept:list` | `plugin:deviceLoan:departments` |
| `add` | 校验归属后登记设备。资产编号在未删除记录内唯一 | `plugin:deviceLoan:add` |
| `page` | 按角色对应的数据范围分页，返回设备业务字段 | `plugin:deviceLoan:page` |
| `borrow` | 以条件更新占用设备，并在同一事务中写入领用流水。发生冲突或流水失败时回滚 | `plugin:deviceLoan:borrow` |

在线安装无需准备额外数据库或授权文件。仅使用离线命令模式时，先准备独立 MySQL 库和专用账号，执行本插件迁移，并按[运行器配置](../../../docs/内置插件运行器.md)授权当前 ZIP 的 SHA-256 摘要。在命令模式下，可通过下面的命令核对独立库。`WHIM_BACKEND_JAR` 指向包含运行器的后端发布包，`WHIM_PLUGIN_GRANTS` 指向保存在插件包外的本地授权文件。

```powershell
$zip = 'target/device-loan-0.1.1.zip'
$digest = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash
& "$env:JAVA_HOME/bin/java.exe" -jar $env:WHIM_BACKEND_JAR --plugin-runner $zip $digest --grants $env:WHIM_PLUGIN_GRANTS available requests/available.json
```

命令行没有 Whim 登录会话，只适用于本地运行。`available` 可读取库内总数，`page`、`departments`、`add` 和 `borrow` 使用项目权限注解，需要宿主真实登录身份。线上管理网关对所有操作都执行权限校验。从本地安装入口上传可信 ZIP，启用时勾选原生页面、插件业务表和读取组织部门权限，按提示确认风险。
