---
description: 用 whim-authenticator 给账号加上手机动态码验证。以 Whim 的系统账号为例，介绍扫码绑定、登录校验和恢复码的用法。
---

# whim-authenticator

`whim-authenticator` 是 Whim 的手机验证器组件。用它给账号开启两步验证后，用户登录时要先输入账号和密码，再输入手机验证器上显示的 **6 位动态码**。

第一次绑定时，手机扫二维码保存一份密钥。之后，手机和服务器根据这份密钥和当前时间，各自算出一组数字。每 30 秒换一组，手机没联网也能用。这种按时间生成的动态码叫 TOTP。

## 在管理后台开启两步验证

Whim 后台已经接好了两步验证。在「个人信息 → 个人资料 → 账号安全」里找到「两步验证」，点击「开启验证」。

1. 输入当前登录密码，用手机验证器扫描页面上的二维码。
2. 把 **32 位恢复码** 保存在手机以外的安全位置。手机丢失时，可以用它解除绑定。
3. 输入手机上显示的 6 位动态码，确认绑定。

扫码后，验证器里会多出一条 Whim 记录。**第 3 步验证通过后，后台才会开启两步验证。** 这时所有设备都会退出登录。重新登录时要等手机上的数字换一组，刚才那组已经用过了。

::: details 自己写登录页时，前端要调哪些接口？

个人资料页用 `setupId` 确认这次绑定，登录页用 `challengeId` 继续这次登录。

| 操作 | 接口 | 请求与结果 |
| --- | --- | --- |
| 申请绑定 | `POST /system/auth/twoFactorSetup` | 提交当前密码，得到申请编号 `setupId`、密钥 `secret` 和恢复码 `recoveryCode` |
| 确认绑定 | `POST /system/auth/twoFactorEnable` | 提交 `setupId` 和首次动态码 `code`，成功后回到登录页 |
| 密码登录 | `POST /system/auth/login` | 已绑定账号通过密码校验后会收到临时编号 `challengeId`，此时还不能进入后台 |
| 完成验证 | `POST /system/auth/verifyLogin` | 提交 `challengeId` 和 `code`。拿到 `accessToken` 才算登录成功。用恢复码解除绑定后会收到 `recovered: true`，需要重新登录 |

`code` 用字符串传，保留开头的零。上面几个接口都启用了请求加密，调用方式可以直接看[个人资料页](../../../../../whim-vue/src/views/profile/hooks/api.ts)和[登录页](../../../../../whim-vue/src/views/login/hooks/useLogin.ts)。
:::

## 在业务模块中接入

如果你要给另一套账号加上两步验证，可以参考系统账号的 [AuthServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/AuthServiceImpl.java)。**组件负责生成密钥和校验动态码、恢复码，账号服务负责保存绑定、处理登录会话。**

| 什么时候调用 | 组件提供的方法 | 账号服务接下来做什么 |
| --- | --- | --- |
| 用户申请绑定 | `startEnrollment` | 把扫码资料和恢复码交给本人 |
| 用户确认绑定 | `verifyEnrollment` | 保存绑定记录，调用 `clearEnrollment` 清理申请 |
| 用户再次登录 | `verifyCode` | 记录已用的时间段，再让用户登录 |

### 引入组件

在业务模块的 `pom.xml` 里加上依赖。`whim-system` 已经引入过了。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-authenticator</artifactId>
</dependency>
```

组件用 Redis 暂存绑定申请。确认 Redis 可用后，在带有 `@RequiredArgsConstructor` 的账号服务中注入 [TotpVerificationService](../../../../../whim-framework/whim-authenticator/src/main/java/com/whim/authenticator/totp/TotpVerificationService.java)。项目的[自动配置](../../../../../whim-framework/whim-authenticator/src/main/java/com/whim/authenticator/config/AuthenticatorAutoConfiguration.java)已经注册了这个 Bean。

```java
private final TotpVerificationService totpVerification;
```

### 申请绑定，生成二维码

在 `startTwoFactorSetup` 里，账号服务先查出当前登录用户 `user`，核对密码，确认这个账号还没有绑定验证器。接着调用 `startEnrollment` 生成绑定资料。

```java
TotpEnrollment enrollment = totpVerification.startEnrollment(
        user.getId(), user.getPassword());
```

第二个参数叫 `accountVersion`。系统账号用数据库里的密码哈希来表示这个版本。这样，用户在扫码期间改了密码，旧的绑定申请就会失效。密码哈希只在服务端使用。

[TotpEnrollment](../../../../../whim-framework/whim-authenticator/src/main/java/com/whim/authenticator/totp/TotpEnrollment.java) 里有三个值，页面这样处理。

- `secret` 用来生成二维码。前端调用 [getEnrollmentUri](../../../../../whim-vue/src/utils/authentication.ts) 把用户名和密钥拼成验证器能识别的地址，再交给[二维码组件](../../../../../whim-vue/src/views/profile/ProfileSecuritySettings.vue)显示。
- `recoveryCode` 是一次性恢复码，只在这次绑定时展示给本人。
- `setupId` 是申请编号，留在弹窗里，下一步确认绑定时要用。

每个账号只保留最近一次申请，有效期 10 分钟。重新申请后要扫新的二维码。如果两套账号共用同一个 Redis 库和键前缀，注意区分用户 ID。组件按 `userId` 保存申请，ID 相同会覆盖对方的申请。

### 确认绑定，保存凭据

用户扫码后，页面把 `setupId` 和第一组动态码 `code` 交给后台。下面的 `parameter` 就是接收这两个字段的 [TwoFactorConfirmDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/auth/TwoFactorConfirmDTO.java)。

```java
TotpCredential credential = totpVerification.verifyEnrollment(
        user.getId(), user.getPassword(), parameter.getSetupId(), parameter.getCode());
