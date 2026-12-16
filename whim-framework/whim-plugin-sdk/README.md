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
- 纯页面插件填写 `frontendEntry` 即可。后端入口实现 `WhimPlugin`，可通过构造器接收宿主 SDK 服务。声明的迁移目录不代表宿主会执行 Java 插件迁移；当前不支持该能力。运行器在装配插件前读取并校验清单。

## 本地安装包

发布单个 ZIP，清单直接位于归档根目录。配置了 Java 入口时，将编译后的入口类按完整包名放在 `classes/` 下。例如，`com.example.asset.AssetPlugin` 对应 `classes/com/example/asset/AssetPlugin.class`。前端入口按清单中的相对路径放置，迁移脚本放在 `db/migration/`。

本地安装器接受最多 64 MiB 的 ZIP，最多 4096 个条目，展开总量最多 256 MiB，清单最多 256 KiB。文件名使用 UTF-8 和正斜杠，建议使用标准 ZIP 的存储或 Deflate 压缩。安装成功后插件处于未启用状态，能力申请保存在该版本的清单中。再次上传同一标识、同一版本的原包会返回原安装记录；重新打包后字节发生变化需要使用新版本号。

## 插件运行

### 当前宿主可执行的声明式插件

清单声明 `"runtime": "sqlite-v1"` 和原生页面入口，例如 `"frontendEntry": "ui/page.json"`。页面按 [whim.table.v1 规范](src/main/resources/META-INF/whim/plugin-page-v1.schema.json) 描述列表、筛选、字段、确认操作和详情。宿主使用自己的 Vue 组件渲染，按钮只绑定本插件清单中的操作码。列表操作应对应唯一的 `showInMenu` 入口。启用时宿主校验页面格式及操作引用，每次调用时服务端检查角色和能力授权。

`runtime/program.json` 定义私有表及参数化查询、写入和校验。每次调用只提供该插件的 SQLite 数据库快照。原生页面使用宿主预定义控件，ZIP 中无需打包 Vue、JavaScript 或全局样式。

已安装的历史 HTML 页面需要升级到带 JSON 入口的版本。升级时沿用插件 ID、菜单操作码和数据结构，停用旧版本后再启用新版本。

`plugin.storage` 是该运行方式必需的授权。`plugin.files` 允许操作携带私有附件，`plugin.public` 允许匿名调用清单对应的公开只读操作。管理员可以在运行中撤回可选项。具体的参数约束、版本事务和页面通信可见 [软件包插件源码](../../plugins/app-package/)。

### 可信 Java 插件（首个宿主集成）

在独立 Maven 项目中以 `provided` 引用 `com.whim:whim-plugin-sdk:0.1.0`，使用 JDK 25。清单的 `backendEntry` 指向实现 `WhimPlugin` 的类，字节码放入 `classes/`，插件专用依赖放入 `lib/*.jar`。不在包内重复分发 SDK、Spring 或宿主类。同名依赖按宿主优先解析，目前不保证可覆盖宿主依赖版本。

入口由一个没有宿主父容器的 Spring 上下文装配。可通过构造器注入 `WhimOrganizationService`，也可通过本次调用的 `context.getOrganizationService()` 获取。声明 `organization.read` 并获批准后，查询还需要操作者拥有 `system:dept:list`，结果沿用宿主数据权限。该接口返回可见的部门树，不公开数据库实体和联系人信息。通过 `@Import` 可以组装插件自身的 Spring 服务，入口使用 `start(registry)` 注册所有清单操作；当前不自动挂载任意 `@RestController`。

默认不执行任何原生 Java 或 JavaScript 包。仅在独立测试环境或部署者确认信任完整归档后，将其 SHA-256 放入应用属性 `whim.plugin.trusted-package-digests`：

```yaml
whim:
  plugin:
    trusted-package-digests:
      - "<经过审核的 ZIP 的完整 SHA-256>"
```

运行器在启用、页面读取和调用时复核摘要；已加载到浏览器的原生代码不会因服务端撤权被远程卸载。独立容器和类加载器不是安全沙箱，不能将未审核的市场包加入白名单。当前不支持 Java 包自带宿主迁移、文件或公开匿名接口；仅后端插件暂由超级管理员调用，不生成页面菜单。

首版在启用预检及每次 Java 操作时分别创建并关闭插件容器，`start` 应仅注册操作和准备本次调用需要的资源，`stop` 应能清理未完全启动的状态，不应依赖跨调用驻留、后台线程或启动阶段的用户数据权限。已有声明式 SQLite 运行方式不受影响。
