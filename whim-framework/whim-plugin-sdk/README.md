# Whim 插件开发 SDK

插件项目使用 JDK 25，通过 Maven 以 `provided` 方式引用 SDK。运行器提供同一份公共类型，插件自己的业务依赖随插件发布。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-plugin-sdk</artifactId>
    <version>0.1.0</version>
    <scope>provided</scope>
</dependency>
```

## 插件清单

在插件包根目录放置 UTF-8 编码的 `whim-plugin.json`。校验规范随 SDK 打包在 `META-INF/whim/plugin-manifest-v1.schema.json`。安装器和发布工具应先拒绝含重复键的 JSON，再按清单版本校验。包内路径还须结合实际归档校验。清单版本、插件发布版本、平台 API 版本各自独立，本版 SDK 对应平台 API 1。

```json
{
  "manifestVersion": 1,
  "pluginId": "asset",
  "name": "资产管理",
  "version": "1.0.0",
  "supportedApiVersions": [1],
  "backendEntry": "com.example.asset.AssetPlugin",
  "frontendEntry": "ui/page.json",
  "operations": {
    "getHolderSummary": { "title": "查看领用人", "showInMenu": true }
  },
  "capabilities": {
    "employee.summary.read": { "required": false, "reason": "在资产卡片上显示领用人的姓名" }
  }
}
```

- `operations` 定义角色可以执行的插件操作，宿主按插件 ID 和本地操作码共同标识。菜单沿用对应操作的角色授权。
- `capabilities` 定义本次安装需要管理员逐项批准的宿主能力。示例中的姓名展示是可选功能，管理员可以拒绝，资产卡片仍可显示其他业务信息。必需项缺少批准时，宿主应阻止启用。
- 纯页面插件填写 `frontendEntry` 即可。后端入口为实现 `WhimPlugin` 并提供公开无参构造器的类。携带数据库迁移时增加 `"migrationDirectory": "db/migration"`。读取清单发生在执行插件代码和迁移之前。

## 本地安装包

发布单个 ZIP，清单直接位于归档根目录。配置了 Java 入口时，将编译后的入口类按完整包名放在 `classes/` 下。例如，`com.example.asset.AssetPlugin` 对应 `classes/com/example/asset/AssetPlugin.class`。前端入口按清单中的相对路径放置，迁移脚本放在 `db/migration/`。

本地安装器接受最多 64 MiB 的 ZIP，最多 4096 个条目，展开总量最多 256 MiB，清单最多 256 KiB。文件名使用 UTF-8 和正斜杠，建议使用标准 ZIP 的存储或 Deflate 压缩。安装成功后插件处于未启用状态，能力申请保存在该版本的清单中。再次上传同一标识、同一版本的原包会返回原安装记录；重新打包后字节发生变化需要使用新版本号。

## 插件运行

### 当前宿主可执行的声明式插件

清单声明 `"runtime": "sqlite-v1"` 和原生页面入口，例如 `"frontendEntry": "ui/page.json"`。页面按 [whim.table.v1 规范](src/main/resources/META-INF/whim/plugin-page-v1.schema.json) 描述列表、筛选、字段、确认操作和详情。宿主使用自己的 Vue 组件渲染，按钮只绑定本插件清单中的操作码。列表操作应对应唯一的 `showInMenu` 入口。启用时宿主校验页面格式及操作引用，每次调用时服务端检查角色和能力授权。

`runtime/program.json` 定义私有表及参数化查询、写入和校验。每次调用只提供该插件的 SQLite 数据库快照。原生页面使用宿主预定义控件，ZIP 中无需打包 Vue、JavaScript 或全局样式。

已安装的历史 HTML 页面需要升级到带 JSON 入口的版本。升级时沿用插件 ID、菜单操作码和数据结构，停用旧版本后再启用新版本。

`plugin.storage` 是该运行方式必需的授权。`plugin.files` 允许操作携带私有附件，`plugin.public` 允许匿名调用清单对应的公开只读操作。管理员可以在运行中撤回可选项。具体的参数约束、版本事务和页面通信可见 [软件包插件源码](../../plugins/app-package/)。

### Java SDK 生命周期契约

运行器在启用时调用 `WhimPlugin.start(registry)`。在其中按清单操作码注册业务处理方法，例如查询单个领用人摘要。

```java
registry.registerOperation("getHolderSummary", Long.class, EmployeeSummaryVO.class,
        (context, employeeId) -> {
            if (!context.isCapabilityGranted(PluginCapability.EMPLOYEE_SUMMARY_READ)) {
                return null;
            }
            return context.getEmployeeSummariesByIds(List.of(employeeId)).stream()
                    .findFirst().orElse(null);
        });
```

插件页面可依据可选授权隐藏姓名栏。插件也可以在业务处理方法内通过 `context.isCapabilityGranted(PluginCapability.EMPLOYEE_SUMMARY_READ)` 判断是否展示可选信息。即便刚刚查询到已批准，实际调用仍可能因管理员撤权而被拒绝。调用上下文绑定到本次操作，插件应在回调内使用。

宿主应在每次查询时核验插件状态、插件获准的能力、操作者的权限和记录可见范围。员工摘要仅含 `id` 和 `displayName`。可以批量传入 ID，返回结果按输入首次出现的顺序去重，不可见或不存在的记录均省略。插件可以通过 `PluginCallException.getErrorCode()` 区分插件未获能力授权、操作者无权访问、插件停用和 API 版本不兼容。停用时运行器先关闭入口、等待在途调用收尾，再调用 `WhimPlugin.stop()` 释放资源。

本模块交付 Java 接口和清单格式。身份验证、实时鉴权、角色绑定、隔离执行和迁移由宿主或运行器实现。