```

前一步的 `TotpEnrollment` 是给页面看的，**这一步的 `TotpCredential` 要保存到数据库**。系统账号在 `saveEnrollment` 里把它和用户 ID 一起写入 [sys_user_two_factor](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/entity/SysUserTwoFactor.java) 表。

| 字段 | 保存的内容 | 用途 |
| --- | --- | --- |
| `encryptedSecret` | 加密后的验证器密钥 | 校验以后的动态码 |
| `lastStep` | 上一次验证通过的时间段编号 | 防止同一组动态码被重复使用 |
| `recoveryHash` | 恢复码的摘要 | 丢失手机时核对恢复码 |

写入成功后调用 `totpVerification.clearEnrollment(userId)` 清掉 Redis 里的申请。事务提交后，系统让这个账号的旧会话失效。

::: details 查看系统账号保存绑定的代码

下面摘自 `AuthServiceImpl.saveEnrollment`。账号服务通过构造器注入 [ISysUserTwoFactorService](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/ISysUserTwoFactorService.java)，用 `userTwoFactorService.save(binding)` 保存绑定。`userId` 来自当前登录账号，`credential` 是上一步的校验结果。

```java
SysUserTwoFactor binding = new SysUserTwoFactor();
binding.setUserId(userId);
binding.setEncryptedSecret(credential.getEncryptedSecret());
binding.setRecoveryHash(credential.getRecoveryHash());
binding.setLastStep(credential.getLastStep());
if (!userTwoFactorService.save(binding)) {
    throw new ServiceException("保存两步验证绑定失败");
}
noticeService.addSystemMessages(Set.of(userId), "已开启两步验证", "你的账号已绑定验证器，今后登录时需要输入动态码。");
totpVerification.clearEnrollment(userId);
authenticationSession.kickoutAfterCommit(AuthUserType.SYSTEM, Set.of(userId));
```
:::

### 登录时校验动态码

用户通过密码校验后，账号服务取出之前保存的绑定记录 `binding`。这次只需要用户输入手机上的 6 位数字。

```java
long step = totpVerification.verifyCode(
        binding.getUserId(),
        binding.getEncryptedSecret(),
        binding.getLastStep(),
        code);
```

`verifyCode` 成功时返回本次动态码所属的时间段编号。动态码错误或已用过时，会抛出 `LoginCodeMismatchException`。

**登录验证通过后，要把返回的 `step` 写回 `lastStep`。** 为了容纳手机和服务器之间的时钟偏差，组件会检查当前时间段和前后各一个时间段，但只接受比 `lastStep` 更新的动态码。

系统账号在同一个事务里锁定用户、读取绑定、校验并更新 `lastStep`。这样两台设备同时提交同一组数字，也只有一次能通过。

## 手机丢了，怎么用恢复码

在登录页输入账号和密码，到了填写动态码那一步，切换到恢复码，填入绑定时保存的 32 位恢复码。验证通过后，系统会解除旧绑定，让所有设备退出。用户需要重新登录，再绑定新手机。

动态码和恢复码共用一个 `code` 字段。系统账号在 `verifySecondFactor` 里先用 [RecoveryCodes](../../../../../whim-framework/whim-authenticator/src/main/java/com/whim/authenticator/recovery/RecoveryCodes.java) 判断用户提交的是哪一种。

```java
boolean recovered = RecoveryCodes.verifyIfRecoveryCode(code, binding.getRecoveryHash());
```

- 输入 6 位动态码时返回 `false`，继续调用 `verifyCode`。
- 输入正确的 32 位恢复码时返回 `true`，由账号服务解除绑定。旧绑定删除后，这份恢复码也就失效了。
- 输入的是 32 位恢复码但内容不匹配时，抛出 `LoginCodeMismatchException`，保留原绑定。

如果旧手机还能用，在个人资料里点「关闭验证」，输入当前密码和动态码就可以解绑。手机和恢复码都丢了，超级管理员可以在[用户管理 → 账号安全 → 两步验证](../../../../../whim-vue/src/views/system/user/AccountSecurityForm.vue)里重置其他用户的绑定。

## 配置

```yaml
whim:
  two-factor:
    key-file: ./data/keys/two-factor.key
  security:
    require-admin-two-factor: false
    challenge-seconds: 180
```

`key-file` 指定主密钥文件的位置。组件用它加密每个账号的验证器密钥。首次加解密时，如果文件不存在，组件会自动创建。**迁移服务器时，除了数据库，还要带上原来的密钥文件。** 换了密钥，已有账号的验证器密文就解不开了。多实例部署要共用同一份密钥。

另外两项由系统登录服务读取。

- `require-admin-two-factor` 决定是否强制超级管理员绑定验证器。[默认配置](../../../../../whim-start/src/main/resources/application.yml) 为 `false`，[生产环境](../../../../../whim-start/src/main/resources/application-prod.yml) 为 `true`。已绑定账号登录时始终需要两步验证。
- `challenge-seconds` 决定登录页拿到 `challengeId` 后还有多久可以提交，默认 180 秒。个人资料页申请绑定用的是 `setupId`，有效期仍是 10 分钟。
