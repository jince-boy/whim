---
description: 使用 whim-core 获取当前用户、管理会话、处理业务异常和配置计算线程池，查阅 12 个工具类的调用示例、方法参数和返回类型。
---

# whim-core

`whim-core` 提供认证接口、公共异常、通用工具类和计算线程池。业务服务通过构造器注入认证接口，工具类可以直接调用静态方法。

## 引入模块

在业务模块的 `pom.xml` 中加入依赖。[whim-system](../../../../../whim-modules/whim-system/pom.xml) 已经引入，可以直接使用。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-core</artifactId>
</dependency>
```

## 获取当前用户

在带有 `@RequiredArgsConstructor` 的 Service 中注入 [AuthenticationContext](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/AuthenticationContext.java)。主应用通过 [whim-satoken](../../../../../whim-framework/whim-satoken/src/main/java/com/whim/satoken/config/SaTokenConfigure.java) 提供实现，业务模块只依赖接口。

```java
private final AuthenticationContext authenticationContext;
```

只需要用户 ID 时，调用 `authenticationContext.getUserId()`。需要姓名、部门、岗位或权限时，调用 `getCurrentUserInfo()` 获取当前会话的 [UserInfo](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/model/UserInfo.java)。

```java
UserInfo user = authenticationContext.getCurrentUserInfo();
String username = user.getUsername();
String name = user.getName();
DepartmentInfo department = user.getDepartmentInfo();
String deptName = department == null ? null : department.getDeptName();
List<String> postNames = user.getPostInfoList().stream().map(PostInfo::getPostName).toList();
Set<String> roleCodes = user.getRoleCodeSet();
```

允许匿名访问的接口先用 `authenticationContext.isLogin()` 判断登录状态。未登录或会话中的用户信息已失效时，`getCurrentUserInfo()` 会抛出 `UnauthenticatedException`。

### 账号和个人资料

| 字段 | Java 类型 | 含义 |
| --- | --- | --- |
| `userId` | `Long` | 用户 ID |
| `username` | `String` | 登录用的用户名 |
| `name` | `String` | 真实姓名，未填写时可用 `username` 作为显示名称 |
| `avatar` | `String` | 头像地址，未设置时可为 `null` |
| `loginType` | `String` | 账号体系，系统账号为 `system` |
| `superAdministrator` | `boolean` | 是否为超级管理员，用 `user.isSuperAdministrator()` 读取 |

### 主部门和岗位

| 字段 | Java 类型 | 含义 |
| --- | --- | --- |
| `deptId` | `Long` | 用户所属的主部门 ID，未分配时为 `null` |
| `departmentInfo` | [DepartmentInfo](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/model/DepartmentInfo.java) | 有效主部门。未分配、部门或上级部门已停用或删除时为 `null` |
| `postInfoList` | [`List<PostInfo>`](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/model/PostInfo.java) | 有效岗位列表，可有多个。没有有效岗位时为空列表 |

**有 `deptId` 也可能查不到有效的主部门。** 展示部门名称或读取负责人时，先判断 `departmentInfo` 是否为空。

- `DepartmentInfo` 包含部门 ID `deptId`、上级部门 ID `parentId`、部门名称 `deptName` 和负责人用户 ID `leaderUserId`。根部门的 `parentId` 为 `0`，未设置负责人时 `leaderUserId` 为 `null`。
- `PostInfo` 包含岗位 ID `postId`、岗位编码 `postCode`、岗位名称 `postName` 和岗位所属部门 ID `deptId`。岗位的 `deptId` 为 `null` 表示全组织岗位。岗位只表示任职关系，不授予角色。

### 角色、菜单和权限

| 字段 | Java 类型 | 含义 |
| --- | --- | --- |
| `roleCodeSet` | `Set<String>` | 当前有效角色的编码集合 |
| `roleInfoList` | [`List<RoleInfo>`](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/model/RoleInfo.java) | 有效角色列表。每个角色包含 ID `roleId`、名称 `roleName`、编码 `roleCode` 和数据范围 `dataScope` |
| `permissionCodeSet` | `Set<String>` | 角色授予的有效权限码，例如 `system:user:list` |
| `menuIdSet` | `Set<Long>` | 角色直接获授的菜单 ID 集合 |
| `permissionRoleIds` | `Map<String, Set<Long>>` | 按权限码查找授予该权限的角色 ID 集合 |
| `roleDepartmentIds` | `Map<Long, Set<Long>>` | 按角色 ID 查找该角色数据范围内的有效部门 ID 集合 |

[数据范围](../../../../../whim-framework/whim-mybatisplus/src/main/java/com/whim/mybatisplus/model/enums/DataScopeType.java)分为 1（全部）、2（自定义部门）、3（本部门）、4（本部门及下级部门）、5（本人）。「全部」和「本人」直接由 `dataScope` 表达，对应的部门集合为空。

例如，查询用户列表时，只有授予 `system:user:list` 的角色参与数据范围计算。[用户服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysUserServiceImpl.java) 在登录或刷新用户信息时构建这些集合，[数据权限组件](../../../../../whim-framework/whim-mybatisplus/src/main/java/com/whim/mybatisplus/permission/OperationScope.java) 按当前操作合并范围。

**超级管理员的角色和权限集合可以为空。** 判断身份用 `authenticationContext.isSuperAdministrator()`，接口授权用 `@SystemCheckPermission`，数据范围过滤用 `@DataPermission`。

### 前端能获取哪些信息

前端调用 [`GET /system/auth/userInfo`](../../../../../whim-start/src/main/java/com/whim/controller/system/AuthController.java) 获取当前账号的资料。响应的 `data` 对应 [AuthUserVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/auth/AuthUserVO.java)，前端类型为 [UserInfoResult](../../../../../whim-vue/src/stores/modules/user/types.ts)。

| 分类 | 返回字段 |
| --- | --- |
| 账号和基本资料 | `userId`、`username`、`name`、`avatar`、`loginType`、`superAdministrator` |
| 联系方式和性别 | 手机号 `phone`、邮箱 `email`、性别字典编码 `gender`，均可能为 `null` |
| 部门和岗位 | 主部门 ID `deptId`、有效主部门名称 `deptName`、岗位名称数组 `postNames`。没有有效主部门时 `deptName` 为 `null`，没有有效岗位时 `postNames` 为 `[]` |
| 角色和权限 | 角色编码数组 `roleCodeSet`、角色列表 `roleInfoList`、权限码数组 `permissionCodeSet` |

手机号、邮箱和性别由 [AuthServiceImpl.getUserInfo()](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/AuthServiceImpl.java) 单独补充，后端的 `UserInfo` 中没有这三个字段。完整的部门和岗位对象以及 `menuIdSet`、`permissionRoleIds`、`roleDepartmentIds` 仅供后端使用。

页面可以直接读取 [useUserStore](../../../../../whim-vue/src/stores/modules/user.ts) 中的 `user`。资料加载完成前，`user` 为 `null`。判断按钮权限时用 `hasPermission`，它会同时处理超级管理员身份和普通账号的权限码。

```ts
import { computed } from 'vue'
import { useUserStore } from '@/stores/modules/user'

