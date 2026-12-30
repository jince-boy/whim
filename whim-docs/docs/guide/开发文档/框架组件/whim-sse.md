---
description: 用 SseEventPublisher 给指定系统用户推送事件或广播，复用后台订阅刷新页面，配置心跳、连接上限和跨实例推送。
---

# whim-sse

`whim-sse` 让后端主动通知已登录的系统用户。公告发布后，可以让所有在线用户刷新铃铛。个人报表生成后，只提醒报表所属用户，在他打开的每个页面上刷新列表。

| 需求 | 使用方式 |
| --- | --- |
| 提醒一个人、几个收件人或所有在线用户 | [定向推送与广播](#定向推送与广播) |
| 在后台页面接收事件，断线后恢复显示 | [前端订阅事件](#前端订阅事件)、[内置事件与页面刷新](#内置事件与页面刷新) |
| 新增报表完成提醒，避免事务回滚时误报 | [新增业务事件](#新增业务事件) |
| 调整连接数、心跳和队列，排查页面收不到事件 | [配置与集群推送](#配置与集群推送)、[连接与会话](#连接与会话) |

## 引入模块

在发布事件的业务模块 `pom.xml` 中加入依赖。[whim-system](../../../../../whim-modules/whim-system/pom.xml)、[whim-plugin](../../../../../whim-modules/whim-plugin/pom.xml) 和 [whim-start](../../../../../whim-start/pom.xml) 已经引入。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-sse</artifactId>
</dependency>
```

[SseAutoConfiguration](../../../../../whim-framework/whim-sse/src/main/java/com/whim/sse/config/SseAutoConfiguration.java) 在 Servlet 应用中默认注册 `SseEventPublisher` 和 `SseConnectionRegistry`。主应用的 [SseController](../../../../../whim-start/src/main/java/com/whim/controller/system/SseController.java) 已提供订阅接口。新业务可直接沿用该接口，只需约定事件名及页面收到事件后要更新的内容。

## 定向推送与广播

在使用 `@RequiredArgsConstructor` 的服务或监听器中注入 [SseEventPublisher](../../../../../whim-framework/whim-sse/src/main/java/com/whim/sse/SseEventPublisher.java)。以下两次调用分别演示两种接收范围，实际按业务选一种。

```java
import com.whim.sse.SseEventPublisher;
import java.util.Map;
```

```java
private final SseEventPublisher publisher;
```

```java
// 报表已经生成，recipientId 来自服务端保存的报表归属信息。
publisher.sendToUser(recipientId, "report.ready", Map.of());

// 公开公告已发布，所有在线用户都可以刷新公告列表。
publisher.broadcast("noticeChanged", Map.of());
```

| 方法 | 返回类型 | 作用 |
| --- | --- | --- |
| `sendToUser(Long userId, String eventName, Object data)` | `void` | 投递给该系统用户的全部有效连接。`userId` 不能为空，用户离线时没有接收者 |
| `broadcast(String eventName, Object data)` | `void` | 投递给当前范围内的所有在线系统用户，不按角色或部门筛选 |
| `checkUserSessions(UserSessionRevokedEvent event)` | `void` | Spring 自动监听系统账号的会话撤销事件，通知该用户的每条连接重新校验会话。业务发送消息时无需调用 |

- `eventName` 长度为 1 到 64 个字符，首字符为英文字母，后面可用英文字母、数字、点、下划线和连字符。名称非法会抛出 `IllegalArgumentException`。保留 `checkSessionValidity` 和 `sessionInvalidated` 供会话管理使用。
- `data` 交给 `JsonMapper` 序列化，直接传对象即可。上面的 `Map.of()` 在事件流中对应 `{}`。如果传入已编码的 JSON 字符串，接收方会得到一个带引号的字符串值。
- 推送成功只表示已执行发布操作。接口没有送达回执，断线期间的事件不会自动补发。需要离线可见、已读状态或历史记录时，先保存业务数据，页面打开和重连时重新查询。查询接口仍需校验访问权限。

### 指定多个收件人

[公告服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysNoticeServiceImpl.java) 在事务中发布 [NoticeChangedEvent](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/event/NoticeChangedEvent.java)。[NoticeEventListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/NoticeEventListener.java) 只在事务提交后通知用户，收件范围由业务事件的 `recipientIds` 决定。

| `recipientIds` | 项目中的写法 | 实际效果 |
| --- | --- | --- |
| `null` | `new NoticeChangedEvent(null, NoticeChangedEvent.NOTICE_CHANGED)` | 公开公告变更，调用一次 `broadcast` |
| 非空集合 | `new NoticeChangedEvent(Set.copyOf(recipientIds), NoticeChangedEvent.SYSTEM_MESSAGE)` | 收件人去重后逐人调用 `sendToUser`，单个用户投递失败不影响其他人 |
| 单个用户 | `new NoticeChangedEvent(Set.of(userId), NoticeChangedEvent.NOTICE_READ)` | 只刷新该用户的各个页面 |
| 空集合 | `new NoticeChangedEvent(Set.of(), NoticeChangedEvent.SYSTEM_MESSAGE)` | 无人接收。筛选结果为空时不要传 `null`，否则会广播 |

## 前端订阅事件

管理后台的[顶部导航](../../../../../whim-vue/src/layout/components/header/index.vue)已经挂载了 [NoticeBell](../../../../../whim-vue/src/views/system/notice/components/NoticeBell.vue)。铃铛通过 [useNoticeInbox](../../../../../whim-vue/src/views/system/notice/hooks/useNoticeInbox.ts) 为当前标签页建立订阅。给后台新增业务事件时，直接[复用这条连接](#在管理后台接收报表完成事件)，每个页面只注册自己的监听器。

### 订阅地址与响应

[SseController](../../../../../whim-start/src/main/java/com/whim/controller/system/SseController.java) 提供 `GET /system/sse/subscribe`。接口要求系统账号已登录，用户身份取自当前会话。请求无需传用户 ID、事件名或请求体。

```http
GET /system/sse/subscribe HTTP/1.1
Authorization: <tokenType> <token>
Accept: text/event-stream, application/json
```

成功时返回 `200`，响应头包含 `Content-Type: text/event-stream`、`Cache-Control: no-store` 和 `X-Accel-Buffering: no`。连接保持打开，每条事件以空行结束。例如，报表生成后，浏览器会收到以下内容。

```text
event:report.ready
data:{}

```

流中的 `:connected` 和 `:heartbeat` 是 SSE 注释，不会触发业务回调。

### 订阅函数

[subscribeSystemEvents](../../../../../whim-vue/src/api/index.ts) 使用 `@microsoft/fetch-event-source`，自动拼接 `VITE_API_BASE_URL` 和订阅路径，从登录状态读取 `Authorization` 请求头。切到后台标签页时仍保持连接。

| 参数 | 类型 | 用法 |
| --- | --- | --- |
| `signal` | `AbortSignal` | 传入 `AbortController.signal`。调用 `controller.abort()` 关闭连接并停止重试 |
| `onConnected` | `() => void` | 首次连接和每次重连成功时调用。此时重新查询业务状态，补齐断线期间的变化 |
| `onEvent` | `(name: string) => void` | 接收普通业务事件的名称。会话失效和两类插件事件由封装单独处理 |

返回值为 `Promise<void>`。没有令牌或信号已取消时直接返回。订阅期间 Promise 保持等待，订阅结束后封装会捕获连接异常。使用 `void subscribeSystemEvents(...)` 启动订阅，首屏数据独立查询。

### 独立布局建立与清理连接

只有在当前布局没有挂载铃铛、也没有其他订阅入口时，才需要自行建连。在布局的 `setup` 中调用一次下面的组合函数，传入已有的报表查询函数。查询函数接收取消信号，负责更新列表和处理请求错误。

```ts
import { watch } from 'vue'
import { subscribeSystemEvents } from '@/api'
import { useAuthStore } from '@/stores/modules/auth'

export function useReportEvents(loadReports: (signal: AbortSignal) => Promise<void>) {
  const auth = useAuthStore()
  watch(
    () => auth.token,
    (token, _, onCleanup) => {
      if (!token) return
      const controller = new AbortController()
      const { signal } = controller
      onCleanup(() => controller.abort())

      const refresh = () => {
        if (!signal.aborted) void loadReports(signal)
      }
      refresh()
      void subscribeSystemEvents(signal, refresh, (name) => {
        if (name === 'report.ready') refresh()
      })
    },
    { immediate: true, flush: 'sync' },
  )
}
```

登录令牌变化、退出登录或布局卸载时，`watch` 的清理函数会取消旧订阅。首屏查询与首次连接成功可能接连触发，可参考 `useNoticeInbox` 合并相邻的刷新请求，并丢弃旧请求的返回值。

### 连接失败与重试

| 情况 | 前端处理 |
| --- | --- |
| 网络异常、事件流结束、`429` 或 `5xx` | 依次等待 1、2、4、8、16、30 秒再连接，之后每次等待 30 秒。连接成功后重置为 1 秒 |
| `401` 或 `sessionInvalidated` | 停止重试，交给统一的登录失效处理。`401` 会尝试读取响应中的 `message` |
| `403`、`404` 或成功响应的类型不是 `text/event-stream` | 停止重试。页面仍可通过普通查询接口获取最新数据 |
| 调用 `abort()` | 取消当前订阅和待执行的重试 |

## 内置事件与页面刷新

[NoticeEventListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/NoticeEventListener.java) 在事务提交后发送通知。通知只携带 `{}`，前端重新查询消息盒子和已打开的历史列表。`useNoticeInbox` 会将 100 毫秒内的多次刷新合并为一次。

| 事件名 | 接收范围与数据 | 当前页面行为 |
| --- | --- | --- |
| `noticeChanged` | 广播公开通知公告变更，`{}` | 刷新收件箱，若已打开详情，再检查正文版本 |
| `noticeRead` | 已读状态变化的账号，`{}` | 同步该账号各标签页的未读数和列表 |
| `systemMessage` | 指定收件人，`{}` | 刷新收件箱，显示新消息 |
| `systemMessagesCleared` | 清空系统消息的账号，`{}` | 刷新收件箱。当前分类为系统消息时回到第一页，并检查打开的详情 |
| `plugin.changed` | 广播插件变更，包含 `digest` | 匹配当前插件版本后，重新查询工作区并核对版本和授权 |
| `plugin.message` | 当前操作插件的账号，包含 `digest`、`message` | 匹配当前插件版本后，显示插件名称和纯文本消息 |
| `sessionInvalidated` | 会话失效的连接，`{}` | 触发登录失效处理 |

两类插件事件通过 `window.dispatchEvent` 按原名分发为 `CustomEvent`。`detail` 保存原始 JSON 字符串。[usePluginPage](../../../../../whim-vue/src/views/plugin/workspace/hooks/usePluginPage.ts) 注册监听器后，解析 `detail` 并比对 `digest` 与当前工作区的 `revision`。解析失败或版本不匹配时忽略该消息。

### 在管理后台接收报表完成事件

假设后端向报表所属用户发送 `report.ready`。在 `useNoticeInbox` 现有的 `subscribeSystemEvents` 调用中替换两个回调，保留原有的订阅清理逻辑。`system.connected` 是示例新增的浏览器本地事件，供页面在连接恢复时刷新。

```ts
void subscribeSystemEvents(
  controller.signal,
  () => {
    if (controller.signal.aborted) return
    scheduleRefresh(true)
    window.dispatchEvent(new Event('system.connected'))
  },
  (name) => {
    if (name === 'report.ready') {
      window.dispatchEvent(new Event(name))
      return
    }
    if (name === 'systemMessagesCleared') {
      if (category.value === 3) page.value = 1
      scheduleRefresh(category.value === 3)
      return
    }
    if (name === 'noticeChanged' || name === 'noticeRead' || name === 'systemMessage')
      scheduleRefresh(name === 'noticeChanged')
  },
)
```

在报表页面的 `setup` 中调用 `useReportRefresh(loadReports)`，传入已有的列表查询函数。页面先注册监听器，再主动查询一次。即使报表在页面打开前就已生成，第一次查询也能拿到结果。

```ts
import { onMounted, onUnmounted } from 'vue'

function useReportRefresh(loadReports: () => Promise<void>) {
  const controller = new AbortController()
  const { signal } = controller
  const refresh = () => void loadReports()

  onMounted(() => {
    window.addEventListener('report.ready', refresh, { signal })
    window.addEventListener('system.connected', refresh, { signal })
    refresh()
  })
  onUnmounted(() => controller.abort())
}
```

这里的 `abort()` 只移除当前页面的两个监听器，铃铛和其他页面继续接收事件。

### 读取事件数据

如果后续要从 `data` 读取报表 ID，可将 `subscribeSystemEvents` 的第三个参数改为 `onEvent: (name: string, data: string) => void`，并把 `onmessage` 末尾的调用改为 `if (event.event) onEvent(event.event, event.data)`。保留前面的会话和插件分支。

随后将报表回调参数改为 `(name, data)`，用下面的分支转发原始内容，保留后面的公告处理逻辑。

```ts
if (name === 'report.ready') {
  window.dispatchEvent(new CustomEvent(name, { detail: data }))
  return
}
```

页面可参考 `usePluginPage` 在 `try/catch` 中解析 `event.detail`，校验字段后再调用详情接口。当前示例发送的 `{}` 没有报表 ID，直接刷新列表即可。

## 新增业务事件

以 `report.ready` 为例。假设报表模块已经能保存生成结果和查询列表，要求报表所属用户在提交后立即看到新记录。下面是新增业务的示例，项目内的现成实现可对照[公告监听器](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/NoticeEventListener.java)。

**在报表模块定义事件**。在 `com.whim.report.event` 包中新增 `ReportReadyEvent.java`，只保存服务端确认的接收人 ID。

```java
package com.whim.report.event;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * @author Jince
 * @date 2026/12/30
 * @description 报表生成结果已写入，等待事务提交后通知所属用户。
 */
@Getter
@RequiredArgsConstructor
public class ReportReadyEvent {
    private final Long recipientId;
}
```

**在保存结果的事务中发布事件**。在报表服务中通过 `@RequiredArgsConstructor` 注入 Spring 的 `ApplicationEventPublisher`。保存成功后，在同一个事务方法内用记录的所有者 ID 发布事件。

```java
import com.whim.report.event.ReportReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
```

```java
private final ApplicationEventPublisher events;
```

```java
events.publishEvent(new ReportReadyEvent(recipientId));
```

**提交成功后推送**。在 `com.whim.report.listener` 包中新增 `ReportReadyListener.java`。`@TransactionalEventListener` 默认只在事务提交成功后运行。若写入回滚或发布时没有活动事务，下面的监听器都不会执行。

```java
package com.whim.report.listener;

import com.whim.report.event.ReportReadyEvent;
import com.whim.sse.SseEventPublisher;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * @author Jince
 * @date 2026/12/30
 * @description 在报表提交后提醒所属用户刷新列表。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnBooleanProperty(prefix = "whim.sse", name = "enabled", matchIfMissing = true)
public class ReportReadyListener {
    private final SseEventPublisher publisher;

    /**
     * 通知报表所属用户的在线页面。
     *
     * @param event 已提交的报表生成事件
     */
    @TransactionalEventListener
    public void notifyReportReady(ReportReadyEvent event) {
        try {
            publisher.sendToUser(event.getRecipientId(), "report.ready", Map.of());
        } catch (RuntimeException exception) {
            // 结果已经提交，提醒失败时用户仍可重新查询报表。
            log.warn("报表已生成，实时提醒发送失败，用户ID={}", event.getRecipientId(), exception);
        }
    }
}
```

**在页面刷新列表**。按[管理后台的接收示例](#在管理后台接收报表完成事件)处理 `report.ready`。报表记录由原有列表接口返回，前端无需从推送内容拼装一行记录。

如果后台任务在事务已经完成后才拿到执行结果，可以直接在确认提交成功后调用 `sendToUser`。服务还需要在关闭 SSE 时运行的，可参考 [PluginReleaseCoordinator](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/lifecycle/PluginReleaseCoordinator.java)，注入 `ObjectProvider<SseEventPublisher>`，通过 `ifAvailable` 发送。

## 配置与集群推送

主应用的 [application.yml](../../../../../whim-start/src/main/resources/application.yml) 已启用单实例推送。同一环境运行多个实例时，将 `cluster-enabled` 改为 `true`，所有实例共用 Redis 和同一个主题。

```yaml
whim:
  sse:
    enabled: true
    cluster-enabled: false
    cluster-topic: ${spring.application.name}:${spring.profiles.active}:sse:system:events
    heartbeat-seconds: 25
    max-connections-per-user: 12
    queue-capacity: 64
```

| `whim.sse` 下的配置项 | [模块默认值](../../../../../whim-framework/whim-sse/src/main/java/com/whim/sse/config/SseProperties.java) | 作用 |
| --- | --- | --- |
| `enabled` | `true` | 关闭后不注册发布器、连接管理器、主应用订阅接口和公告推送监听器 |
| `cluster-enabled` | `false` | 关闭时只投递到本实例。开启后通过 Redisson 的 `RTopic` 跨实例传递 |
| `cluster-topic` | `whim:sse:system:events` | 不能为空白。主应用按应用名和环境覆盖，开发环境通常为 `whim:dev:sse:system:events` |
| `heartbeat-seconds` | `25` | 等待下一条事件的最长秒数，至少 1 秒。空闲到期后发送心跳注释 |
| `max-connections-per-user` | `12` | 每个用户在每个实例上的连接数上限，至少 1 条。超过后新订阅返回 `429` |
| `queue-capacity` | `64` | 每条连接最多等待发送的事件数，至少 1 条。队列满时关闭该慢连接 |

例如用户连到实例 A，报表任务跑在实例 B。默认配置下，B 找不到 A 上的连接。开启集群推送后，B 将事件发布到 Redis，A 和 B 的订阅回调各自向本机连接投递。B 也会收到自己的发布，无须再手动投递一次。

集群推送需要现有的 `RedissonClient`，可通过 [whim-redis](./whim-redis.md#引入模块) 提供。若设置了 `redisson.key-prefix`，各实例的前缀也要一致。不同应用或环境应使用不同的实际主题名。跨实例推送同样没有历史回放。

## 连接与会话

[SseConnectionRegistry](../../../../../whim-framework/whim-sse/src/main/java/com/whim/sse/SseConnectionRegistry.java) 由控制器和 Spring 容器调用。新业务沿用系统订阅接口时，无需自行保存 `SseEmitter`。

| 方法 | 返回类型 | 使用位置 |
| --- | --- | --- |
| `subscribe(Long userId, BooleanSupplier sessionValid)` | `SseEmitter` | [SseController](../../../../../whim-start/src/main/java/com/whim/controller/system/SseController.java) 传入当前用户的 `getUserId()` 与 `getSessionValidityCheck()`，每条连接独立校验 |
| `close()` | `void` | 应用上下文关闭时终止本实例全部连接，之后拒绝新订阅。单个页面退出时使用前端的 `abort()` |

每条连接使用一个虚拟线程写入事件。建立连接、发送事件和空闲心跳前都会检查该条连接对应的会话。收到系统账号撤销通知时，内部事件 `checkSessionValidity` 会唤醒检查。有效连接继续使用，失效连接收到 `sessionInvalidated` 后关闭。内部检查事件不会传给浏览器。

| 现象 | 优先检查 |
| --- | --- |
| 请求成功但事件很久才集中出现 | 检查反向代理是否缓冲响应。让代理按流转发，读取超时留出超过心跳间隔的余量 |
| 打开多个标签页后出现 `429` | 检查是否同时由布局和页面建连、退出时是否取消订阅。连接上限按用户和实例计算 |
| 单实例能收到，多实例偶尔遗漏 | 核对发布端和订阅端的集群开关、Redis 地址、主题名和前缀 |
| 只有个别用户的连接频繁重建 | 检查网络、事件频率和单条数据大小。慢连接队列满时会断开，重连后应重新查询 |
