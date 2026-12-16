# Java 开发

## 入口与依赖

复制 [示例后端](../../../plugins/examples/organization-directory/backend/) 的 POM。SDK、MyBatis-Plus、Spring 和 Jakarta Validation 使用 provided，运行依赖由平台的隔离进程提供。入口实现 `WhimPlugin`，通过 `@Import` 注册本插件的服务，通过构造器注入。可直接参考 [软件包入口](../../../plugins/app-package/backend/src/main/java/com/whim/plugins/apppackage/AppPackagePlugin.java)。

一次预检或调用创建一个独立进程和 Spring 容器。加载清单中的 Mapper 和入口后调用 `start`。所有清单操作都要注册且不能重复，注册结束后操作表冻结。正常完成后调用 `stop` 并释放容器。强制终止可能跳过清理，跨调用状态请保存在业务表内。

| 注册方式 | 适用范围 |
| --- | --- |
| `registerOperation` | 指定请求类、响应类并校验返回类型 |
| `registerQuery` | 查询、分页和泛型结果 |
| `registerCommand` | 无响应正文的业务写入 |

输入使用单一 DTO。更新的目标 ID、修订号和可改字段放在同一个对象，新增不接收主键或审计字段。处理器调用前执行 Jakarta Validation，未知字段被拒绝。公开 GET 查询参数会按注册类型绑定。返回独立的 VO，不把实体、附件键或内部授权信息直接输出到公开接口。

## 宿主能力

| 授权 | 调用与限制 |
| --- | --- |
| `organization.read` | 注入 `OrganizationService`，通过现有系统权限及部门范围读取组织树 |
| `employee.summary.read` | 注入 `EmployeeService`，批量读取可见员工的 ID 和显示名 |
| `plugin.storage` | 使用 [已审批的 Mapper](storage.md)，没有数据库连接、账号或自行执行迁移的接口 |
| `plugin.files` | 给后台操作声明 `acceptFile`，用 `getUploadName()`、`getUploadKey()` 关联本次文件 |
| `plugin.public` | 在清单和宿主策略中同时声明 `public` 为 `query` 或 `download`，走独立的公开只读路由 |

`PluginCallContext` 仅在本次操作线程有效。公开操作的用户 ID 为空，无法调用员工或组织服务。普通调用由宿主从服务器登录信息解析权限和归属。插件不得接受客户端传入的账号、角色、部门范围或附件路径作为授权依据。