const userStore = useUserStore()
const displayName = computed(() => userStore.user?.name || userStore.user?.username || '')
const deptName = computed(() => userStore.user?.deptName ?? '')
const postNames = computed(() => userStore.user?.postNames ?? [])
const canViewUsers = computed(() => userStore.hasPermission('system:user:list'))
```

## 管理登录会话

注入 [AuthenticationSession](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/AuthenticationSession.java) 后，可以查询当前用户的会话、退出登录，或让指定用户的旧会话失效。

```java
private final AuthenticationSession authenticationSession;
```

| 需求 | 调用方式 |
| --- | --- |
| 查询本人所有有效会话 | `authenticationSession.getCurrentUserSessions()` |
| 退出当前会话 | `authenticationSession.logout()` |
| 撤销指定会话 | `authenticationSession.kickoutSession(AuthUserType.SYSTEM, userId, sessionId)` |
| 事务提交后撤销一批用户的全部会话 | `authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, userIds)` |

例如，[用户服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysUserServiceImpl.java) 在修改角色后调用 `kickoutAfterCommit`，让用户重新登录时加载最新权限。事务回滚时保留原会话，没有事务时立即执行。

## 请求解密与 IP 访问控制

- **加密请求体**　在需要接收加密 JSON 的控制器方法上标注 [`@RequestDecrypt`](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/annotation/RequestDecrypt.java)。`whim-web` 负责解密，控制器仍用 `@RequestBody @Valid` 接收 DTO。可参考 [AuthController](../../../../../whim-start/src/main/java/com/whim/controller/system/AuthController.java)。
- **IP 访问控制**　[IpAccessPolicy](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/auth/IpAccessPolicy.java) 定义 `checkIpAccess(address)`。系统模块已提供实现，[IpAccessFilter](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/filter/IpAccessFilter.java) 会统一调用，控制器无需重复检查。

## 公共异常

业务校验失败时直接抛出异常。[GlobalExceptionHandler](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/handler/GlobalExceptionHandler.java) 统一生成 `Result`，HTTP 状态码与 `Result.code` 一致。

```java
if (id.equals(authenticationContext.getUserId())) {
    throw new ServiceException("不能删除当前登录账号");
}
```

| 场景 | 异常 | HTTP 状态码 |
| --- | --- | --- |
| 请求参数不合法 | `IllegalArgumentException` | 400 |
| 未登录或登录信息失效 | `UnauthenticatedException` | 401 |
| 无操作权限 | `AccessDeniedException` | 403 |
| 超出数据权限范围 | `DataAccessDeniedException` | 403 |
| 请求过于频繁 | `TooManyRequestsException` | 429 |
| 业务操作失败 | `ServiceException` | 500 |
| 远程服务调用失败 | `HttpException` | 502 |

## 常用工具类

[com.whim.core.utils](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/) 中的 12 个工具类都可以通过类名调用静态方法。点击类名跳到用法和方法表，点击源码查看实现。

| 工具类 | 用途 | 源码 |
| --- | --- | --- |
| [AmountUtils](#amountutils-金额处理) | 判断正负、舍入、元分换算、解析和中文大写金额 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/AmountUtils.java) |
| [BCryptUtils](#bcryptutils-密码编码与校验) | 检查密码长度、生成 BCrypt 哈希和校验密码 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/BCryptUtils.java) |
| [BeanConvertUtils](#beanconvertutils-对象转换) | 转换单个对象、列表或 Map | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/BeanConvertUtils.java) |
| [DateUtils](#dateutils-日期时间) | 获取当前时间、解析、格式化、计算日期和转换类型 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/DateUtils.java) |
| [DesensitizationUtils](#desensitizationutils-文本脱敏) | 隐藏手机号、身份证号、邮箱、姓名、银行卡号或自定义文本的部分内容 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/DesensitizationUtils.java) |
| [IdUtils](#idutils-生成-uuid) | 生成带连字符或不带连字符的 UUID | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/IdUtils.java) |
| [IPUtils](#iputils-客户端-ip) | 获取客户端地址、查询和显示 IP 归属地 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/IPUtils.java) |
| [RandomStringUtils](#randomstringutils-随机字符串) | 按长度和字符集生成随机字符串 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/RandomStringUtils.java) |
| [RestClientUtils](#restclientutils-http-请求) | 发送请求、设置请求参数和请求头、读取响应、配置客户端 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/RestClientUtils.java) |
| [ServletUtils](#servletutils-servlet-请求) | 获取请求信息、参数、分页和客户端信息，编解码 URL 参数 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/ServletUtils.java) |
| [SpringUtils](#springutils-spring-上下文) | 获取 Bean、环境配置和 AOP 代理，注册事务提交后的回调 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/SpringUtils.java) |
| [ValueParserUtils](#valueparserutils-值转换) | 转换数字、布尔值和枚举，拆分数组，转换全角与半角文本 | [查看源码](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/ValueParserUtils.java) |

### AmountUtils 金额处理

金额用 `BigDecimal` 表示，分用 `long` 表示。元转分时先四舍五入到两位小数。

```java
BigDecimal amount = AmountUtils.parse("12.345");
long cents = AmountUtils.toCent(amount);                       // 1235
BigDecimal yuan = AmountUtils.fromCent(cents);                 // 12.35
String display = AmountUtils.toPlainString(yuan);              // "12.35"
String uppercase = AmountUtils.toChineseUppercase(yuan);       // "壹拾贰元叁角伍分"
```

#### 判断与舍入

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `nullToZero(BigDecimal amount)` | `BigDecimal` | 金额为 `null` 时返回 `BigDecimal.ZERO`，否则返回原值 |
| `isZero(BigDecimal amount)` | `boolean` | 判断金额是否为零，`null` 也返回 `true` |
| `isPositive(BigDecimal amount)` | `boolean` | 判断金额是否大于零，`null` 返回 `false` |
| `isNegative(BigDecimal amount)` | `boolean` | 判断金额是否小于零，`null` 返回 `false` |
| `scale(BigDecimal amount)` | `BigDecimal` | 保留两位小数，舍入模式为 `HALF_UP`，`null` 转为 `0.00` |
| `scale(BigDecimal amount, int scale, RoundingMode roundingMode)` | `BigDecimal` | 按指定小数位数和舍入模式处理金额，`null` 按零处理 |

#### 解析、元分换算与显示

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `parse(String amountText)` | `BigDecimal` | 去掉首尾空格后解析金额。`null` 或空白文本返回零，格式错误抛出 `NumberFormatException` |
| `parseToCent(String amountText)` | `long` | 直接把元的文本转为分，例如 `parseToCent("12.345")` 返回 `1235` |
| `toCent(BigDecimal amount)` | `long` | 元转分，金额为空返回 `0`，结果超出 `long` 范围时抛出 `ArithmeticException` |
| `toCent(Number amount)` | `long` | 接受其他数值类型的元金额，按相同规则转为分 |
| `fromCent(long cent)` | `BigDecimal` | 分转元并保留两位小数，例如 `1250` 转为 `12.50` |
| `toPlainString(BigDecimal amount)` | `String` | 输出两位小数的普通文本，例如 `"12.50"` |
| `toTrimmedString(BigDecimal amount)` | `String` | 去掉小数末尾的零，不额外舍入，例如 `12.500` 输出 `"12.5"` |
| `toChineseUppercase(BigDecimal amount)` | `String` | 按元、角、分输出中文大写金额，`null` 返回 `null` |
| `toChineseUppercase(double amount)` | `String` | 先用 `BigDecimal.valueOf` 转换，再输出中文大写金额 |

金额必填时先在 DTO 上校验，避免把未填写的金额当成零。

### BCryptUtils 密码编码与校验

保存密码时对明文调用 `encode`。校验时把用户输入放在前面，数据库中保存的哈希放在后面。

```java
String passwordHash = BCryptUtils.encode(rawPassword);
boolean matched = BCryptUtils.matches(inputPassword, passwordHash);
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `isPasswordLengthValid(String rawPassword)` | `boolean` | 按 UTF-8 检查是否超过 72 字节。`null` 返回 `true`，必填校验用 `@NotBlank` |
| `encode(String rawPassword)` | `String` | 生成带随机盐的 BCrypt 哈希。相同密码每次编码的结果可以不同 |
| `matches(String rawPassword, String encodedPassword)` | `boolean` | 校验明文与哈希是否匹配。任一参数为 `null` 或明文超长时返回 `false` |

