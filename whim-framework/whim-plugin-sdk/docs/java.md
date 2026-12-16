# Java 开发接口与 API 4 宿主动作

## Java 工程

独立 Maven 工程依赖 `com.whim:whim-plugin-sdk:0.4.0`。按[示例 POM](../../../plugins/app-package/backend/pom.xml)绑定 `PluginCompiler` 到 `process-classes`，传入实现 `WhimPlugin` 的公开无参入口类、输出路径和项目版本。编译器在开发机实例化入口，调用 `start` 注册操作。

| 注册方法 | 生成的入口 |
| --- | --- |
| `registerOperation` | 后台查询，返回 `PluginResult` 的子类 |
| `registerCommand` | 后台变更，由宿主返回本次写入结果 |
| `registerQuery` | 须独立批准的公开查询 |
| `registerDownload` | 公开附件下载，宿主复核本次查询的附件归属 |

请求类型继承 `PluginRequest`，使用 `text`、`integer`、`range`、`option` 等方法声明输入及限制。构造方法引用如 `ReleaseActionDTO::new` 用于生成字段引用。操作方法接收 `PluginCallContext` 和请求模型。所有 Java 方法在开发时运行，字段引用没有用户请求值。

```java
PluginStatement current = new ReleaseMapper(context).getClientVersion(client.platform);
PluginCondition available = client.versionCode.lessThan(current.column("version_code"));
PluginCondition forced = client.versionCode.lessThan(current.column("minimum_version_code"));
return new ClientUpdateVO(current, available, forced);
```

普通 Java 分支在构建时就会确定。涉及用户输入或查询结果的判断用 `when`、`require` 或响应条件表达。宿主在每次调用中绑定真实数据。`acceptFile`、`requireUpload`、`requireDownload` 声明额外的授权条件。构建期的 Mapper 只通过 `query` 和 `change` 生成[固定模板](storage.md)，不会持有数据源。

API 3 处理器不能直接作为 API 4 运行入口使用。API 4 保留 Java 注册和业务分层，宿主没有加载插件类、执行回调或注入数据库连接的接口。

## 宿主动作

宿主只执行下表中的动作。不能注册自定义 Java 类、Spring Bean、动态表达式、SQL 执行器或 Vue 组件。每个动作对应清单中的一个操作码。除页面外，动作名称必须同时作为能力码登记在 `capabilities`，并填写 `required` 和 `reason`。

| 动作 | 参数与边界 |
| --- | --- |
| `page` | 普通表单的工作区菜单，不能作为业务动作调用。带 `view` 的存储操作可单独作为列表菜单。 |
| `files.upload` | 使用上传入口提交单个文件。返回 `fileKey` 与 `fileName`。每安装版本最多 100 个有效附件，每个最多 20 MiB。 |
| `files.download` | 下载入口仅接收 `input.fileKey`。私有附件限同一个安装记录、同一上传账号。超级管理员也受此限制。 |
| `network.get.<名称>` | 对应能力中必须有 `url`。逐地址审批固定 HTTPS GET，公网 IPv4、默认端口、固定路径。禁止客户端参数、请求头、凭据、代理和跳转。仅返回最多 256 KiB 的 JSON，调用超时设置为 8 秒。 |
| `organization.read` | 可选 `name` 文本和 `status` 整数，遵循部门列表权限和数据范围。 |
| `employee.summary.read` | 必填 `ids`，最多 100 个账号。只返回可见的账号 ID 和姓名。 |
| `plugin.storage` | 仅限[经宿主审核](storage.md)的参数化模板。业务上传额外需要 `files.upload`，匿名查询必须有 `plugin.public`，公开下载还需 `files.download`。 |

## 表单与调用

`fields` 按小驼峰字段名声明 `title`、`type`、`required`。类型支持 `text`、`integer`、`boolean` 和 `ids`。输入最多 32 KiB，文本最多 4096 字符，整数可按十进制字符串传输。未声明字段拒绝接收。下载的 `fileKey` 由宿主固定提供。整数可设置 `min`、`max` 和默认值 `initial`，文本可设置 `maxLength` 和选项 `options`。存储操作可使用 `acceptFile` 接收附件，并用 `extensions` 按选项限制文件扩展名。`optionalFile` 允许保留原文件，不上传时使用普通调用入口，仍需上传授权。

后台通过 `GET /system/plugin/workspace` 获取动作和版本摘要。提交 `pluginId`、`operation`、`revision` 和 `input` 到 `POST /system/plugin/invoke`。上传使用 `POST /system/plugin/upload` 的 `command` JSON 分段与 `file` 文件分段。私有下载使用 `POST /system/plugin/download`，成功后返回二进制附件。

后台业务请求由宿主前端生成。仅能力审批和当前角色的精确操作权限同时满足时才能执行。公开请求仅能访问显式发布的只读数据，绝不借用系统账号权限。
