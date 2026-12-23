# Whim 插件后端 SDK

一个插件工程使用一份 [Maven 父项目](../whim-plugin-parent/pom.xml)。父项目提供框架、公共服务接口、编译参数和 ZIP 打包配置。开发者编写 Controller、Service、Mapper、实体和业务逻辑。完整工程见[设备领用](../../plugins/examples/device-loan/README.md)。新包通过[管理后台](../../docs/插件在线管理.md)安装，原声明包参见[旧协议](docs/legacy.md)。

新建工程、生成注册表和调试见[独立开发工具](../../tools/plugin-dev/README.md)。[软件包管理](../../plugins/app-package-java/README.md)展示真实附件、匿名更新查询、插件业务表事务及数据范围。公开操作单独登记，调用时无登录身份，不能注入宿主账号调用系统服务。

将 PNG 图片放在 `src/main/plugin/logo.png`，构建时自动放到 ZIP 根目录。推荐 256 × 256 像素，最大 1 MiB。模板和上架说明见[设置插件图标](../../tools/plugin-dev/README.md#设置插件图标)。

## 插件生命周期

入口使用 `@WhimPluginApplication`。需要回调时注册实现 [PluginLifecycle](src/main/java/com/whim/plugin/sdk/PluginLifecycle.java) 的 Spring Bean。首次启用调用 `onInstall`，切换版本调用 `onUpgrade(previousVersion)`，每次启动调用 `onEnable`。关闭时按逆序调用 `onDisable`。卸载运行中的插件前调用 `onUninstall`，已停用版本不会为此重新执行。业务表和附件由宿主按卸载选择统一保留或清理。回调应允许重试。

## 怎样使用 whim-system

给设备选择所属部门时，插件直接注入 [OrganizationService](../whim-plugin-contract/src/main/java/com/whim/plugin/sdk/service/OrganizationService.java)，调用 `organization.getDepartments(null, 0)`。相同的写法适用于员工、字典和后续公开的业务服务。参阅[实际控制器](../../plugins/examples/device-loan/src/main/java/example/whim/device/controller/DeviceController.java)。

```text
插件 Controller 或 Service
    → 注入公共接口，调用普通 Java 方法
    → SDK 根据接口方法上的授权码编码请求
    → 运行器核对当前 ZIP 摘要、授权码和原登录身份
    → 宿主调用真实 Spring Bean，执行人员权限和数据范围校验
    → 仅将契约指定的返回字段送回插件
```

例如，字典服务由 [DictionaryService](../whim-plugin-contract/src/main/java/com/whim/plugin/sdk/service/DictionaryService.java) 声明，直接在 [whim-system](../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/PluginDictionaryService.java) 中实现。它调用现有 `ISysDictDataService.getDictDataByType`，只返回字典值和标签。部门和员工沿用宿主已有的权限适配。插件无须引入 `whim-system` 实现包，也拿不到 `IService` 的通用写方法、系统数据源或其他系统 Bean。

### 怎样再开放一个业务服务

1. 在 [whim-plugin-contract](../whim-plugin-contract/pom.xml) 或已随两端发布的公共契约 JAR 中声明普通接口和必要的 DTO、VO。为每个开放方法添加 `@HostOperation` 和唯一能力码。参数和返回值使用明确的类型，避免实体、泛型通配符、任意类名和延迟对象。
2. 在契约包的 [HostOperation.imports](../whim-plugin-contract/src/main/resources/META-INF/spring/com.whim.plugin.sdk.HostOperation.imports) 登记一次接口全名。新增同一接口的方法只需要声明新的授权码。重新发布对应的公共依赖和宿主。
3. 在所属业务模块提供唯一的 Spring 实现。可直接由已有业务服务实现公共接口，也可以用适配类做字段裁剪。宿主侧校验每次操作的真实权限、数据范围和资源归属，涉及写入时由所属服务管理事务。
4. 管理员按[在线授权规则](../../docs/插件在线管理.md)确认当前包声明的能力。插件使用构造器注入接口。未授权时宿主拒绝请求。服务接口不接受任意 Bean 名、类名、反射表达式或 SQL。

[服务目录](../whim-plugin-contract/src/main/java/com/whim/plugin/sdk/HostServiceCatalog.java)、[插件客户端](src/main/java/com/whim/plugin/sdk/runtime/PluginHostClients.java)和[宿主分派](../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/PluginHostServices.java)共用同一份契约。运行器不需要逐个判断部门、字典等业务类型。系统服务与插件库之间没有共享事务，系统写入必须另行设计幂等、审计和补偿。

## 怎样复用整个 framework

[框架模块声明](../pom.xml) 是依赖清单来源。[转换规则](../runtime.xsl) 读取直接子模块的 Maven 坐标，默认导出普通 JAR，忽略聚合 POM 和标记 `<whim.framework.export>false</whim.framework.export>` 的内部模块。SDK 和运行器共用[生成的依赖集合](../whim-framework-runtime/pom.xml)。不要手工编辑该文件。禁止把系统业务模块或宿主私有配置放到公共框架中。

**新增模块时**，先在框架中注册模块。在仓库根目录执行以下命令。第一条命令在 Maven 解析完整依赖图前更新生成文件，Docker 构建已包含这一步。若直接运行完整构建时才发现模块变动，构建会更新文件并提示重新执行，防止发布缺少新模块的 SDK。把生成结果与新模块一同提交。

```sh
mvn -N -f whim-framework/pom.xml initialize
mvn -pl whim-framework/whim-plugin-parent,whim-start -am -Dmaven.test.skip=true clean install
```

**新增自动配置时**，可在该框架模块的 `META-INF/spring/com.whim.plugin.sdk.config.PluginAutoConfiguration.imports` 中声明适合插件上下文的配置类，例如 [Excel](../whim-excel/src/main/resources/META-INF/spring/com.whim.plugin.sdk.config.PluginAutoConfiguration.imports)。统一由 [PluginAutoConfiguration](src/main/java/com/whim/plugin/sdk/config/PluginAutoConfiguration.java) 装配。普通工具和类型随 JAR 即可使用。连接和密钥必须单独授权，不能因为依赖可见就自动连接宿主资源。

下表记录当前框架模块的接入方式。构建时以实际模块声明为准。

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
| 文件 | `PluginResources.getAttachment` 读取当前用户在本版本上传的个人附件 | 通过活动安装记录核验归属，最大 512 KiB |
| SSE | `PluginResources.notifyCurrentUser` 向当前用户发出 `plugin.message` 文本事件 | 工作区按当前摘要显示文本，不能选择其他收件人或广播 |

### 当前宿主服务授权

| 服务 | 授权码 | 附加校验 |
| --- | --- | --- |
| `OrganizationService.getDepartments` | `organization.read` | `system:dept:list` 和部门范围 |
| `EmployeeService.getEmployeeSummariesByIds` | `employee.summary.read` | `system:user:list`，当前数据范围内每批最多 200 个账号 |
| `DictionaryService.getDictionaryOptions` | `dictionary.read` | 已登录，按系统可见字典类型查询 |
| `PluginResources.getCache / updateCache / deleteCache` | `cache.read / cache.write / cache.delete` | 当前摘要与用户隔离，写入最多 4096 字符，有效期 1 至 3600 秒 |
| `PluginResources.getAttachment` | `attachment.read` | 当前用户、活动安装版本、个人附件 |
| `PluginResources.notifyCurrentUser` | `notification.send` | 当前用户，最多 1000 字符 |
| `@SystemCheckSafe` | `session.safe` | 宿主核验指定服务的二次认证状态 |

## 独立工程和版本

使用 JDK 25 和配套 Maven 父项目 `com.whim:whim-plugin-parent:0.5.0-SNAPSHOT`。这是开发中的 Maven 依赖版本，不代表平台 API 版本。当前交付到本机 Maven 仓库，未向外部分发。跨机器开发需要安装同一组依赖或使用组织的 Maven 仓库。

- 参考[独立 POM](../../plugins/examples/device-loan/pom.xml)。父项目引入 `provided` 范围的 `whim-plugin-sdk` 和 Lombok，配置注解处理、Java 版本与[组装规则](../whim-plugin-contract/src/main/resources/assemblies/whim-plugin.xml)。业务工程启用 `maven-assembly-plugin` 后，`mvn package` 同时生成普通业务 JAR 和插件 ZIP。
- 入口使用 `@WhimPluginApplication`。涉及数据库时声明 `@MapperScan`，迁移放在 `src/main/plugin/database/migration`。部署时由受信的迁移步骤执行，开发命令不会自动执行第三方 SQL。
- 公共依赖由运行器提供。插件私有运行依赖进入 `backend/lib/`，不打入宿主业务实现。使用单独的数据库、缓存或外部资源前，先核对当前部署授权。
- 已有声明式工程使用[独立旧编译器](legacy/pom.xml)，不随新 SDK 或运行器一起加载。旧安装协议的说明见[归档文档](docs/legacy.md)。