### BeanConvertUtils 对象转换

`BeanConvertUtils` 使用 Spring 容器中的 MapStruct Plus `Converter`。例如，[SysPostVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/post/SysPostVO.java) 已通过 `@AutoMapper` 声明与 `SysPost` 的映射，可以直接转换岗位详情和列表。

```java
SysPostVO detail = BeanConvertUtils.convert(post, SysPostVO.class);
List<SysPostVO> items = BeanConvertUtils.convertList(posts, SysPostVO.class);
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `convert(S source, Class<T> targetType)` | `T` | 按目标类型创建并返回对象，源对象为 `null` 时返回 `null` |
| `convert(S source, T target)` | `T` | 将源对象映射到已有的目标实例并返回转换结果，源对象为 `null` 时返回 `null` |
| `convertList(List<S> sourceList, Class<T> targetType)` | `List<T>` | 逐项转换，传入 `null` 或空列表时返回空列表 |
| `convertMap(Map<String, ?> sourceMap, Class<T> targetType)` | `T` | 按 Map 的键映射到目标属性，传入 `null` 或空 Map 时返回 `null` |

`S` 是源类型，`T` 是目标类型。目标类型 `targetType` 或目标实例 `target` 必须提供。

### DateUtils 日期时间

处理日期用 `LocalDate`，带时分秒用 `LocalDateTime`，表示时间点用 `Instant`。例如，按日期查询时可以这样取得当天的起止时间。

```java
LocalDate date = DateUtils.parseLocalDate("2026-01-05", DateUtils.DATE_PATTERN);
LocalDateTime start = DateUtils.startOfDay(date);          // 2026-01-05 00:00
LocalDateTime end = DateUtils.endOfDay(date);              // 2026-01-05 23:59:59.999999999
String day = DateUtils.format(date, DateUtils.COMPACT_DATE_PATTERN); // "20260105"
long days = DateUtils.daysBetween(date, date.plusDays(3));          // 3
```

#### 当前日期和时间

不传 `Clock` 时使用系统时钟。`today` 和 `currentDateTime` 接收 `Clock` 时按该时钟的时区计算。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `now()` | `Instant` | 获取当前时间点 |
| `now(Clock clock)` | `Instant` | 获取指定时钟的时间点 |
| `today()` | `LocalDate` | 获取今天的日期 |
| `today(Clock clock)` | `LocalDate` | 获取指定时钟的日期 |
| `currentDateTime()` | `LocalDateTime` | 获取当前本地日期和时间 |
| `currentDateTime(Clock clock)` | `LocalDateTime` | 获取指定时钟的本地日期和时间 |
| `getCurrentTimestamp()` | `Timestamp` | 获取当前时间的 `java.sql.Timestamp` |
| `currentDate()` | `Date` | 获取今天零点的 `java.util.Date` |
| `getCurrentDate()` | `String` | 按 `uuuuMMdd` 返回今天的日期 |
| `getCurrentMonth()` | `String` | 按 `uuuuMM` 返回当前年月 |
| `getCurrentYear()` | `String` | 按 `uuuu` 返回当前年份 |
| `getCurrentTime()` | `String` | 按 `HHmmss` 返回当前时间 |

#### 格式化与解析

```java
String dateText = DateUtils.convertFormat("20260105", DateUtils.COMPACT_DATE_PATTERN,
        DateUtils.SLASH_DATE_PATTERN); // "2026/01/05"
boolean valid = DateUtils.isValidDate("2026-02-29", DateUtils.DATE_PATTERN); // false
Instant time = DateUtils.parseInstant("2026-01-05 09:30:00",
        DateUtils.DATE_TIME_PATTERN, ZoneId.of("Asia/Shanghai"));
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `format(TemporalAccessor temporal, String pattern)` | `String` | 按指定格式输出 `LocalDate`、`LocalDateTime` 或 `Instant` 等时间值 |
| `format(TemporalAccessor temporal, String pattern, ZoneId zoneId)` | `String` | 指定格式和时区，适合将 `Instant` 显示为当地时间 |
| `format(Date date, String pattern)` | `String` | 按系统默认时区格式化 `Date` |
| `format(Date date, String pattern, ZoneId zoneId)` | `String` | 按指定时区格式化 `Date` |
| `formatCurrentDate(String pattern)` | `String` | 格式化今天的日期，格式只使用日期字段 |
| `formatCurrentDateTime(String pattern)` | `String` | 格式化当前日期和时间 |
| `convertFormat(String text, String sourcePattern, String targetPattern)` | `String` | 用源格式解析文本，再按目标格式输出 |

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `parseLocalDate(String text, String pattern)` | `LocalDate` | 按指定格式解析日期 |
| `parseLocalTime(String text, String pattern)` | `LocalTime` | 按指定格式解析时间 |
| `parseLocalDateTime(String text, String pattern)` | `LocalDateTime` | 按指定格式解析日期和时间 |
| `parseYearMonth(String text, String pattern)` | `YearMonth` | 解析年月，例如 `202601` |
| `parseYear(String text, String pattern)` | `Year` | 解析年份，例如 `2026` |
| `parseInstant(String text, String pattern, ZoneId zoneId)` | `Instant` | 按指定时区解析为时间点，`zoneId` 为 `null` 时使用系统默认时区 |
| `parse(String text, String pattern)` | `Date` | 按指定格式和系统默认时区解析为 `Date` |
| `parse(String text)` | `Date` | 按文本长度尝试内置格式，无法匹配时抛出 `IllegalArgumentException` |
| `isValidDate(String text, String pattern)` | `boolean` | 严格校验日期文本。文本或格式为空白、长度不一致或解析失败时返回 `false` |

