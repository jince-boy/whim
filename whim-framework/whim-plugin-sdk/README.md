# Whim 插件后端 SDK

在 Whim 仓库根目录执行 `node whim create <名称>`，重新加载 IDEA Maven 项目，插件与 SDK 即可从同一份源码编译。详见[插件开发指南](../../tools/plugin-dev/README.md)。

[plugins/pom.xml](../../plugins/pom.xml) 同时负责聚合本地工程和提供编译、打包配置。插件入口、公共服务接口、模型和客户端都在当前 SDK 模块中。开发者编写 Controller、Service、Mapper、实体和业务逻辑。新包通过[管理后台](../../docs/插件在线管理.md)安装。

新建工程、生成注册表和调试见[独立开发工具](../../tools/plugin-dev/README.md)。公开操作单独登记，调用时无登录身份，不能注入宿主账号调用系统服务。

第三方插件由作者直接交付 ZIP，用户通过本地安装使用，详见[插件交付方式](../../tools/plugin-dev/README.md#命令清单)。将 PNG 图片放在 `src/main/plugin/logo.png`，构建时自动放到 ZIP 根目录。推荐 256 × 256 像素，最大 1 MiB。模板见[设置插件图标](../../tools/plugin-dev/README.md#设置插件图标)。

## 插件生命周期

入口使用 `@WhimPluginApplication`。需要回调时注册实现 [PluginLifecycle](src/main/java/com/whim/plugin/sdk/PluginLifecycle.java) 的 Spring Bean。首次启用调用 `onInstall`，切换版本调用 `onUpgrade(previousVersion)`，每次启动调用 `onEnable`。关闭时按逆序调用 `onDisable`。卸载运行中的插件前调用 `onUninstall`，已停用版本不会为此重新执行。业务表和附件由宿主按卸载选择统一保留或清理。回调应允许重试。

插件可通过构造器注入下列实例级服务。

- [PluginResourceRegistry](src/main/java/com/whim/plugin/sdk/PluginResourceRegistry.java) 的 `register` 接受插件独占的 `AutoCloseable`。新建执行器、客户端或订阅后立即登记。停止时按登记逆序释放，再执行停用回调和 Spring 销毁。已由 Spring 管理销毁的 Bean 无需重复登记。不要登记宿主连接池或共享客户端。
- [PluginDeadline](src/main/java/com/whim/plugin/sdk/PluginDeadline.java) 的 `check()` 用于长循环、分批写入或调用外部服务前的超时检查。超时异常应向外传播，外部请求仍需单独设置连接和读取超时。检查只对当前插件业务请求生效，后台任务须自行管理取消和退出。

离线预检同样会构造 Bean。请把业务写入和启动后台任务放进生命周期回调，构造器和初始化代码不能依赖在线连接。声明兼容范围见[版本兼容](../../tools/plugin-dev/README.md#版本兼容)。

## 配置、任务与插件间调用

按[扩展声明](../../tools/plugin-dev/README.md#配置与后台能力)填写清单。配置读取使用 `PluginSettings.get`，只存普通业务选项。任务 Bean 实现 `PluginJob`，服务提供者实现 `PluginEndpoint`，事件订阅者实现 `PluginEventHandler`。Bean 名称须与清单一致。注入 `PluginBridge` 后通过 `request` 请求专用服务，通过 `publish` 在事务提交后异步投递事件。

调用者与提供方都需要对应授权。任务、订阅和专用服务不会继承当前登录用户的身份。服务调用参与当前事务，事件在本机投递，不保证重试或持久送达。部署顺序由依赖关系决定。

## 怎样使用 whim-system

查询部门时，插件直接注入 [OrganizationService](src/main/java/com/whim/plugin/sdk/service/OrganizationService.java)，调用 `organization.getDepartments(null, 0)`。相同的写法适用于员工、字典和后续公开的业务服务。

```text
插件 Controller 或 Service
    → 注入公共接口，调用普通 Java 方法
    → SDK 根据接口方法上的授权码编码请求
    → 运行器核对当前 ZIP 摘要、授权码和原登录身份
    → 宿主调用真实 Spring Bean，执行人员权限和数据范围校验
    → 仅将契约指定的返回字段送回插件
```

例如，字典服务由 [DictionaryService](src/main/java/com/whim/plugin/sdk/service/DictionaryService.java) 声明，由 [PluginSystemService](../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/host/PluginSystemService.java) 调用系统字典服务。插件查询与系统共用 `getDictDataByType` 的缓存，只返回字典值和标签。部门和员工沿用宿主已有的权限适配。插件无须引入 `whim-system` 实现包，也拿不到 `IService` 的通用写方法、系统数据源或其他系统 Bean。

### 怎样再开放一个业务服务

1. 在 [SDK 服务目录](src/main/java/com/whim/plugin/sdk/service) 声明接口，在同模块的模型目录定义必要的 DTO 和 VO。为每个开放方法添加 `@HostOperation` 和唯一能力码。参数和返回值使用明确的类型，避免实体、泛型通配符、任意类名和延迟对象。
2. 在 SDK 的 [HostOperation.imports](src/main/resources/META-INF/spring/com.whim.plugin.sdk.HostOperation.imports) 登记一次接口全名。新增同一接口的方法只需要声明新的授权码。重新构建宿主和使用新接口的插件。
3. 在插件模块的 [runtime/host](../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/host) 中提供唯一的 Spring 实现，通过业务服务代理查询并裁剪返回字段。宿主侧校验每次操作的真实权限、数据范围和资源归属，涉及写入时由所属服务管理事务。
4. 管理员按[在线授权规则](../../docs/插件在线管理.md)确认当前包声明的能力。插件使用构造器注入接口。未授权时宿主拒绝请求。服务接口不接受任意 Bean 名、类名、反射表达式或 SQL。

[服务目录](src/main/java/com/whim/plugin/sdk/HostServiceCatalog.java)、[插件客户端](src/main/java/com/whim/plugin/sdk/runtime/PluginHostClients.java)和[宿主分派](../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/host/PluginHostServices.java)共用同一份契约。运行器不需要逐个判断部门、字典等业务类型。宿主业务写入需由公开的服务接口负责事务、幂等和审计。

## 插件如何复用框架模块

[SDK 的 pom.xml](pom.xml) 直接声明插件可复用的框架依赖，版本由[根 POM](../../pom.xml) 的 `dependencyManagement` 统一管理。[插件管理模块](../../whim-modules/whim-plugin/pom.xml) 依赖 SDK，[插件工程](../../plugins/pom.xml) 以 `provided` 方式使用 SDK，由宿主提供运行时依赖。

**新增框架模块时**，在[框架父 POM](../pom.xml) 中注册模块，并在根 POM 中管理版本。需要让插件使用该模块时，再将依赖加入 SDK 的 `<dependencies>`。系统业务模块和宿主私有配置留在宿主侧。修改后在仓库根目录执行一次构建即可。

```sh
mvn clean package
```

**新增自动配置时**，可在该框架模块的 `META-INF/spring/com.whim.plugin.sdk.config.PluginAutoConfiguration.imports` 中声明适合插件上下文的配置类，例如 [Excel](../whim-excel/src/main/resources/META-INF/spring/com.whim.plugin.sdk.config.PluginAutoConfiguration.imports)。统一由 [PluginAutoConfiguration](src/main/java/com/whim/plugin/sdk/config/PluginAutoConfiguration.java) 装配。普通工具和类型随 JAR 即可使用。连接和密钥必须单独授权，不能因为依赖可见就自动连接宿主资源。

下表列出常用框架能力的接入方式。完整依赖以 SDK 的 POM 为准。

| 能力 | 插件内可用方式 | 宿主保留的边界 |
| --- | --- | --- |
| Core | 复用工具、异常和 `AuthenticationContext` | 登录身份来自原请求，每次调用结束即解绑 |
| JSON | 复用 `JacksonConfig`、日期及数字规则、`JsonUtils` | 协议编解码与业务序列化分开 |
| Web | `@RestController`、请求对象绑定、校验和 `Result` | 复用宿主 Web 端口，接口支持范围见[运行器](../../docs/内置插件运行器.md) |
| 日志 | 插件内容器装配操作日志切面及本地事件 | 宿主审计独立执行，插件日志不会自动写入系统日志表 |
| MyBatis-Plus | 获准业务表权限后使用 `@MapperScan`、`IService`、分页、乐观锁、逻辑删除、审计与数据权限 | 共用连接池，前缀用于区分归属，代码须只操作自己的表 |
| Sa-Token | 使用项目注解 `@SystemCheckLogin`、`@SystemCheckPermission`、`@SystemCheckRole` 和 `@SystemCheckSafe` | 宿主先按 `plugin:<插件标识>:<操作码>` 验权，只传本操作的身份和角色范围，令牌留在宿主 |
| 验证器 | 可使用模块公开类型，系统账号二次认证通过 `session.safe` 核验 | 系统 TOTP 密钥、绑定和恢复码由宿主管理，不在插件自动装配密钥存储 |
| Excel | 直接注入 `ExcelService` 进行本地处理 | 与宿主共享堆和文件权限，限制文件大小与并发量 |
| Redis | `PluginResources` 提供当前用户、当前版本的限时文本缓存 | 不共享 Redisson 客户端、系统缓存或系统锁 |
| SSE | `PluginResources.notifyCurrentUser` 向当前用户发出 `plugin.message` 文本事件 | 工作区按当前摘要显示文本，不能选择其他收件人或广播 |

### 当前宿主服务授权

| 服务 | 授权码 | 附加校验 |
| --- | --- | --- |
| `OrganizationService.getDepartments` | `organization.read` | `system:dept:list` 和部门范围 |
| `EmployeeService.getEmployeeSummariesByIds` | `employee.summary.read` | `system:user:list`，当前数据范围内每批最多 200 个账号 |
| `DictionaryService.getDictionaryOptions` | `dictionary.read` | 已登录，按系统可见字典类型查询 |
| `PluginResources.getCache / updateCache / deleteCache` | `cache.read / cache.write / cache.delete` | 当前摘要与用户隔离，写入最多 4096 字符，有效期 1 至 3600 秒 |
| `PluginResources.notifyCurrentUser` | `notification.send` | 当前用户，最多 1000 字符 |
| `@SystemCheckSafe` | `session.safe` | 宿主核验指定服务的二次认证状态 |

## 独立工程和版本

使用 JDK 25 和仓库内的[插件父工程](../../plugins/pom.xml)。Maven 依赖版本与平台 API 版本分别管理。

- [工程 POM 模板](../../tools/plugin-dev/template/pom.xml.tpl)继承插件父项目，使用 `provided` 范围的 `whim-plugin-sdk` 和 Lombok。仓库内运行 `node whim build <名称>` 会构建前端并按[组装规则](../../tools/plugin-dev/assembly.xml)生成插件 ZIP。
- 入口使用 `@WhimPluginApplication`。涉及数据库时声明 `@MapperScan`，迁移放在 `src/main/plugin/database/migration`。部署时由受信的迁移步骤执行，开发命令不会自动执行第三方 SQL。
- 公共依赖由运行器提供。插件私有运行依赖进入 `backend/lib/`，不打入宿主业务实现。业务表使用宿主数据源和分配给本插件的表前缀，启用前核对迁移和数据库授权。
