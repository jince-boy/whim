---
description: 用 @Log 记录业务操作，排除密码、密钥等敏感字段，使用 LoginLogPublisher 发布登录结果，了解请求和响应摘要、异步落库、日志查询与扩展方式。
---

# whim-log

`whim-log` 提供操作日志和登录日志。给控制器方法加上 `@Log`，可以记录谁在什么时候执行了什么操作、用了哪些参数、是否成功以及耗时。认证服务通过 `LoginLogPublisher` 记录登录结果、来源地址和客户端信息。

| 需求 | 入口 |
| --- | --- |
| 给新增、修改、删除、导入或导出接口加日志 | [记录一次操作](#记录一次操作)、[操作类型与结果](#操作类型与结果) |
| 隐藏密码、验证码、密钥，保留批量操作条数 | [请求摘要与字段排除](#请求摘要与字段排除) |
| 查看失败原因，了解导出或异常时会留下什么 | [响应摘要与失败原因](#响应摘要与失败原因) |
| 获取操作人、请求地址、时间和耗时 | [操作事件字段](#操作事件字段) |
| 记录登录成功、密码错误或两步验证失败 | [记录登录结果](#记录登录结果)、[登录事件字段](#登录事件字段) |
| 查找已保存的日志、请求和响应明细 | [日志落库与查询](#日志落库与查询) |
| 新增操作类型、订阅事件、处理其他返回类型 | [扩展日志功能](#扩展日志功能) |

## 引入模块

在使用注解、事件或登录日志发布器的 Maven 模块中引入依赖。项目的 [whim-start](../../../../../whim-start/pom.xml)、[whim-system](../../../../../whim-modules/whim-system/pom.xml) 和 [whim-web](../../../../../whim-framework/whim-web/pom.xml) 已经引入。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-log</artifactId>
</dependency>
```

主应用已装配以下三部分，使用时无需再写 YAML 开关或手动注册切面。

| 模块 | 提供的功能 |
| --- | --- |
| `whim-log` | [LogAutoConfiguration](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/config/LogAutoConfiguration.java) 注册日志切面、登录日志发布器和异步执行器，启用异步方法调用 |
| `whim-web` | [WebConfig](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/config/WebConfig.java) 引入 [WebOperationLogAdvice](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/handler/WebOperationLogAdvice.java)，识别 `Result<T>`，采集正常返回和异常处理后的响应摘要 |
| `whim-system` | [OperLogListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/OperLogListener.java) 和 [LoginLogListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/LoginLogListener.java) 监听事件，补充归属地等信息，并通过对应 Service 保存记录 |

独立使用 `whim-log` 的应用可以订阅事件并自行保存。数据库写入由监听器负责，仅引入框架依赖不会自动创建日志表或写入系统库。

## 记录一次操作

以 [SysUserController.resetUserPassword](../../../../../whim-start/src/main/java/com/whim/controller/system/SysUserController.java) 为例，重置密码时需要记录操作人和目标用户 ID，同时排除新密码。已有接口只需在控制器方法上添加 `@Log`，保留原有的权限校验与业务调用。

```java
import com.whim.log.annotation.Log;
import com.whim.log.enums.LogType;
```

```java
/**
 * 修改指定用户的密码。
 *
 * @param parameter 目标用户 ID 和新密码
 * @return 密码修改结果
 */
@Log(title = "重置用户密码", type = LogType.UPDATE, excludeFields = "password")
@PutMapping("/resetPassword")
@SystemCheckPermission("system:user:resetPassword")
public Result<Void> resetUserPassword(@Valid @RequestBody SysUserPasswordDTO parameter) {
    userService.resetUserPassword(parameter);
    return Result.success("修改密码成功");
}
```

假设本次请求的目标用户 ID 是 `42`。方法成功返回后，在后台的「日志管理 → 操作日志」按模块名称 `重置用户密码` 查询，打开详情可以看到以下内容。

| 日志字段 | 本次记录 |
| --- | --- |
| `title`、`logType` | `重置用户密码`、`1`（修改） |
| `operName` | 发起重置操作的当前登录用户名 |
| `requestMethod`、`requestUrl` | `PUT`、`/system/user/resetPassword` |
| `requestParam` | `{"id":42}`，目标用户 ID 来自请求参数 |
| `status`、`responseParam` | `0`（成功）、`{"code":200,"success":true}` |
| `costTime` | 控制器方法实际执行耗时，单位为毫秒 |

### 注解参数

[@Log](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/annotation/Log.java) 标在方法上。把它加在通过 Spring 代理调用的控制器入口，避免在同一业务的控制器和服务方法上重复标记。

| 属性 | 类型 | 必填 | 用法 |
| --- | --- | --- | --- |
| `title()` | `String` | 是 | 模块名称或具体动作。系统表最多保存 64 个字符，查询使用完整名称 |
| `type()` | `LogType` | 是 | 从下表选择业务操作类型 |
| `excludeFields()` | `String[]` | 否 | 默认 `{}`。指定不写入请求摘要的完整字段名，区分大小写，在各层生效 |

切面从进入被标记的方法时开始工作。请求在过滤器、拦截器或参数绑定阶段已被拒绝，且没有进入该方法时，不会生成这条操作日志。`@Log` 不会授予权限，接口继续按业务要求使用 `@SystemCheckPermission` 等注解。

### 操作类型与结果

[LogType](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/enums/LogType.java) 通过 `getCode()` 返回操作类型编码。`LogType.DICTIONARY_TYPE` 对应 `sys_oper_type`，列表和导出使用这个字典显示名称。

| 枚举 | 编码 | 名称 | 使用场景 |
| --- | --- | --- | --- |
| `LogType.INSERT` | 0 | 新增 | 新增用户、添加存储配置 |
| `LogType.UPDATE` | 1 | 修改 | 修改资料、重置密码、分配角色 |
| `LogType.DELETE` | 2 | 删除 | 删除单条或批量选择的记录 |
| `LogType.EXPORT` | 3 | 导出 | 导出 Excel、下载文件 |
| `LogType.IMPORT` | 4 | 导入 | 从文件批量导入业务记录 |
| `LogType.OTHER` | 5 | 其他 | 退出登录、撤销会话 |
| `LogType.CLEAN` | 6 | 清空 | 清空日志、刷新字典缓存 |

例如，`LogType.UPDATE.getCode()` 返回 `1`。操作类型描述执行的动作，结果另外使用 [LogStatus](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/enums/LogStatus.java)。操作日志和登录日志共用 `LogStatus.DICTIONARY_TYPE` 指向的 `sys_result_status` 字典。

| 枚举 | `getCode()` | 含义 |
| --- | --- | --- |
| `LogStatus.SUCCESS` | 0 | 成功 |
| `LogStatus.FAILURE` | 1 | 失败 |

日志的 `status` 和响应中的 `code` 分开保存。一次成功的修改通常会看到 `logType=1`、`status=0` 和 `code=200`。

## 请求摘要与字段排除

[OperationLogRequestSnapshot](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/aspect/OperationLogRequestSnapshot.java) 读取进入控制器时已经绑定的 Java 参数，在调用业务方法前生成 `requestParam`。因此 DTO 默认值、[字符串去空白](./whim-json.md#字符串空白)和类型转换可能已经生效，业务方法随后修改 DTO 不会改变已生成的摘要。

### 排除敏感字段

**密码、密钥和验证码需要显式排除。** 组件按字段名匹配，默认没有按名称自动过滤的敏感词表。以 [SysUserPasswordDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/user/SysUserPasswordDTO.java) 为例，`password` 虽然有 `@ToString.Exclude`，但日志通过属性读取器获取字段值，仍然需要在 `@Log` 中排除。

```java
@Log(title = "存储配置", type = LogType.INSERT, excludeFields = {"accessKey", "secretKey"})
```

| 现有业务 | `excludeFields` | 排除内容 |
| --- | --- | --- |
| [本人修改密码](../../../../../whim-start/src/main/java/com/whim/controller/system/AuthController.java) | `{"oldPassword", "newPassword"}` | 旧密码和新密码 |
| [开启两步验证](../../../../../whim-start/src/main/java/com/whim/controller/system/AuthController.java) | `{"setupId", "code"}` | 绑定申请标识、验证码 |
| [新增或修改存储配置](../../../../../whim-start/src/main/java/com/whim/controller/system/SysFileController.java) | `{"accessKey", "secretKey"}` | 访问标识和存储密钥 |
| [系统配置](../../../../../whim-start/src/main/java/com/whim/controller/system/SysConfigController.java) | `"configValue"` | 可能包含凭据或长文本的配置值 |
| [通知公告](../../../../../whim-start/src/main/java/com/whim/controller/system/SysNoticeController.java) | `{"content", "contentHtml"}` | 正文和富文本 |
| [插件配置](../../../../../whim-start/src/main/java/com/whim/controller/plugin/InstalledPluginController.java) | `"values"` | 整个配置对象及其子字段 |

- `"password"` 会排除根对象、嵌套对象、Map 和集合元素中所有名为 `password` 的字段。`"Password"`、`"user.password"` 和 `"*Password"` 都不会匹配名为 `password` 的字段。
- 同时支持 Java 参数名和 `@RequestParam`、`@PathVariable`、`@RequestPart` 声明的名称。DTO 属性也可以按 Java 属性名或 `@JsonProperty` 指定的名称排除。
- 排除父字段会跳过整棵子结构。某个字符串中如果装着一段 JSON，组件将它作为普通文本处理，排除该字符串字段才能隐藏内部数据。
- `excludeFields` 只处理请求参数。路径中的实际值仍可能出现在 `requestUrl`，失败消息也会进入响应摘要。不要在 URL、操作标题、错误消息或登录备注中拼接凭据。

### 哪些参数会被记录

| 输入 | 请求摘要的处理方式 |
| --- | --- |
| 单个 DTO 或 Map | 当过滤后只剩一个对象参数时，直接展示其字段，省略外层参数名 |
| 简单参数或多个参数 | 按参数名称组成 JSON 对象，例如 `@RequestParam Long id` 得到 `{"id":42}` |
| DTO 属性 | 读取有 getter 的可写属性或有对应字段的只读属性。没有对应字段和 setter 的纯校验方法会跳过 |
| Jackson 注解 | 跳过生效的 `@JsonIgnore` 和 `@JsonProperty(access = READ_ONLY)` 属性。`WRITE_ONLY` 输入字段仍要显式排除 |
| Map | 保留字符串键，数字和枚举键转换为字符串，其他类型的键跳过 |
| `@RequestHeader`、`@CookieValue` | 跳过这两类方法参数 |
| 文件、流和协议对象 | 跳过 `MultipartFile` 等 `InputStreamSource`、`Part`、Servlet 请求与响应、输入输出流、`Reader`、`Writer`、`Errors` 及字节或字符数组 |
| `null` 值 | 允许记录的字段可以保留为 JSON `null`。没有可记录字段且未发生截断时，`requestParam` 为 Java `null` |

### 批量操作和截断

[分配角色接口](../../../../../whim-start/src/main/java/com/whim/controller/system/SysUserController.java) 接收 [SysUserRoleDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/user/SysUserRoleDTO.java)。假设用户 ID 是 `42`，没有填写 `roleType`，选择了三个角色，请求摘要会包含以下内容。

```json
{
  "id": 42,
  "roleType": null,
  "roleIds": [10, 11, 12],
  "roleIdsCount": 3
}
```

`roleIdsCount` 由组件生成。给有名称的 `Collection` 字段自动追加 `字段名Count`，记录集合实际大小。普通数组同样限制采集条数，但不会自动生成计数字段。排除 `roleIds` 时自动计数也会跳过，单独排除 `roleIdsCount` 则保留列表内容。

| 限制 | 当前行为 |
| --- | --- |
| 每个集合或数组 | 最多采集前 50 项。选择 80 个角色时，`roleIdsCount` 仍为 `80` |
| 单个字符串 | 长度超过 2048 时缩写，末尾带省略号，缩写后总长度不超过 2048 |
| 嵌套深度 | 从方法参数的第 0 层开始，超过第 8 层的值会被省略 |
| 整份摘要 | 按 60 KiB 的预算为字段名、结构和序列化后的值预留空间，预算不足时省略内容 |

发生截断时，最外层会多出 `"$truncated": true`。这表示日志只展示部分内容，无法据此判定用户只提交了展示出来的条目。大整数沿用 [whim-json 的数字规则](./whim-json.md#大整数与金额)。

## 响应摘要与失败原因

[LogAspect](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/aspect/LogAspect.java) 的 `recordOperation(ProceedingJoinPoint joinPoint, Log operation)` 包围原方法调用。正常返回时先标记成功，抛出异常时先标记失败并继续抛出原异常。[WebOperationLogAdvice](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/handler/WebOperationLogAdvice.java) 根据 [Result.isSuccess()](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/model/Result.java) 补充结果，`code` 属于 2xx 时视为成功。

| 方法结果 | 日志状态 | `responseParam` 和 `errorMessage` |
| --- | --- | --- |
| 成功的 `Result<T>` | `SUCCESS` | 仅保存 `code`、`success`，不写入 `data` 或成功消息 |
| 直接返回失败的 `Result<T>` | `FAILURE` | 即使没有抛异常，也会记录 `code`、`success`、`message`，并将消息写入 `errorMessage` |
| 抛出异常，MVC 返回失败的 `Result<T>` | `FAILURE` | 等待异常处理器生成响应，优先使用最终响应中的失败消息 |
| 抛出异常，没有取得失败响应 | `FAILURE` | 响应摘要为空，保留切面提取的失败原因 |
| `void`、文件流或其他未识别的返回类型 | 依据方法是否抛异常 | 默认没有响应摘要。正常返回时不会额外检查 Servlet 响应状态 |

例如，重置密码成功时只记录下面两个字段。

```json
{"code":200,"success":true}
```

如果 [SysUserServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysUserServiceImpl.java) 查询不到目标用户并抛出 `ServiceException`，[全局异常处理器](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/handler/GlobalExceptionHandler.java) 会返回下面这条摘要对应的失败结果。

```json
{"code":500,"message":"用户不存在或无权操作","success":false}
```

失败响应消息为空白时使用 `操作失败`，最长保留 512 个字符。未获得 MVC 失败响应时，切面只保留没有底层原因且消息非空的 `ServiceException`、`AccessDeniedException`、`DataAccessDeniedException` 的消息，其余情况统一记录 `操作失败，未获取到具体原因`。

## 操作事件字段

每次记录操作时，切面通过 `OperLogEvent.builder()` 填充字段，调用 `build()` 得到不可变的 [OperLogEvent](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/event/OperLogEvent.java)。监听器可以直接读取以下 13 个字段。

| 字段 | 类型 | 读取方法 | 内容 |
| --- | --- | --- | --- |
| `title` | `String` | `getTitle()` | `@Log.title` 指定的模块或动作名称 |
| `logType` | `LogType` | `getLogType()` | `@Log.type` 指定的操作类型，入库时取 `getCode()` |
| `methodName` | `String` | `getMethodName()` | 声明方法的完整类名和方法名，例如 `com.whim.controller.system.SysUserController.resetUserPassword` |
| `requestMethod` | `String` | `getRequestMethod()` | HTTP 方法，例如 `PUT` |
| `operName` | `String` | `getOperName()` | 调用前从 `AuthenticationContext.getCurrentUserInfo().getUsername()` 取得的用户名，未登录时可为空 |
| `operIp` | `String` | `getOperIp()` | 通过 `IPUtils.getClientIpAddress(request)` 取得的客户端地址 |
| `requestUrl` | `String` | `getRequestUrl()` | `request.getRequestURI()` 返回的实际请求路径，最多 512 个字符，不含查询字符串 |
| `requestParam` | `String` | `getRequestParam()` | 方法执行前采集的请求摘要，内容为 JSON 文本 |
| `responseParam` | `String` | `getResponseParam()` | 由响应处理器补充的结果摘要，内容为 JSON 文本，可以为空 |
| `status` | `LogStatus` | `getStatus()` | 操作结果枚举，入库时取 `getCode()` |
| `errorMessage` | `String` | `getErrorMessage()` | 操作失败时的公开说明，成功时通常为空 |
| `operTime` | `LocalDateTime` | `getOperTime()` | 进入切面时的本地时间，精确到秒 |
| `costTime` | `long` | `getCostTime()` | `joinPoint.proceed()` 执行耗时，单位毫秒，不包括前置参数采集、异常响应等待和异步写库 |

操作人会在执行方法之前取得，因此退出登录、修改密码导致会话失效后，仍能保留原来的用户名。事件包含的是用户名，**没有操作人 ID、部门、角色或数据库日志 ID**。`operLocation` 由监听器根据 IP 补充，不能直接从事件中获取。

## 记录登录结果

认证服务通过 [LoginLogPublisher](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/publisher/LoginLogPublisher.java) 发布登录结果。它会读取当前请求的 `User-Agent`，生成精确到秒的登录时间，并把调用方提供的用户名、来源地址、结果和备注放进事件。

在使用 `@RequiredArgsConstructor` 的认证服务中注入发布器。系统账号的现有登录逻辑已经在 [AuthServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/AuthServiceImpl.java) 中发布事件，无需在登录控制器重复记录。

```java
import com.whim.core.utils.IPUtils;
import com.whim.core.utils.SpringUtils;
import com.whim.log.enums.LogStatus;
import com.whim.log.publisher.LoginLogPublisher;
```

```java
private final LoginLogPublisher loginLogPublisher;
```

| 方法 | 返回类型 | 适用场景 |
| --- | --- | --- |
| `publishLoginLog(String username, String clientAddress, LogStatus status, String remark)` | `void` | 记录认证结果，最后一个用户 ID 参数默认为 `null` |
| `publishLoginLog(String username, String clientAddress, LogStatus status, String remark, Long credentialFailureUserId)` | `void` | 已知账号的密码或第二因素错误，需要同时累计该账号的失败提醒次数 |

### 登录成功

`loginName` 使用本次认证的用户名。`address` 应与认证过程中使用的客户端地址一致，在请求线程取得。需要事务提交后才确认成功时，参考 `AuthServiceImpl.completeLogin`。

```java
String address = IPUtils.getClientIpAddress();
SpringUtils.runAfterCommit(() ->
        loginLogPublisher.publishLoginLog(loginName, address, LogStatus.SUCCESS, "登录成功"));
```

[SpringUtils.runAfterCommit](./whim-core.md#springutils-spring-上下文) 必须在活动事务中注册，事务回滚不会执行回调。没有事务的认证方式，在最终确认成功后直接调用四参数方法。仍需两步验证、首次改密或绑定验证器时，先完成后续认证，再记录登录成功。

### 登录失败

根据实际失败原因选择一个分支，避免对同一次失败重复发布。以下示例中的 `userId` 为服务端已确认的账号 ID。

```java
// 账号不存在，没有可接收失败提醒的用户。
loginLogPublisher.publishLoginLog(loginName, address, LogStatus.FAILURE, "用户名不存在");
```

```java
// 已确认账号且密码校验失败，累计该账号的失败提醒次数。
loginLogPublisher.publishLoginLog(loginName, address, LogStatus.FAILURE, "密码错误", userId);
```

| 认证结果 | `status` | `credentialFailureUserId` |
| --- | --- | --- |
| 完成登录 | `SUCCESS` | `null` |
| 验证码错误、账号不存在、账号停用或其他非凭据错误 | `FAILURE` | `null` |
| 已知账号的密码错误或第二因素校验失败 | `FAILURE` | 对应账号 ID |

**第五个参数用于失败提醒。** [LoginLogListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/LoginLogListener.java) 只要读取到非空 ID 就会进入提醒逻辑。它按账号跨 IP 累计，10 分钟内的前 4 次使用可用额度，之后再失败时尝试发送「账号多次登录失败」系统消息。同一账号的提醒有 10 分钟冷却。日志写入和提醒分别处理，写入失败后仍可能收到提醒。

## 登录事件字段

[LoginLogEvent](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/event/LoginLogEvent.java) 包含以下 7 个字段。通常由发布器创建。六参数构造器按下表前六项的顺序传值，七参数构造器额外接收 `credentialFailureUserId`。

| 字段 | 类型 | 读取方法 | 内容 |
| --- | --- | --- | --- |
| `username` | `String` | `getUsername()` | 本次认证的用户名，系统表最多 32 个字符 |
| `ipAddress` | `String` | `getIpAddress()` | 认证时使用的来源地址 |
| `userAgent` | `String` | `getUserAgent()` | 请求中的原始 `User-Agent`，缺失时可为空 |
| `loginTime` | `LocalDateTime` | `getLoginTime()` | 发布登录结果时记录的本地时间 |
| `status` | `LogStatus` | `getStatus()` | 登录成功或失败，入库时取 `getCode()` |
| `remark` | `String` | `getRemark()` | 结果说明，例如 `登录成功`、`密码错误`。系统表最多 255 个字符 |
| `credentialFailureUserId` | `Long` | `getCredentialFailureUserId()` | 需要累计凭据错误提醒的用户 ID，仅用于通知处理 |

原始 `userAgent` 和 `credentialFailureUserId` 不写入 `sys_login_log`。监听器通过 [ServletUtils.parseClientAgent](./whim-core.md#servletutils-servlet-请求) 提取 `browser`、`os`、`deviceType`，分别最多保留 128、128、64 个字符，并通过 [IPUtils](./whim-core.md#iputils-客户端-ip) 补充 `loginLocation`。

## 日志落库与查询

### 事件如何保存

`whim-log` 在请求线程中采集信息，通过 Spring 的 `ApplicationEventPublisher.publishEvent` 投递事件。两个系统监听器都标注了 `@EventListener` 和 `@Async(LogAutoConfiguration.AUDIT_EXECUTOR)`，在异步线程中保存记录。

| 事件 | 消费方法 | 保存内容 |
| --- | --- | --- |
| `OperLogEvent` | [OperLogListener.addOperLog(OperLogEvent event)](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/OperLogListener.java) | 转换操作类型和状态编码，补充 `operLocation`，调用 `ISysOperLogService.save` 保存 [SysOperLog](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/entity/SysOperLog.java) 到 `sys_oper_log` |
| `LoginLogEvent` | [LoginLogListener.addLoginLog(LoginLogEvent event)](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/LoginLogListener.java) | 解析客户端和归属地，转换状态编码，调用 `ISysLoginLogService.save` 保存 [SysLoginLog](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/entity/SysLoginLog.java) 到 `sys_login_log` |

两类日志的归属地最多保留 255 个字符。离线归属地查询抛出 `ServiceException` 时，监听器会记录警告并继续保存其他信息。

**接口返回时，日志可能还没有写入数据库。** 监听器捕获保存时的运行时异常并输出错误日志，事件投递失败也不会改变原业务方法的返回值。这里没有持久化消息队列或自动补写机制。一次操作成功并不能保证一定能查到对应记录。

### 在后台查看

后台「日志管理」下提供[操作日志](../../../../../whim-vue/src/views/system/operLog/index.vue)和[登录日志](../../../../../whim-vue/src/views/system/loginLog/index.vue)。下面是现有页面使用的查询接口，均要求系统账号登录及对应权限。

| 查询 | GET 路径 | 权限码 | 参数 |
| --- | --- | --- | --- |
| 操作日志列表 | `/system/operLog/page` | `system:operLog:page` | [SysOperLogQueryDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/operlog/SysOperLogQueryDTO.java)，支持 `title`、`operName`、`logType`、`ipAddress`、`status`、`startTime`、`endTime` |
| 操作日志详情 | `/system/operLog/detail` | `system:operLog:detail` | `id`，使用列表记录的日志 ID |
| 登录日志列表 | `/system/loginLog/page` | `system:loginLog:page` | [SysLoginLogQueryDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/loginlog/SysLoginLogQueryDTO.java)，支持 `username`、`ipAddress`、`status`、`startTime`、`endTime` |

两个列表默认 `pageNum=1`、`pageSize=10`，每页最多 100 条。模块名称、用户名、IP 和枚举编码按等值匹配，开始和结束时间都包含在范围内。结果先按操作或登录时间倒序排列，同一秒内再按日志 ID 倒序排列。

例如，要查失败的重置密码操作，使用 `title=重置用户密码`、`logType=1`、`status=1`。找到记录后，用该行 `id` 请求详情。请求摘要里的 `id=42` 是目标用户 ID，和当前日志的主键用途不同。

| 返回对象 | 可读取的字段 |
| --- | --- |
| [SysOperLogVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/operlog/SysOperLogVO.java) | `id`、`title`、`operName`、`logType`、`operIp`、`operLocation`、`status`、`operTime`、`costTime` |
| [SysOperLogDetailVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/operlog/SysOperLogDetailVO.java) | 包含操作列表的全部字段，另有 `methodName`、`requestMethod`、`requestUrl`、`requestParam`、`responseParam`、`errorMessage` |
| [SysLoginLogVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/loginlog/SysLoginLogVO.java) | `id`、`username`、`ipAddress`、`loginLocation`、`browser`、`os`、`deviceType`、`status`、`remark`、`loginTime` |

`requestParam` 和 `responseParam` 的类型是字符串，拿到详情后可以按需解析。`typeLabel`、`statusLabel` 用于 Excel 导出，JSON 接口返回对应编码。筛选与导出逻辑见 [SysOperLogServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysOperLogServiceImpl.java) 和 [SysLoginLogServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysLoginLogServiceImpl.java)。

```java
Optional<JsonNode> summary = JsonUtils.tryReadTree(detail.getRequestParam());
Optional<String> userId = summary.map(node -> node.path("id"))
        .filter(node -> node.isString() || node.isNumber())
        .map(JsonNode::asString);
```

上例的 `detail` 是重置用户密码的操作日志详情。使用 [JsonUtils.tryReadTree](./whim-json.md#读取-json-树) 处理可能为空的摘要，同时兼容数字和字符串形式的用户 ID。

### 自动配置与异步执行器

[自动配置入口](../../../../../whim-framework/whim-log/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) 加载 `LogAutoConfiguration`。注册方法及覆盖条件如下。

| 配置方法 | 返回类型 | 注册条件 |
| --- | --- | --- |
| `loginLogPublisher(ApplicationEventPublisher eventPublisher)` | `LoginLogPublisher` | 容器中没有同类型发布器时注册 |
| `logAspect(AuthenticationContext authenticationContext, ApplicationEventPublisher eventPublisher, OperationLogResponseHandler responseHandler)` | `LogAspect` | 没有同类型切面时注册。认证上下文和响应处理器允许缺省 |
| `auditLogExecutor()` | `ThreadPoolTaskExecutor` | 没有名为 `auditLogExecutor` 的 Bean 时注册 |

`LogAutoConfiguration.AUDIT_EXECUTOR` 的值为 `auditLogExecutor`。默认执行器的核心线程数为 2，最大线程数为 4，队列容量为 512，线程名前缀为 `whim-audit-log-`。关闭应用时等待任务执行，配置的等待时间为 15 秒。

此执行器独立于 [whim-core 的计算线程池](./whim-core.md#计算线程池)。若要调整容量，在应用加载的配置类中按 `LogAutoConfiguration.AUDIT_EXECUTOR` 这个名称提供自定义 `ThreadPoolTaskExecutor`，保留 `@Bean(name = LogAutoConfiguration.AUDIT_EXECUTOR, defaultCandidate = false)`。当前模块没有绑定线程数或队列容量的 YAML 配置项。

## 扩展日志功能

### 订阅操作或登录事件

假设某个业务希望单独统计失败的导入操作，可以在消费事件的业务模块增加监听器。下面示例将失败的导入操作写入应用日志，供日志系统统计。系统的 `OperLogListener` 仍然负责数据库保存，新监听器无需再次调用 `save`。

```java
import com.whim.log.config.LogAutoConfiguration;
import com.whim.log.enums.LogStatus;
import com.whim.log.enums.LogType;
import com.whim.log.event.OperLogEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 记录导入失败的模块与耗时
 */
@Slf4j
@Component
public class ImportFailureListener {

    /**
     * 记录失败的导入操作，避免将请求内容写入应用日志。
     *
     * @param event 已采集的操作事件
     */
    @Async(LogAutoConfiguration.AUDIT_EXECUTOR)
    @EventListener
    public void recordImportFailure(OperLogEvent event) {
        if (event.getLogType() == LogType.IMPORT && event.getStatus() == LogStatus.FAILURE) {
            log.warn("业务导入失败，模块={}，操作时间={}，耗时={}毫秒",
                    event.getTitle(), event.getOperTime(), event.getCostTime());
        }
    }
}
```

订阅登录结果时，使用参数为 `LoginLogEvent` 的 `@EventListener` 方法，按 `event.getStatus()` 判断结果。异步监听器直接使用事件中保存的用户名、IP 和时间。请求可能已经结束，不能依赖当前线程中还有原请求或原登录会话。多个监听器异步执行，收到事件时数据库记录可能尚未生成。

### 支持其他响应类型

切面通过 [OperationLogResponseHandler](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/response/OperationLogResponseHandler.java) 补充响应信息。项目常规接口返回 `Result<T>`，已有的 `WebOperationLogAdvice` 可以直接处理。

| 方法 | 返回类型 | 约定 |
| --- | --- | --- |
| `recordResponse(Object response, OperLogEvent.OperLogEventBuilder event)` | `void` | 对非空返回值提取允许公开的字段，可通过 `status(...)`、`errorMessage(...)`、`responseParam(...)` 补充事件 |
| `deferFailureResponse(Consumer<@Nullable Object> complete)` | `boolean` | 默认返回 `false`，由切面立即投递。返回 `true` 代表接管投递，必须保证最终调用一次 `complete.accept(result)`，未获得响应时传 `null` |

例如，已有集成接口返回 `ResponseEntity<Result<?>>`，需要按内层 `Result` 记录摘要。可以在已加载的配置类里增加以下 Bean。用 `@Primary` 让切面选择新处理器，保留原来的 Web 通知处理器收集 MVC 失败响应。

```java
import com.whim.log.event.OperLogEvent;
import com.whim.log.response.OperationLogResponseHandler;
import com.whim.web.handler.WebOperationLogAdvice;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.ResponseEntity;
import java.util.function.Consumer;
```

```java
/**
 * 让操作日志支持包装在 ResponseEntity 中的统一响应。
 *
 * @param advice 项目已有的响应摘要处理器
 * @return 支持包装响应的操作日志处理器
 */
@Bean
@Primary
public OperationLogResponseHandler wrappedResultLogHandler(WebOperationLogAdvice advice) {
    return new OperationLogResponseHandler() {
        /**
         * 提取响应正文并沿用统一结果的摘要规则。
         *
         * @param response 控制器的非空返回值
         * @param event 本次操作的事件构建器
         */
        @Override
        public void recordResponse(Object response, OperLogEvent.OperLogEventBuilder event) {
            Object body = response instanceof ResponseEntity<?> entity ? entity.getBody() : response;
            if (body != null) {
                advice.recordResponse(body, event);
            }
        }

        /**
         * 保留项目等待 MVC 异常响应的处理方式。
         *
         * @param complete 完成日志投递的回调
         * @return 是否已注册请求结束回调
         */
        @Override
        public boolean deferFailureResponse(Consumer<@Nullable Object> complete) {
            return advice.deferFailureResponse(complete);
        }
    };
}
```

这个示例只读取内层 `Result` 的状态，外层 HTTP 状态需要与它一致。`WebOperationLogAdvice.supports(...)` 只匹配声明返回 `Result` 的方法，`beforeBodyWrite(...)` 会为等待中的请求保留失败结果。若异常处理器本身也改用其他返回类型，还要让对应的 MVC 响应处理器识别该类型并完成回调。

### 增加操作类型

如果只想区分「发布公告」和「撤回公告」，可以填写不同的 `title`，两者都使用 `LogType.UPDATE`。确实需要按新类别独立筛选或导出时，例如把「审核」单独列为一种操作，需要同步以下位置。

1. 在 [LogType](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/enums/LogType.java) 中追加未使用的编码，例如 `REVIEW(7)`。已有编码保留原义，避免历史记录显示成其他类型。
2. 新建更高版本的 [Flyway 迁移](../../../../../whim-start/src/main/resources/db/migration/)。[初始化脚本](../../../../../whim-start/src/main/resources/db/migration/V1__init.sql) 中的 `chk_oper_log_type` 限制编码为 0 至 6，需要同步兼容新增编码。在 `sys_oper_type` 字典增加值为 `7` 的「审核」选项。
3. 在对应控制器方法上使用 `@Log(title = "公告审核", type = LogType.REVIEW)`。[SysOperLogQueryDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/operlog/SysOperLogQueryDTO.java) 的 `isLogTypeValid()` 遍历 `LogType.values()`，新增枚举后即可识别新编码。
4. 核对[后台筛选项和列表标签](../../../../../whim-vue/src/views/system/operLog/hooks/useOperLog.ts)以及导出文件中的类型名称。三处都依赖 `sys_oper_type`，部署后要确保应用和页面已使用最新字典数据。

`REVIEW` 是扩展示例，当前项目仍使用前文列出的七种操作类型。