`parseInstant` 和 `parse` 解析纯日期时取当天零点，只给年月或年份时取该月或该年的第一天零点，只给时间时使用 `1970-01-01`。

| 格式常量 | 格式 | `parse(text)` 自动识别 |
| --- | --- | --- |
| `DATE_PATTERN` | `uuuu-MM-dd` | 是 |
| `TIME_PATTERN` | `HH:mm:ss` | 是 |
| `DATE_TIME_PATTERN` | `uuuu-MM-dd HH:mm:ss` | 是 |
| `COMPACT_DATE_TIME_PATTERN` | `uuuuMMddHHmmss` | 是 |
| `MILLIS_DATE_TIME_PATTERN` | `uuuu-MM-dd HH:mm:ss.SSS` | 是 |
| `COMPACT_DATE_PATTERN` | `uuuuMMdd` | 是 |
| `COMPACT_TIME_PATTERN` | `HHmmss` | 否，六位数字按年月尝试解析 |
| `SLASH_DATE_PATTERN` | `uuuu/MM/dd` | 是 |
| `COMPACT_DATE_TIME_WITH_SPACE_PATTERN` | `uuuuMMdd HH:mm:ss` | 是 |
| `YEAR_MONTH_PATTERN` | `uuuuMM` | 是 |
| `YEAR_PATTERN` | `uuuu` | 是 |

只有时分秒的六位文本用 `DateUtils.parseLocalTime("093000", DateUtils.COMPACT_TIME_PATTERN)`。除 `COMPACT_DATE_TIME_WITH_SPACE_PATTERN` 外，表中格式都有对应的 `_FORMATTER` 常量，例如 `DateUtils.DATE_FORMATTER`。

#### 日期运算与一天的起止时间

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getOffsetDate(String dateText, int days)` | `String` | 将 `uuuuMMddHHmmss` 文本加上指定天数，返回相同格式。负数表示往前推，空白或 `null` 从当前时间算起 |
| `getDateBefore(int days)` | `String` | 返回今天往前推指定天数的日期，格式为 `uuuuMMdd` |
| `getDateBeforeWithFormat(String pattern, int days)` | `String` | 从今天往前推指定天数，按指定格式输出 |
| `getDateBefore(String dateText, int days)` | `String` | 从给定日期往前推指定天数，输入输出均为 `uuuuMMdd` |
| `daysBetween(Date start, Date end)` | `long` | 按系统默认时区转为日期，再计算从开始日期到结束日期相差的天数 |
| `daysBetween(LocalDate start, LocalDate end)` | `long` | 计算相差的自然日数。同日为 `0`，结束日期更早时为负数 |
| `truncateTime(Date date)` | `Date` | 返回给定日期当天零点的 `Date` |
| `startOfDay(LocalDate date)` | `LocalDateTime` | 返回当天 `00:00:00` |
| `endOfDay(LocalDate date)` | `LocalDateTime` | 返回当天 `23:59:59.999999999` |

#### 日期类型转换

涉及本地时间和时间点互转时，省略时区或传入 `null` 均使用系统默认时区。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `toDate(Instant instant)` | `Date` | 将时间点转为 `Date` |
| `toDate(LocalDateTime dateTime)` | `Date` | 按系统默认时区将本地日期时间转为 `Date` |
| `toDate(LocalDateTime dateTime, ZoneId zoneId)` | `Date` | 按指定时区将本地日期时间转为 `Date` |
| `toDate(LocalDate date, ZoneId zoneId)` | `Date` | 将指定时区当天的起始时间转为 `Date` |
| `toInstant(Date date)` | `Instant` | 将 `Date` 转为时间点 |
| `toLocalDateTime(Date date)` | `LocalDateTime` | 提取系统默认时区的日期时间 |
| `toLocalDateTime(Date date, ZoneId zoneId)` | `LocalDateTime` | 提取指定时区的日期时间 |
| `toLocalDate(Date date)` | `LocalDate` | 提取系统默认时区的日期 |
| `toLocalDate(Date date, ZoneId zoneId)` | `LocalDate` | 提取指定时区的日期 |
| `toTimestamp(Instant instant)` | `Timestamp` | 将时间点转为 `java.sql.Timestamp` |

### DesensitizationUtils 文本脱敏

手机号、银行卡号等常见字段可以直接选用 `DesensitizationUtils.DesensitizationType`。其他文本可以指定首尾各保留几位。

```java
String phone = DesensitizationUtils.mask("13800001234",
        DesensitizationUtils.DesensitizationType.PHONE);           // "138****1234"
String code = DesensitizationUtils.mask("ABCDEFGH", 2, 2);         // "AB****GH"
String text = DesensitizationUtils.mask("ABCDEFGH", 2, 2, "…", false); // "AB…GH"
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `mask(String value, DesensitizationType type)` | `String` | 按预设类型脱敏，用 `*` 遮盖 |
| `mask(String value, DesensitizationType type, String maskText)` | `String` | 按预设类型脱敏，使用指定的遮盖文本 |
| `mask(String value, int prefixKeep, int suffixKeep)` | `String` | 保留前 `prefixKeep` 位、后 `suffixKeep` 位，中间每位替换为 `*` |
| `mask(String value, int prefixKeep, int suffixKeep, String maskText)` | `String` | 每个隐藏位置替换为一次 `maskText` |
| `mask(String value, int prefixKeep, int suffixKeep, String maskText, boolean repeatMaskText)` | `String` | `repeatMaskText` 为 `false` 时整段只替换一次，为 `true` 时逐位替换 |

| 预设类型 | 保留内容 | 示例结果 |
| --- | --- | --- |
| `PHONE` | 前 3 位、后 4 位 | `138****1234` |
| `ID_CARD` | 前 6 位、后 4 位 | `110101********1234` |
| `EMAIL` | 保留用户名首字符和域名。用户名只有一位或缺少有效分隔符时只保留首字符 | `a****@example.com` |
| `NAME` | 只保留首字符 | `张**` |
| `BANK_CARD` | 前 4 位、后 4 位 | `6222********1234` |

自定义保留位数必须非负，遮盖文本不能为空。输入为 `null`、空串或首尾保留位数之和达到原文长度时，返回原值。

枚举 `DesensitizationType` 提供 `values()` 获取全部预设类型，返回 `DesensitizationType[]`。`valueOf(String name)` 按名称精确匹配并返回 `DesensitizationType`，例如 `DesensitizationType.valueOf("PHONE")`。

### IdUtils 生成 UUID

需要标准 UUID 时用 `uuid()`，要求固定 32 位时用 `uuid32()`。

```java
String requestId = IdUtils.uuid();    // 36 个字符，包含 4 个连字符
String fileId = IdUtils.uuid32();     // 32 个十六进制字符
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `uuid()` | `String` | 生成随机 UUID，分组长度为 `8-4-4-4-12` |
| `uuid32()` | `String` | 生成随机 UUID 并移除全部连字符 |

### IPUtils 客户端 IP

读取当前请求的客户端地址后，可以直接查询归属地。需要区分缺失值时，使用返回 `Optional` 的方法。

```java
String address = IPUtils.getClientIpAddress();
String location = IPUtils.getCityInfo(address);
String display = IPUtils.getCityInfoOptional("127.0.0.1").orElse("未知"); // "本机地址"
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getClientIpAddress()` | `String` | 读取当前请求的客户端 IP，取不到时返回 `null` |
| `getClientIpAddress(HttpServletRequest request)` | `String` | 读取指定请求的 `getRemoteAddr()` 并规范化 IP，无效时返回 `null` |
| `getClientIpAddressOptional()` | `Optional<String>` | 获取当前客户端 IP，缺失时返回 `Optional.empty()` |
| `getClientIpAddressOptional(HttpServletRequest request)` | `Optional<String>` | 从指定请求获取客户端 IP，请求为空或地址无效时返回空值 |
| `getCityInfo()` | `String` | 查询当前客户端的归属地，无法识别时返回 `null` |
| `getCityInfo(String ip)` | `String` | 查询指定 IPv4 或 IPv6 地址的归属地，无法识别时返回 `null` |
| `getCityInfoOptional()` | `Optional<String>` | 查询当前客户端归属地，无结果时返回 `Optional.empty()` |
| `getCityInfoOptional(String ip)` | `Optional<String>` | 查询指定 IP 的归属地，无结果时返回 `Optional.empty()` |
| `formatRecordedLocation(String ip, String location)` | `String` | 将历史记录中的 `Reserved` 标记按 IP 转为“本机地址”“内网地址”或“保留地址”，其他值原样返回 |

客户端 IP 取自 Servlet 容器解析的远端地址。回环和内网地址在本地判断，公网地址使用 ip2region 离线库。离线查询发生异常时会抛出 `ServiceException`。

### RandomStringUtils 随机字符串

只限定字符类别时用对应的快捷方法。需要排除容易混淆的字符时，用 `randomByCharacters` 直接指定可选字符。

```java
String digits = RandomStringUtils.randomNumeric(6);
String suffix = RandomStringUtils.randomAlphaNumeric(12);
String code = RandomStringUtils.randomByCharacters(8, "ABCDEFGHJKLMNPQRSTUVWXYZ23456789");
String label = RandomStringUtils.random(10, true, false, true, "-_");
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `random(int length)` | `String` | 从大小写字母和数字中随机选取指定长度的字符串 |
| `randomAlphabetic(int length)` | `String` | 从大小写英文字母中选取 |
| `randomUpperCase(int length)` | `String` | 只使用大写英文字母 |
| `randomLowerCase(int length)` | `String` | 只使用小写英文字母 |
| `randomNumeric(int length)` | `String` | 只使用数字，结果可能以 `0` 开头 |
| `randomAlphaNumeric(int length)` | `String` | 使用大小写英文字母和数字，与 `random(length)` 相同 |
| `randomByCharacters(int length, String characters)` | `String` | 只使用 `characters` 中提供的字符，字符集不能为空白 |
| `random(int length, boolean includeUppercase, boolean includeLowercase, boolean includeDigits)` | `String` | 三个开关依次控制是否允许大写字母、小写字母和数字 |
| `random(int length, boolean includeUppercase, boolean includeLowercase, boolean includeDigits, String extraCharacters)` | `String` | 在三个开关选定的字符之外，额外允许 `extraCharacters` 中的字符 |

长度不能为负，字符集至少包含一个可用字符。长度为 `0` 时返回空字符串。开启多类字符仅指定抽取范围，结果不保证每类都出现。

### RestClientUtils HTTP 请求

只需要响应正文时，直接调用对应的 HTTP 方法。以读取第 1 页数据为例，`url` 是目标接口的完整地址，`String.class` 表示以字符串接收正文。

```java
String body = RestClientUtils.get(url, Map.of("page", 1, "size", 20), String.class);
```

#### 直接发送请求

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `get(String url, Class<T> responseType)` | `T` | 发送 GET 请求，按 `responseType` 读取正文 |
| `get(String url, Map<String, ?> queryParams, Class<T> responseType)` | `T` | 附带查询参数发送 GET 请求 |
| `post(String url, Object body, Class<T> responseType)` | `T` | 发送 POST 请求，`body` 为请求体 |
| `put(String url, Object body, Class<T> responseType)` | `T` | 发送 PUT 请求并携带请求体 |
| `patch(String url, Object body, Class<T> responseType)` | `T` | 发送 PATCH 请求并携带请求体 |
| `delete(String url, Class<T> responseType)` | `T` | 发送 DELETE 请求 |
| `delete(String url, Map<String, ?> queryParams, Class<T> responseType)` | `T` | 附带查询参数发送 DELETE 请求 |

`T` 表示响应正文类型。接口没有正文时返回值可能为 `null`。远端返回 4xx、5xx 或发送请求时出现网络异常，工具类会抛出 `HttpException`。

#### 读取响应头、状态码和泛型正文

需要请求头、路径变量或查询参数时，用 `RestClientUtils.Request` 组装请求。例如，`urlTemplate` 包含 `{deptId}` 占位符，接口返回字符串数组。

```java
RestClientUtils.Request request = RestClientUtils.Request.get(urlTemplate)
        .withUriVariable("deptId", deptId)
        .withQueryParam("page", 1)
        .withHeader("Accept-Language", "zh-CN")
        .withAccept(MediaType.APPLICATION_JSON);

ResponseEntity<List<String>> response = RestClientUtils.executeForEntity(
        request, new ParameterizedTypeReference<List<String>>() {});
int status = response.getStatusCode().value();
HttpHeaders headers = response.getHeaders();
List<String> names = response.getBody();
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `execute(Request request, Class<T> responseType)` | `T` | 只返回指定类型的正文 |
| `execute(Request request, ParameterizedTypeReference<T> responseType)` | `T` | 只返回泛型正文，例如 `List<String>` |
| `executeForEntity(Request request, Class<T> responseType)` | `ResponseEntity<T>` | 返回状态码、响应头和指定类型的正文 |
| `executeForEntity(Request request, ParameterizedTypeReference<T> responseType)` | `ResponseEntity<T>` | 返回状态码、响应头和泛型正文 |

#### 创建和设置 Request

下面的工厂方法通过 `RestClientUtils.Request` 调用。它们只创建请求，调用 `execute` 或 `executeForEntity` 时才发送。

| Request 工厂方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `Request.of(HttpMethod method, String url)` | `Request` | 按指定的 HTTP 方法和 URL 创建请求 |
| `Request.get(String url)` | `Request` | 创建 GET 请求 |
| `Request.post(String url, Object body)` | `Request` | 创建带正文的 POST 请求 |
| `Request.put(String url, Object body)` | `Request` | 创建带正文的 PUT 请求 |
| `Request.patch(String url, Object body)` | `Request` | 创建带正文的 PATCH 请求 |
| `Request.delete(String url)` | `Request` | 创建 DELETE 请求 |

每个 `with` 方法都返回新的 `Request`，可以链式调用，分开调用时要接收返回值。

| Request 实例方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `withQueryParams(Map<String, ?> queryParams)` | `Request` | 替换整组查询参数 |
| `withQueryParam(String name, Object value)` | `Request` | 添加或覆盖一个查询参数，数组和集合会展开成同名参数，`null` 值跳过 |
| `withUriVariables(Map<String, ?> uriVariables)` | `Request` | 替换整组 URI 模板变量 |
| `withUriVariable(String name, Object value)` | `Request` | 给 URL 中的一个占位符赋值 |
| `withHeaders(HttpHeaders headers)` | `Request` | 替换整组请求头 |
| `withHeader(String name, String... values)` | `Request` | 设置一个请求头的一个或多个值，覆盖原有同名请求头 |
| `withBody(Object body)` | `Request` | 设置或替换请求体 |
| `withContentType(MediaType contentType)` | `Request` | 设置请求体的 `Content-Type` |
| `withAccept(MediaType... acceptTypes)` | `Request` | 设置可接受的响应媒体类型列表 |

| Request 读取方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `method()` | `HttpMethod` | HTTP 方法 |
| `url()` | `String` | URL 模板 |
| `queryParams()` | `Map<String, Object>` | 查询参数 |
| `uriVariables()` | `Map<String, Object>` | URI 模板变量 |
| `headers()` | `HttpHeaders` | 请求头 |
| `body()` | `Object` | 请求体 |
| `contentType()` | `MediaType` | 请求体媒体类型 |
| `acceptTypes()` | `List<MediaType>` | 接受的响应媒体类型 |

#### 配置 HTTP 客户端

默认连接超时为 5 秒，读取超时为 30 秒。`setRestClient` 会影响后续所有通过该工具类发出的请求，统一调整时可在应用初始化阶段设置。

```java
HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build();
RestClient client = RestClientUtils.createRestClient(httpClient, Duration.ofSeconds(10));
RestClientUtils.setRestClient(client);
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getRestClient()` | `RestClient` | 获取当前共享的 Spring `RestClient` |
| `createRestClient(HttpClient httpClient, Duration requestTimeout)` | `RestClient` | 使用 JDK `HttpClient` 和读取超时时间创建客户端。超时至少 1 毫秒，创建后需显式设置才会生效 |
| `setRestClient(RestClient restClient)` | `void` | 将非空的客户端设为共享实例 |
| `resetRestClient()` | `void` | 重新创建并使用默认客户端 |

### ServletUtils Servlet 请求

在当前请求线程里可以直接读取请求头、查询参数和分页信息。例如，请求带有 `?pageNum=2&enabled=yes`，未指定每页条数。

```java
Optional<String> language = ServletUtils.getHeader("Accept-Language");
Integer pageNum = ServletUtils.getPageNum();                         // 2
Integer pageSize = ServletUtils.getPageSize();                       // 10
Boolean enabled = ServletUtils.getParameterToBoolean("enabled");     // true
String keyword = ServletUtils.getParameter("keyword", "");          // ""
```

#### 当前请求、地址和语言

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `currentRequestAttributes()` | `Optional<ServletRequestAttributes>` | 获取当前线程的 Servlet 请求属性，没有时返回空的 `Optional` |
| `getRequestAttributes()` | `ServletRequestAttributes` | 获取请求属性，没有时返回 `null` |
| `currentRequest()` | `Optional<HttpServletRequest>` | 获取当前请求，没有时返回空的 `Optional` |
| `getRequest()` | `HttpServletRequest` | 获取当前请求，没有时返回 `null` |
| `getLocale()` | `Locale` | 获取请求的首选语言地区，无请求时使用 `Locale.ENGLISH` |
| `getLanguage()` | `String` | 读取语言代码，例如 `zh` |
| `getLanguageTag()` | `String` | 读取语言标签，例如 `zh-CN` |
| `getHeader(String name)` | `Optional<String>` | 按名称读取请求头，缺失或空白时返回空的 `Optional` |
| `getRequestURL()` | `String` | 获取包含路径的请求 URL，不含查询字符串。无请求时返回 `null` |
| `getRequestOrigin()` | `String` | 获取协议、主机和非默认端口，无请求时返回 `null` |

#### 请求参数和分页

单个参数缺失或只有空白字符时，返回 `null`、空的 `Optional` 或指定的默认值。读取整数和布尔值时，转换规则见 [ValueParserUtils](#valueparserutils-值转换)。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getParameter(String name)` | `String` | 读取字符串参数 |
| `getParameterOptional(String name)` | `Optional<String>` | 以 `Optional` 接收字符串参数 |
| `getParameter(String name, String defaultValue)` | `String` | 读取字符串参数，可指定默认值 |
| `getParameterToInt(String name)` | `Integer` | 读取整数参数，解析失败返回 `null` |
| `getParameterToInt(String name, Integer defaultValue)` | `Integer` | 读取整数参数，解析失败返回默认值 |
| `getParameterToBoolean(String name)` | `Boolean` | 读取布尔参数，无法识别时返回 `null` |
| `getParameterToBoolean(String name, Boolean defaultValue)` | `Boolean` | 读取布尔参数，无法识别时返回默认值 |
| `getPageNum()` | `Integer` | 读取 `pageNum`，默认 `1` |
| `getPageNum(String name, Integer defaultValue)` | `Integer` | 指定页码参数名及默认值 |
| `getPageSize()` | `Integer` | 读取 `pageSize`，默认 `10` |
| `getPageSize(String name, Integer defaultValue)` | `Integer` | 指定每页条数的参数名及默认值 |
| `getAllParameters()` | `Map<String, String>` | 获取当前请求的全部参数，同名多值用逗号连接，返回不可修改的 Map |
| `getAllParameters(ServletRequest request)` | `Map<String, String>` | 获取指定请求的全部参数，请求为 `null` 或没有参数时返回空 Map |
| `getParameterAll()` | `Map<String, String>` | 与 `getAllParameters()` 等价 |
| `getParameterAll(ServletRequest request)` | `Map<String, String>` | 与 `getAllParameters(request)` 等价 |

#### URL 参数编解码

```java
String encoded = ServletUtils.encodeUrlParam("A+B C");   // "A%2BB+C"
String decoded = ServletUtils.decodeUrlParam(encoded);   // "A+B C"
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `encodeUrlParam(String value)` | `String` | 用 UTF-8 编码单个参数值，空格编码为 `+` |
| `encodeUrlParam(String value, Charset charset)` | `String` | 使用指定字符集编码参数值 |
| `decodeUrlParam(String value)` | `String` | 用 UTF-8 解码单个参数值 |
| `decodeUrlParam(String value, Charset charset)` | `String` | 使用指定字符集解码参数值 |
| `URLParamEncode(String value)` | `String` | 对应 `encodeUrlParam(value)` |
| `URLParamEncode(String value, Charset charset)` | `String` | 对应 `encodeUrlParam(value, charset)` |
| `URLParamDecode(String value)` | `String` | 对应 `decodeUrlParam(value)` |
| `URLParamDecode(String value, Charset charset)` | `String` | 对应 `decodeUrlParam(value, charset)` |

传入 `null`、空字符串或编解码失败时，返回原值。

#### 浏览器、设备和操作系统

```java
ServletUtils.ClientAgentInfo client = ServletUtils.getClientAgentInfo();
String browser = client.browser();
String operatingSystem = client.operatingSystem();
boolean mobile = client.mobile();
boolean bot = client.bot();
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getUserAgentHeader()` | `Optional<String>` | 读取原始 `User-Agent` 请求头 |
| `getUserAgent()` | `UserAgent` | 解析当前请求的 `User-Agent`，缺失时返回 `null` |
| `parseUserAgent(String userAgent)` | `UserAgent` | 解析传入的 `User-Agent` 文本，空白时返回 `null` |
| `getClientAgentInfo()` | `ClientAgentInfo` | 获取当前请求的客户端摘要，缺少请求头时返回空摘要 |
| `parseClientAgent(HttpServletRequest request)` | `ClientAgentInfo` | 从指定请求解析客户端摘要，请求为 `null` 时返回空摘要 |
| `parseClientAgent(String userAgent)` | `ClientAgentInfo` | 从文本解析客户端摘要。空白时返回空摘要，解析异常时保留原始文本 |
| `ClientAgentInfo.empty()` | `ClientAgentInfo` | 创建空摘要，文本字段为 `null`，两个布尔标记为 `false` |
| `ClientAgentInfo.unknown(String rawUserAgent)` | `ClientAgentInfo` | 创建仅保留原始 `User-Agent` 的摘要 |

| ClientAgentInfo 读取方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `rawUserAgent()` | `String` | 原始 `User-Agent` |
| `browser()` | `String` | 浏览器名称 |
| `browserVersion()` | `String` | 浏览器主版本 |
| `browserClass()` | `String` | 浏览器类别 |
| `deviceClass()` | `String` | 设备类别 |
| `deviceBrand()` | `String` | 设备品牌 |
| `operatingSystem()` | `String` | 操作系统名称及主版本 |
| `operatingSystemClass()` | `String` | 操作系统类别 |
| `layoutEngine()` | `String` | 渲染引擎及主版本 |
| `mobile()` | `boolean` | 是否为移动设备 |
| `bot()` | `boolean` | 是否为机器人 |

### SpringUtils Spring 上下文

Spring 管理的服务优先通过构造器注入依赖。无法直接注入时，可以在容器初始化后按类型获取 Bean 或读取配置。

```java
AuthenticationContext context = SpringUtils.getBean(AuthenticationContext.class);
Long userId = context.getUserId();
String[] profiles = SpringUtils.getActiveProfiles();
```

#### 获取 Bean 和环境配置

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getApplicationContext()` | `ApplicationContext` | 获取应用上下文，尚未初始化时抛出 `IllegalStateException` |
| `getBeanFactory()` | `ListableBeanFactory` | 获取 Bean 工厂，工厂未设置时返回应用上下文 |
| `getEnvironment()` | `Environment` | 获取 Spring 环境对象，可以继续调用 `getProperty` 读取可选配置 |
| `getActiveProfiles()` | `String[]` | 获取激活的环境名称列表 |
| `getRequiredProperty(String key)` | `String` | 按键读取必填配置，缺失时抛出 `IllegalStateException` |
| `getBean(String name)` | `T` | 按名称获取 Bean，调用方需确保类型匹配 |
| `getBean(Class<T> tClass)` | `T` | 按类型获取 Bean |
| `getBean(String name, Class<T> tClass)` | `T` | 按名称及类型获取 Bean |
| `getBeanNames(Class<T> tClass)` | `String[]` | 列出匹配指定类型的 Bean 名称 |
| `containsBean(String name)` | `boolean` | 判断是否存在指定名称的 Bean |
| `isSingleton(String name)` | `boolean` | 判断指定 Bean 是否为单例 |
| `getType(String name)` | `Class<?>` | 获取 Bean 的类型，无法确定类型时可能返回 `null` |
| `getAliases(String name)` | `String[]` | 获取 Bean 的别名数组 |

#### AOP 代理和事务提交回调

在事务内注册回调，提交成功后执行，事务回滚时跳过。若只需让用户的旧会话失效，可用 [AuthenticationSession.kickoutAfterCommit](#管理登录会话)。

```java
SpringUtils.runAfterCommit(() -> log.info("用户资料已更新，用户ID={}", userId));
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getAopProxy()` | `T` | 获取当前调用的代理，需要在已暴露代理的 AOP 调用中使用 |
| `getAopProxy(T invoker)` | `T` | 同样返回当前调用的代理，传入的对象仅用于推断返回类型 |
| `runAfterCommit(Runnable action)` | `void` | 注册提交成功后执行的操作。当前没有活动事务或未开启事务同步时抛出 `IllegalStateException` |

#### Spring 容器回调

以下两个实例方法由 Spring 在初始化时调用，业务代码无需手动调用。

| 容器回调 | 返回类型 | 说明 |
| --- | --- | --- |
| `postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory)` | `void` | 接收并保存 Bean 工厂 |
| `setApplicationContext(ApplicationContext applicationContext)` | `void` | 接收并保存应用上下文 |

### ValueParserUtils 值转换

可以直接转换输入值，也可以在转换失败时提供默认值。以下示例分别处理整数字符串、布尔开关、枚举和全角文本。

```java
Integer pageSize = ValueParserUtils.toInteger("abc", 20);           // 20
Boolean enabled = ValueParserUtils.toBoolean(" YES ");              // true
DayOfWeek day = ValueParserUtils.toEnum(DayOfWeek.class, "monday"); // MONDAY
String text = ValueParserUtils.toHalfWidth("ＡＢＣ１２３");         // "ABC123"
```

#### 字符串、字符和布尔值

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `toString(Object value)` | `String` | 转换为字符串，`byte[]`、`Byte[]` 和 `ByteBuffer` 按 UTF-8 解码 |
| `toString(Object value, String defaultValue)` | `String` | 输入为 `null` 或 `Byte[]` 含空元素时返回默认值，空字符串原样返回 |
| `toChar(Object value)` | `Character` | 保留传入的 `Character`，其他值转为文本并去掉首尾空格后取首字符 |
| `toChar(Object value, Character defaultValue)` | `Character` | 无法取得字符时返回默认值 |
| `toBoolean(Object value)` | `Boolean` | 识别布尔值或开关文本，无法识别时返回 `null` |
| `toBoolean(Object value, Boolean defaultValue)` | `Boolean` | 无法识别时使用指定的布尔默认值 |

布尔文本忽略大小写和首尾空格。`true`、`1`、`yes`、`y`、`ok`、`on` 对应 `true`，`false`、`0`、`no`、`n`、`off` 对应 `false`。

#### 数值与枚举

输入为 `null`、空白文本或文本无法解析时，单参数数值方法返回 `null`，传入 `defaultValue` 的重载返回默认值。传入 `Number` 时，转成较小的整数类型可能丢失小数或超出目标类型范围。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `toByte(Object value)` | `Byte` | 转为 8 位整数 |
| `toByte(Object value, Byte defaultValue)` | `Byte` | 转为 8 位整数，可指定默认值 |
| `toShort(Object value)` | `Short` | 转为 16 位整数 |
| `toShort(Object value, Short defaultValue)` | `Short` | 转为 16 位整数，可指定默认值 |
| `toInteger(Object value)` | `Integer` | 转为 32 位整数，文本需为整数格式 |
| `toInteger(Object value, Integer defaultValue)` | `Integer` | 转为 32 位整数，可指定默认值 |
| `toLong(Object value)` | `Long` | 转为 64 位整数，十进制文本会截去小数部分，例如 `"2.9"` 转为 `2` |
| `toLong(Object value, Long defaultValue)` | `Long` | 转为 64 位整数，可指定默认值 |
| `toFloat(Object value)` | `Float` | 转为单精度浮点数 |
| `toFloat(Object value, Float defaultValue)` | `Float` | 转为单精度浮点数，可指定默认值 |
| `toDouble(Object value)` | `Double` | 转为双精度浮点数 |
| `toDouble(Object value, Double defaultValue)` | `Double` | 转为双精度浮点数，可指定默认值 |
| `toBigInteger(Object value)` | `BigInteger` | 转为大整数，`BigDecimal` 输入会截去小数部分 |
| `toBigInteger(Object value, BigInteger defaultValue)` | `BigInteger` | 转为大整数，可指定默认值 |
| `toBigDecimal(Object value)` | `BigDecimal` | 转为十进制数值，保留原有的 `BigDecimal` 实例 |
| `toBigDecimal(Object value, BigDecimal defaultValue)` | `BigDecimal` | 转为十进制数值，可指定默认值 |
| `toEnum(Class<E> enumType, Object value)` | `E` | 保留同类型枚举实例，文本先转为大写再匹配枚举常量名，匹配失败返回 `null` |
| `toEnum(Class<E> enumType, Object value, E defaultValue)` | `E` | 匹配失败时返回指定的枚举默认值 |

#### 按分隔符解析数组

`delimiterRegex` 使用正则表达式。三个方法都会去掉各项首尾空格并忽略空项，输入为 `null` 或空白时返回空数组。注意非法数字在两种数组中的不同结果。

```java
Integer[] numbers = ValueParserUtils.splitToIntegerArray("1,,x,3", ","); // [1, 0, 3]
Long[] ids = ValueParserUtils.splitToLongArray("1,,x,3", ",");          // [1, null, 3]
String[] labels = ValueParserUtils.splitToStringArray("甲, 乙,,丙", ","); // ["甲", "乙", "丙"]
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `splitToIntegerArray(String input, String delimiterRegex)` | `Integer[]` | 拆为整数数组，无法解析的项填 `0` |
| `splitToLongArray(String input, String delimiterRegex)` | `Long[]` | 拆为长整数数组，无法解析的项填 `null` |
| `splitToStringArray(String input, String delimiterRegex)` | `String[]` | 拆为字符串数组，保留非空项的顺序 |

#### 全角与半角

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `toFullWidth(String text)` | `String` | 将半角空格和可打印 ASCII 字符转为全角 |
| `toFullWidth(String text, Set<Character> excludedCharacters)` | `String` | 转为全角，跳过集合中指定的原始字符 |
| `toHalfWidth(String text)` | `String` | 将全角空格及全角 ASCII 对应字符转为半角 |
| `toHalfWidth(String text, Set<Character> excludedCharacters)` | `String` | 转为半角，跳过集合中指定的原始字符 |

例如，`ValueParserUtils.toFullWidth("A-1", Set.of('-'))` 返回 `"Ａ-１"`，中间的连字符保持半角。

## 计算线程池

[ThreadPoolAutoConfiguration](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/config/ThreadPoolAutoConfiguration.java) 提供名为 `computeTaskExecutor` 的计算任务执行器。主应用默认关闭，需要时在 [application.yml](../../../../../whim-start/src/main/resources/application.yml) 中将 `thread-pool.enabled` 改为 `true`。

```yaml
thread-pool:
  enabled: true
  core-pool-size: 8
  max-pool-size: 16
  queue-capacity: 128
```

上面沿用主应用的默认容量，核心线程 8 个，最多 16 个，队列可容纳 128 个任务。线程池和队列都满时，提交任务的线程会直接执行该任务。

主应用已通过 [whim-log](../../../../../whim-framework/whim-log/src/main/java/com/whim/log/config/LogAutoConfiguration.java) 启用 `@EnableAsync`。在 Spring 管理的服务方法上用 `@Async("computeTaskExecutor")` 指定执行器。下面以异步汇总金额为例。

```java
/**
 * 汇总本批明细的金额。
 *
 * @param amounts 明细金额列表
 * @return 异步计算的金额合计
 */
@Async("computeTaskExecutor")
public CompletableFuture<BigDecimal> getTotalAmount(List<BigDecimal> amounts) {
    BigDecimal total = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    return CompletableFuture.completedFuture(total);
}
```

从另一个 Bean 调用该服务，通过 `CompletableFuture` 接收结果，用 `whenComplete` 记录异常。同一个类中直接调用 `this.getTotalAmount(amounts)` 不会触发异步执行。

```java
CompletableFuture<BigDecimal> total = amountService.getTotalAmount(List.copyOf(amounts));
total.whenComplete((amount, error) -> {
    if (error != null) {
        log.error("汇总明细金额失败", error);
    }
});
```

异步任务如果需要当前用户 ID，在提交前通过 `authenticationContext.getUserId()` 取出并作为参数传入。
