---
description: 使用 Spring Cache、CacheUtils 和 RedisUtils 缓存查询结果、操作集合、计数与限流，配置过期时间、本地缓存和 Lock4j 分布式锁。
---

# whim-redis

`whim-redis` 提供 Spring 方法缓存、Redis 数据结构操作和分布式锁。以报表为例，缓存报表分类用 `@Cacheable`，临时保存导出进度用 `RedisUtils`，避免多个实例同时生成同一份报表用 `@Lock4j`。

| 需求 | 入口 |
| --- | --- |
| 缓存查询结果，增删改时更新或清理缓存 | [Spring Cache 与 CacheUtils](#spring-cache-与-cacheutils) |
| 设置有效期、空闲时间、最大条数，关闭本地缓存 | [缓存名称与过期时间](#缓存名称与过期时间)、[本地缓存与事务](#本地缓存与事务) |
| 保存临时对象、取出后删除、设置有效期 | [RedisUtils](#redisutils-直接操作-redis)、[有效期与服务器时间](#有效期与服务器时间) |
| 操作列表、去重集合、按字段更新对象 | [List](#list-按顺序追加)、[Set](#set-合并与去重)、[Map](#map-按字段读写) |
| 统计次数、控制调用频率、分发消息 | [原子计数与批处理](#原子计数与批处理)、[限流](#限流)、[发布与订阅消息](#发布与订阅消息) |
| 监听键过期、扫描和清理一组键 | [监听键过期](#监听键过期)、[查找与删除键](#查找与删除键) |
| 保护并发写入、允许同时读取 | [分布式锁](#分布式锁)、[读写锁](#读写锁) |
| 设置键前缀、连接池、集群读写策略 | [Redisson 配置](#redisson-配置) |

## 引入模块

[系统模块](../../../../../whim-modules/whim-system/pom.xml)和[插件模块](../../../../../whim-modules/whim-plugin/pom.xml)已引入依赖。其他业务模块在自己的 `pom.xml` 中添加以下依赖，版本由根 POM 管理。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-redis</artifactId>
</dependency>
```

主应用从 `spring.data.redis` 读取 Redis 连接信息。[开发环境](../../../../../whim-start/src/main/resources/application-dev.yml)的 `REDIS_HOST` 默认是 `127.0.0.1`，[生产环境](../../../../../whim-start/src/main/resources/application-prod.yml)要求提供 `REDIS_HOST`。两者的 `REDIS_PORT` 默认是 `6379`，`REDIS_DB` 默认是 `0`。连接可用且 Spring 容器初始化完成后，就能在业务方法中读写 Redis。

```java
import com.whim.redis.utils.RedisUtils;
import java.time.Duration;
```

```java
String progressKey = "report:progress:101";
RedisUtils.setCacheObject(progressKey, 80, Duration.ofMinutes(10));
Integer progress = RedisUtils.getCacheObject(progressKey);
```

刚写入时 `progress` 为 `80`，10 分钟后键过期，再读取返回 `null`。把 `101` 换成当前任务 ID，即可区分不同任务。

`RedisUtils` 按 Redis 键直接操作。`CacheUtils` 和缓存注解通过「缓存名称 + 条目键」管理查询结果。比如清理某种字典的列表要调用 `CacheUtils.evict(CacheKeys.SYS_DICT, type)`，直接删除名为 `sys_dict` 的 Redis 键会影响整个字典缓存，还会绕过本地缓存失效通知。

## Spring Cache 与 CacheUtils

缓存查询结果时，把 `@Cacheable` 标在 Service 的公开方法上。写操作能直接返回新值时用 `@CachePut`，需要下次查询重新加载时用 `@CacheEvict`。如果旧键要从数据库记录中取，或一次要清理多个缓存，方法内可以直接调用 [CacheUtils](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/utils/CacheUtils.java)。

有 `RedissonClient` 时，[CacheAutoConfiguration](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/config/CacheAutoConfiguration.java) 启用 Spring Cache，未提供其他 `CacheManager` 时创建 `EnhancedSpringCacheManager`。`CacheUtils.Initializer` 会把 Spring 管理的 `CacheManager` 交给工具类，注解与工具类默认读写同一份缓存。

### 字典查询和更新

字典类型和字典项都用类型编码 `type` 作为键，通过 [CacheKeys](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/constant/CacheKeys.java) 中的两个缓存名称区分返回值。

| 缓存名称 | 查询方法 | 缓存的值 |
| --- | --- | --- |
| `CacheKeys.SYS_DICT_TYPE`（`sys_dict_type`） | [getDictTypeByType](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysDictTypeServiceImpl.java) | `SysDictTypeVO`，查不到时跳过写入 |
| `CacheKeys.SYS_DICT`（`sys_dict`） | [getDictDataByType](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysDictDataServiceImpl.java) | 按排序值、主键升序排列的 `List<SysDictDataVO>`，查询结果为空列表时跳过写入 |

下面是这两个 Service 在各自方法上使用的注解。`#type` 取方法参数，`#sysDictDataAddDTO.type` 取 DTO 的字段，`#result` 取方法返回值。通过 Spring 注入的 Service 调用这些方法，类内用 `this` 调用自身方法会绕过缓存代理。

```java
import com.whim.core.constant.CacheKeys;
import com.whim.redis.utils.CacheUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
```

```java
// getDictTypeByType
@Cacheable(cacheNames = CacheKeys.SYS_DICT_TYPE, key = "#type", unless = "#result==null")

// getDictDataByType
@Cacheable(cacheNames = CacheKeys.SYS_DICT, key = "#type", unless = "#result.isEmpty()")

// addDictType
@CachePut(cacheNames = CacheKeys.SYS_DICT, key = "#sysDictTypeAddDTO.type")

// updateDictType
@CachePut(cacheNames = CacheKeys.SYS_DICT, key = "#sysDictTypeUpdateDTO.type")

// addDictData
@CacheEvict(cacheNames = CacheKeys.SYS_DICT, key = "#sysDictDataAddDTO.type")

// updateDictData
@CacheEvict(cacheNames = CacheKeys.SYS_DICT, key = "#sysDictDataUpdateDTO.type")

// deleteDictData
@CacheEvict(cacheNames = CacheKeys.SYS_DICT, allEntries = true)
```

- **新增字典类型**时，`@CachePut` 总会执行方法，并把返回的空列表写入 `SYS_DICT`。查询方法的 `unless` 只控制该次查询是否写入，已缓存的空列表仍能命中。
- **新增或修改字典项**后，按类型编码删除列表缓存。下次查询重新加载。批量删除只传字典项 ID，可能涉及多个类型，因此清空 `SYS_DICT`，保留 `SYS_DICT_TYPE`。
- **修改字典类型**时，请求中只有修改后的编码。`updateDictType` 用原记录中的编码清理旧缓存，再由 `@CachePut` 把最新列表写到修改后的编码下。

```java
CacheUtils.evict(CacheKeys.SYS_DICT, oldSysDictType.getType());
CacheUtils.evict(CacheKeys.SYS_DICT_TYPE, oldSysDictType.getType());
```

### 直接读写缓存

下面用一个独立的商品名称缓存演示读写。示例放在无事务的方法中，`clear` 会清空该缓存内的全部商品，业务中单件商品改名只需调用 `evict` 或 `put`。

```java
import com.whim.redis.utils.CacheUtils;
import org.springframework.cache.CacheManager;
```

```java
String cacheName = "product_name#10m#2m#1000#1";
String key = "product:42";

CacheUtils.put(cacheName, key, "无线键盘");
String name = CacheUtils.get(cacheName, key, String.class);
String sameName = CacheUtils.get(cacheName, key);

CacheUtils.evict(cacheName, key);
String missing = CacheUtils.get(cacheName, key, String.class); // null
CacheUtils.clear(cacheName);
```

| CacheUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `get(String cacheName, String key)` | `T` | 按键读取，未命中返回 `null`。调用方需知道实际值类型 |
| `get(String cacheName, String key, Class<T> type)` | `T` | 按指定类型读取，未命中返回 `null`。默认实现遇到非空值类型不匹配时抛出 `IllegalStateException` |
| `put(String cacheName, String key, Object value)` | `void` | 写入或替换一个键的值 |
| `evict(String cacheName, String key)` | `void` | 删除指定键 |
| `clear(String cacheName)` | `void` | 清空指定缓存，其他缓存保留 |
| `getCacheManager()` | `CacheManager` | 获取当前管理器。未初始化时抛出 `IllegalStateException` |
| `setCacheManager(CacheManager cacheManager)` | `void` | 设置工具类共享的管理器，传入 `null` 会抛出 `NullPointerException` |
| `resetCacheManager()` | `void` | 移除工具类持有的管理器引用，已存储的数据保留 |

Spring 应用中可通过 `CacheUtils.getCacheManager().getCacheNames()` 查看已创建的缓存。只有自行管理工具类生命周期时才需要设置和重置引用。下面的 `configuredManager` 是调用方已配置好的 `CacheManager`。替换静态引用不会改变 Spring 缓存注解使用的 Bean，业务请求中不要调用这两个方法。

```java
CacheUtils.setCacheManager(configuredManager);
try {
    CacheManager manager = CacheUtils.getCacheManager();
    return manager.getCacheNames();
} finally {
    CacheUtils.resetCacheManager();
}
```

## 缓存名称与过期时间

[EnhancedSpringCacheManager](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/manager/EnhancedSpringCacheManager.java) 按 `缓存名#TTL#MaxIdle#MaxSize#本地开关` 解析缓存策略。后缀可以从右边省略，保留后面的参数时用 `0s` 或 `0` 占位。例如 `product_name#10m#2m#1000#1` 表示以下配置。

| 位置 | 示例 | 含义 |
| --- | --- | --- |
| 缓存名 | `product_name` | 同一类数据共用的逻辑名称，也是传给 Redisson 的 Map 名称 |
| TTL | `10m` | 每条记录写入后 10 分钟过期。读取不会延长此期限 |
| MaxIdle | `2m` | 记录连续 2 分钟未在 Redis 中被访问就过期，与 TTL 中先到的限制生效 |
| MaxSize | `1000` | Redis 中该缓存最多存储的条目数，`0` 表示不设置容量上限 |
| 本地开关 | `1` | 允许使用本地缓存，省略时也允许。填 `0` 只用 Redis |

时间由 Spring Boot 的 `DurationStyle` 解析，建议明确写单位，如 `30s`、`10m`、`1h`。未预设其他策略时，TTL、MaxIdle、MaxSize 默认都为零，管理器使用 `RMap`。三项中任意一项大于零就使用 `RMapCache`。

| 需要的策略 | 缓存名称示例 |
| --- | --- |
| Redis 不设置过期和容量限制，保留本地缓存 | `sys_dict` |
| Redis 写入后 1 小时过期，其余用默认值 | `product_category#1h` |
| Redis 写入后 30 秒过期，关闭本地缓存 | `stock_summary#30s#0s#0#0` |

新增缓存时，把完整名称定义为常量，查询、更新、删除以及手动清理共用这个常量。管理器按第一个 `#` 前的名称复用缓存，并逐字比较完整声明。同一个管理器中混用 `product_category#1h`、`product_category#60m` 或 `product_category` 会抛出 `IllegalStateException`。

建议注解和 `CacheUtils` 统一使用字符串键。开启本地缓存后，字符串、数字、布尔值、字符、枚举、`UUID`、`Class` 和 Spring `SimpleKey` 会转成字符串，数字 `42` 与字符串 `"42"` 会指向同一条记录。传入 DTO 时用 `key = "#query.type"` 选取字段，直接把 DTO 当键会抛出 `IllegalArgumentException`。查询结果依赖用户或权限范围时，键也要区分这些条件，避免不同用户命中同一份数据。

## 本地缓存与事务

### 配置 Caffeine

[CaffeineProperties](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/config/properties/CaffeineProperties.java) 的默认值如下。`enabled` 控制整个应用的本地缓存。只有全局启用、缓存名称允许使用本地缓存且管理器已订阅失效主题时，该缓存才会使用 Caffeine。

```yaml
whim:
  cache:
    caffeine:
      enabled: true
      expire-after-write: 30s
      initial-capacity: 100
      maximum-size: 1000
```

每个节点为每个启用本地缓存的逻辑名称单独创建 Caffeine 实例。`initial-capacity` 是初始容量，`maximum-size` 是本地实例的条目上限，与 Redis 的 `MaxSize` 分开设置。读取先查本地，未命中再查 Redis 并回填本地。两级都未命中时，`@Cacheable` 才执行查询。请将命中的对象和列表当作只读数据，直接修改会影响同一节点的后续读取。

- 本地写入后过期时间取 `expire-after-write` 与 Redis TTL 中较短的正值。只有一个正值时采用它，两者都不为正时不按写入时间过期。例如 Redis TTL 为 10 分钟时，本地默认保留 30 秒。
- 设置了正数 `MaxIdle` 时，本地也会按这个时长计算空闲过期。命中本地不会访问 Redis，因此不会刷新远端的空闲时间。
- 本地回填按当前写入时间重新计时，未读取 Redis 的剩余 TTL。要求严格遵守远端过期时间的缓存，可在名称末尾将本地开关设为 `0`。

### 提交后再更新缓存

默认管理器在最外层使用 `TransactionAwareCacheDecorator`。Spring 事务同步开启时，`put`、`evict`、`clear` 在事务成功提交后执行，回滚时跳过。无事务同步时立即执行。事务内读取仍然立即执行，先写再读可能读到旧值。需要刚修改的数据时，直接使用写操作的结果。

直接操作 Spring `Cache` 时，`putIfAbsent`、`evictIfPresent`、`invalidate` 等需要立即返回结果的方法没有上述延迟保证。涉及事务的业务更新优先使用普通写入和清理方法。

直接用 `RedisUtils` 读写时，缓存管理器不会推迟这些操作。如果数据库更新后要删除自定义 Redis 键，在开启事务的 Service 方法内用 [SpringUtils.runAfterCommit](../../../../../whim-framework/whim-core/src/main/java/com/whim/core/utils/SpringUtils.java) 注册回调。没有活动事务或未开启事务同步时，注册会抛出 `IllegalStateException`。

```java
import com.whim.core.utils.SpringUtils;
import com.whim.redis.utils.RedisUtils;
```

```java
String progressKey = "report:progress:" + taskId;
SpringUtils.runAfterCommit(() -> RedisUtils.deleteObject(progressKey));
```

### 多节点如何失效

[CaffeineCacheDecorator](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/manager/CaffeineCacheDecorator.java) 写入 Redis 后更新当前节点的本地值，再通过 `cache:invalidation` 主题通知其他节点删除旧副本。删除单个键时，只有底层报告删除成功才清理本地并广播。清空整个缓存时使用 `*` 通知其他节点清空对应缓存。

消息格式为 `节点 ID::缓存名::键`。接收方忽略自身消息，其他节点下次读取时再从 Redis 加载。缓存名避开 `::`，单条记录的键避开 `*`。直接改 Redis、远端自然过期、容量淘汰都不会触发该装饰器的广播。发送失败会记录警告，其他节点可能读到本地旧值，直到副本过期或被清理。

### 扩展缓存策略

只为某类数据调整过期时间或关闭本地缓存时，直接定义新的缓存名称常量即可。需要统一预设策略时，可在自己的配置中提供 `CacheManager` Bean，使用 `RedissonClient` 和 `CaffeineProperties` 构造 `EnhancedSpringCacheManager`，在首次获取缓存前调用 `setConfig`。配置映射使用逻辑名称，名称后缀会覆盖相应的预设值。更换其他管理器后，名称解析、本地缓存与事务行为由新实现决定。

::: details EnhancedSpringCacheManager 的公开方法

| 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `getCache(String name)` | `Cache` | 传入完整声明获取缓存，默认按需创建。固定模式下未注册的名称返回 `null` |
| `getCacheNames()` | `Collection<String>` | 返回已创建缓存的只读逻辑名称集合，名称不含策略后缀 |
| `setConfig(Map<String, ? extends CacheConfig> config)` | `void` | 按逻辑名称合并 Redisson 缓存配置 |
| `setCacheNames(Collection<String> names)` | `void` | 首次设置时预建指定缓存并关闭动态创建，传 `null` 恢复动态模式 |
| `setAllowNullValues(boolean allowNullValues)` | `void` | 控制新建缓存能否存入空值，默认开启 |
| `setTransactionAware(boolean transactionAware)` | `void` | 控制新建缓存是否启用事务感知，默认开启 |
| `afterPropertiesSet()` | `void` | 本地缓存启用时订阅失效主题，由 Spring 在初始化时调用 |
| `destroy()` | `void` | 销毁时移除失效主题监听器 |

`setCacheNames` 会立即创建缓存。需要本地缓存时，应在管理器完成初始化并订阅主题后再设置固定名称。管理器初始化前创建的实例不会自动补上本地缓存。

:::

::: details CaffeineCacheDecorator 的公开方法

| 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `getInvalidationTopicName()` | `String` | 静态方法，返回失效主题名 |
| `getName()` | `String` | 获取逻辑缓存名 |
| `getNativeCache()` | `Object` | 获取底层 Redis 缓存的原生对象 |
| `getLocalCache()` | `com.github.benmanes.caffeine.cache.Cache<Object, Object>` | 获取当前缓存的本地实例 |
| `get(Object key)` | `ValueWrapper` | 优先查本地，再查 Redis。未命中或值为空时返回 `null` |
| `get(Object key, Class<T> type)` | `T` | 按类型读取并检查非空值类型 |
| `get(Object key, Callable<T> valueLoader)` | `T` | 本地未命中时委托底层缓存读取或加载，结果回填本地 |
| `put(Object key, Object value)` | `void` | 写入两级缓存，广播单键失效 |
| `putIfAbsent(Object key, Object value)` | `ValueWrapper` | 已存在时返回旧值包装并回填本地，新增时返回 `null` 并广播 |
| `evict(Object key)` | `void` | 尝试删除指定键，底层删除成功时清理本地并广播 |
| `evictIfPresent(Object key)` | `boolean` | 删除指定键并返回底层删除结果 |
| `clear()` | `void` | 清空两级缓存并广播 |
| `invalidate()` | `boolean` | 清空两级缓存并广播，返回底层失效结果 |
| `invalidateLocalEntry(String localCacheKey)` | `void` | 仅删除当前节点的一个本地键 |
| `invalidateLocalAll()` | `void` | 仅清空当前节点的该本地缓存 |

:::

## RedisUtils 直接操作 Redis

[RedisUtils](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/utils/RedisUtils.java) 提供下列 50 个公开静态方法及重载。示例使用同一报表任务的不同键，假设任务刚创建且没有并发写入。将 `101L` 换成实际任务 ID，每个键只存一种数据结构。示例中的 List、Set 和 Map 默认不会自动过期。临时数据可在首次写入后设置有效期，任务结束后按键清理。

```java
import com.whim.redis.utils.RedisUtils;
import org.redisson.api.BatchOptions;
import org.redisson.api.ExpiredObjectListener;
import org.redisson.api.RBatch;
import org.redisson.api.RFuture;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.KeysScanOptions;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
```

```java
long taskId = 101L;
String prefix = "report:task:" + taskId + ":";
```

### 写入、读取与一次性取出

```java
String ticketKey = prefix + "ticket";
Duration lifetime = Duration.ofMinutes(5);
boolean created = RedisUtils.setObjectIfAbsent(ticketKey, "export.xlsx", lifetime);
String filename = RedisUtils.getCacheObject(ticketKey);
String claimed = RedisUtils.takeCacheObject(ticketKey);
String repeated = RedisUtils.takeCacheObject(ticketKey);
boolean exists = RedisUtils.isExistsObject(ticketKey);
boolean replaced = RedisUtils.setObjectIfExists(ticketKey, "summary.xlsx", lifetime);
```

键不存在时 `created` 为 `true`。`filename` 和 `claimed` 都是 `"export.xlsx"`，`repeated` 为 `null`。取出后键已删除，`exists` 和 `replaced` 都是 `false`。[CaptchaService](../../../../../whim-framework/whim-captcha/src/main/java/com/whim/captcha/CaptchaService.java) 也用 `takeCacheObject` 一次性取出答案，多个请求同时取同一个值时只有一个能成功。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `setCacheObject(String key, T value)` | `void` | 写入或覆盖对象，清除原有过期时间 |
| `setCacheObjectKeepTTL(String key, T value)` | `void` | 更新对象并尽量保留原过期时间 |
| `setCacheObject(String key, T value, Duration duration)` | `void` | 写入或覆盖对象，从本次写入起按 `duration` 计时 |
| `setObjectIfAbsent(String key, T value, Duration duration)` | `boolean` | 仅当键不存在时写入并设置有效期，成功返回 `true` |
| `setObjectIfExists(String key, T value, Duration duration)` | `boolean` | 仅当键存在时更新并重设有效期，成功返回 `true` |
| `getCacheObject(String key)` | `T` | 读取对象，键不存在时返回 `null` |
| `takeCacheObject(String key)` | `T` | 原子地读取并删除对象，键不存在时返回 `null` |

`setCacheObjectKeepTTL` 优先调用 `setAndKeepTTL`。调用异常时会先读剩余毫秒数再写回，这两步之间可能发生并发修改。剩余时间不大于零时会写成永久键。新建有时效要求的对象请显式传入 `Duration`。

### 有效期与服务器时间

```java
String statusKey = prefix + "status";
RedisUtils.setCacheObject(statusKey, "生成中");
boolean updated = RedisUtils.expire(statusKey, 60L);
RedisUtils.setCacheObjectKeepTTL(statusKey, "写入中");
long remainingMillis = RedisUtils.getTimeToLive(statusKey);
long nowMillis = RedisUtils.getServerTimeMillis(connectionFactory, statusKey);
```

`updated` 为 `true` 时，立即读取的 `remainingMillis` 接近 `60000`。`connectionFactory` 是通过构造器注入的 `RedisConnectionFactory`。计算跨实例耗时时，起止两次都传入同一个业务键，集群下会按 Redisson 映射后的实际键名定位节点。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `expire(String key, long timeout)` | `boolean` | 按**秒**设置有效期，返回是否设置成功 |
| `expire(String key, Duration duration)` | `boolean` | 按指定时长设置有效期，返回是否设置成功 |
| `getTimeToLive(String key)` | `long` | 返回剩余**毫秒**数，`-1` 表示永久有效，`-2` 表示键不存在 |
| `getServerTimeMillis(RedisConnectionFactory connectionFactory, String key)` | `long` | 读取 Redis 服务器的 Unix 毫秒时间戳，键只用于定位节点 |

### List 按顺序追加

```java
String stepsKey = prefix + "steps";
RedisUtils.setCacheList(stepsKey, List.of("查询", "汇总"));
RedisUtils.addCacheList(stepsKey, "写入");
List<String> allSteps = RedisUtils.getCacheList(stepsKey);
List<String> steps = RedisUtils.getCacheListRange(stepsKey, 1, 2);
```

`steps` 为 `["汇总", "写入"]`。再次调用 `setCacheList` 会继续追加，重复元素也会保留。只展示最近几步时可用 `getCacheListRange(stepsKey, -3, -1)`。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `setCacheList(String key, List<T> dataList)` | `boolean` | 按输入顺序追加到末尾，有新增元素时返回 `true` |
| `addCacheList(String key, T data)` | `boolean` | 追加一个元素，成功返回 `true` |
| `getCacheList(String key)` | `List<T>` | 读取整个列表 |
| `getCacheListRange(String key, int from, int to)` | `List<T>` | 读取包含两端的区间，下标从 `0` 开始，`-1` 表示末尾 |

### Set 合并与去重

```java
String formatsKey = prefix + "formats";
RedisUtils.setCacheSet(formatsKey, Set.of("xlsx", "csv"));
boolean added = RedisUtils.addCacheSet(formatsKey, "xlsx");
Set<String> formats = RedisUtils.getCacheSet(formatsKey);
```

`added` 为 `false`，`formats` 仍只有 `xlsx` 和 `csv` 两个元素，遍历顺序不固定。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `setCacheSet(String key, Set<T> dataSet)` | `boolean` | 把输入集合并入已有集合，有新增元素时返回 `true` |
| `addCacheSet(String key, T data)` | `boolean` | 添加一个元素，已存在时返回 `false` |
| `getCacheSet(String key)` | `Set<T>` | 读取所有成员 |

### Map 按字段读写

```java
String infoKey = prefix + "info";
RedisUtils.setCacheMap(infoKey, Map.of("format", "xlsx", "status", "生成中"));
RedisUtils.setCacheMapValue(infoKey, "status", "完成");
Map<String, String> fields = RedisUtils.getMultiCacheMapValue(infoKey, Set.of("format", "status"));
String previous = RedisUtils.delCacheMapValue(infoKey, "status");
String format = RedisUtils.getCacheMapValue(infoKey, "format");
Set<String> fieldNames = RedisUtils.getCacheMapKeySet(infoKey);
Map<String, String> info = RedisUtils.getCacheMap(infoKey);
```

`fields` 中 `format` 为 `"xlsx"`，`status` 为 `"完成"`。删除后 `previous` 为 `"完成"`，Redis 中仍保留 `format`。这里的 `key` 标识整张 Map，`hashKey` 标识其中一个字段。下面单独演示清理多个临时字段，保留报表格式。

```java
RedisUtils.setCacheMap(infoKey, Map.of("phase", "合并", "percent", "95"));
RedisUtils.delMultiCacheMapValue(infoKey, Set.of("phase", "percent"));
```

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `setCacheMap(String key, Map<String, T> dataMap)` | `void` | 合并字段，同名字段覆盖，未传字段保留。传入 `null` 或空 Map 时跳过 |
| `getCacheMap(String key)` | `Map<String, T>` | 先获取字段名，再批量读取所有字段值 |
| `getCacheMapKeySet(String key)` | `Set<String>` | 返回关联到 Redis 的字段名集合视图 |
| `setCacheMapValue(String key, String hashKey, T value)` | `void` | 新增或覆盖一个字段 |
| `getCacheMapValue(String key, String hashKey)` | `T` | 读取指定字段，不存在时返回 `null` |
| `getMultiCacheMapValue(String key, Set<String> hashKeys)` | `Map<String, T>` | 批量读取指定字段，仅返回命中的键值对 |
| `delCacheMapValue(String key, String hashKey)` | `T` | 删除一个字段并返回原值，不存在时返回 `null` |
| `delMultiCacheMapValue(String key, Set<String> hashKeys)` | `void` | 批量删除指定字段，方法内部执行 `batch.execute()` |

### 原子计数与批处理

```java
String pagesKey = prefix + "pages";
RedisUtils.setAtomicValue(pagesKey, 10L);
long increased = RedisUtils.incrAtomicValue(pagesKey);
long decreased = RedisUtils.decrAtomicValue(pagesKey);
long currentPages = RedisUtils.getAtomicValue(pagesKey);
```

`increased` 为 `11`，`decreased` 为 `10`。需要从第一次计数起保留 10 分钟时，参考 [SecurityPolicyServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SecurityPolicyServiceImpl.java) 使用原子批处理。

```java
RBatch batch = RedisUtils.getClient().createBatch(
        BatchOptions.defaults().executionMode(BatchOptions.ExecutionMode.IN_MEMORY_ATOMIC));
RFuture<Long> attempts = RedisUtils.incrAtomicValueAsync(batch, prefix + "attempts", Duration.ofMinutes(10));
batch.execute();
long count = attempts.toCompletableFuture().join();
```

新键第一次返回 `1`，有效期内再次递增返回 `2`，到期时间保持不变。`incrAtomicValueAsync` 只把初始化和递增放进批次，调用方要先执行批次，再读取结果。已有的永久键也会保持永久有效。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `setAtomicValue(String key, long value)` | `void` | 直接设置计数值 |
| `getAtomicValue(String key)` | `long` | 读取当前值，键不存在时返回 `0` |
| `incrAtomicValue(String key)` | `long` | 加一并返回新值 |
| `incrAtomicValueAsync(RBatch batch, String key, Duration lifetime)` | `RFuture<Long>` | 向指定批次加入两条命令，键不存在时按 `lifetime` 初始化为零，随后加一。返回递增结果的异步句柄 |
| `decrAtomicValue(String key)` | `long` | 减一并返回新值 |

### 限流

```java
long remaining = RedisUtils.rateLimiter(prefix + "download", RateType.OVERALL, 4, 600, 1200);
boolean allowed = remaining >= 0;
```

所有实例共享该任务的下载额度，600 秒内最多放行 4 次。连续第 4 次返回 `0`，本次仍可下载。第 5 次返回 `-1`。[LoginLogListener](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/listener/LoginLogListener.java) 也按 `< 0` 判断是否需要跳过通知。用 `RateType.PER_CLIENT` 时，每个 Redisson 客户端分别计数。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `rateLimiter(String key, RateType rateType, int rate, int rateInterval)` | `long` | 每 `rateInterval` 秒允许 `rate` 次，立即尝试获取一次许可，默认 `timeout` 为 `0`，返回剩余额度或 `-1` |
| `rateLimiter(String key, RateType rateType, int rate, int rateInterval, int timeout)` | `long` | 额外指定限流器空闲保留秒数。放行时返回查询时的剩余额度，未取得许可时返回 `-1` |

如果需要让规则长期保留，可用四参数重载，例如 `RedisUtils.rateLimiter("report:global:export", RateType.OVERALL, 20, 60)`。`timeout` 控制限流器多久未使用后过期，`0` 表示不自动过期，非零值必须大于等于 `rateInterval`。两个重载都立即尝试获取许可，不会等待额度恢复。底层用 `trySetRate` 初始化，重复调用同一个键不会覆盖已有规则。

### 发布与订阅消息

消息订阅和键过期示例在带 `@Slf4j` 的类中使用，`log` 由 Lombok 生成。订阅逻辑在应用初始化时执行一次，发布逻辑放在任务完成处。

```java
RedisUtils.subscribe("report:completed", String.class,
        message -> log.info("收到报表完成通知，任务编号={}", message));
```

```java
RedisUtils.publish("report:completed", Long.toString(taskId),
        message -> log.info("已发布报表完成通知，任务编号={}", message));
```

在线订阅者可收到 `"101"`。发布成功返回后，发送方会在本地执行第三个参数传入的回调，即使没有订阅者也会执行。该回调无法确认订阅者已完成处理。无需回调时只调用 `RedisUtils.publish("report:completed", Long.toString(taskId))`。要通知浏览器刷新报表，可使用 [whim-sse](./whim-sse.md#定向推送与广播)。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `publish(String channelKey, T message)` | `void` | 向指定频道发布消息 |
| `publish(String channelKey, T message, Consumer<T> consumer)` | `void` | 先发布，再在调用线程把原消息交给本地回调 |
| `subscribe(String channelKey, Class<T> type, Consumer<T> consumer)` | `void` | 订阅频道，收到匹配 `type` 的消息时调用 `consumer` |

### 监听键过期

```java
ExpiredObjectListener onExpired = keyName -> log.debug("报表任务数据已过期，键名={}", keyName);
RedisUtils.addObjectListener(statusKey, onExpired);
RedisUtils.setCacheObject(statusKey, "生成中", Duration.ofMinutes(1));

RedisUtils.addListListener(stepsKey, onExpired);
RedisUtils.addSetListener(formatsKey, onExpired);
RedisUtils.addMapListener(infoKey, onExpired);
RedisUtils.expire(stepsKey, Duration.ofMinutes(10));
RedisUtils.expire(formatsKey, Duration.ofMinutes(10));
RedisUtils.expire(infoKey, Duration.ofMinutes(10));
```

当上文的 `statusKey` 自然过期时，监听器会收到键名。Redis 需要开启过期事件通知，`notify-keyspace-events` 应包含 `E` 和 `x`，或启用覆盖该事件的组合。列表、集合和 Map 也可以注册相同的过期监听器，监听的是整个键。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `addObjectListener(String key, ObjectListener listener)` | `void` | 给对象键注册监听器 |
| `addListListener(String key, ObjectListener listener)` | `void` | 给列表注册监听器 |
| `addSetListener(String key, ObjectListener listener)` | `void` | 给集合注册监听器 |
| `addMapListener(String key, ObjectListener listener)` | `void` | 给 Map 注册监听器 |

`subscribe` 和以上四个方法都不返回监听器 ID。避免每次请求都重复注册。需要动态取消时，通过 `getClient()` 取得对应的 Redisson 对象，保存其 `addListener` 返回的 ID，再用同一对象的 `removeListener` 移除。

### 查找与删除键

```java
String pattern = prefix + "*";
Collection<String> taskKeys = RedisUtils.keys(KeysScanOptions.defaults().pattern(pattern).chunkSize(100));
boolean hasInfo = RedisUtils.hasKey(prefix + "info");
RedisUtils.deleteObject(List.of(prefix + "steps", prefix + "formats"));
```

如果前面的数据仍在，`hasInfo` 为 `true`，批量删除只移除步骤和格式两个键。`chunkSize` 是每批扫描数量的提示，方法仍将所有匹配结果收集到内存中。已知键名时直接按键操作。上例使用了默认的全量收集方式，若无需指定每批数量，可调用 `RedisUtils.keys(pattern)`。

只清理该任务的临时分片时，限定到单独的 `part:` 前缀。先核对匹配的键，确认不会影响其他业务。扫描与删除之间仍可能有新键写入。

```java
String partPattern = prefix + "part:*";
Collection<String> partKeys = RedisUtils.keys(partPattern);
```

确认分片不再写入且全部可清理后，再执行 `RedisUtils.deleteKeys(partPattern)`。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `deleteObject(String key)` | `boolean` | 删除一个键，实际删除时返回 `true` |
| `deleteObject(Collection<?> keys)` | `void` | 将每个键转成字符串并在方法内执行批量删除，不返回删除数量 |
| `isExistsObject(String key)` | `boolean` | 通过对象接口判断键是否存在 |
| `keys(String pattern)` | `Collection<String>` | 按模式扫描并返回所有匹配键，默认 `chunkSize` 为 `1000` |
| `keys(KeysScanOptions options)` | `Collection<String>` | 按指定扫描选项收集匹配键 |
| `deleteKeys(String pattern)` | `void` | 删除所有匹配该模式的键 |
| `hasKey(String key)` | `boolean` | 通过 `countExists` 判断指定键是否存在 |

### 获取与初始化 RedissonClient

```java
RedissonClient client = RedisUtils.getClient();
```

[RedissonAutoConfiguration](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/config/RedissonAutoConfiguration.java) 创建 `RedisUtils.Initializer` 时自动调用 `setRedissonClient`。示例取得应用共用的客户端，业务方法无需手动设置、重置或关闭它。

只有在由调用方独立管理客户端的环境中，才需要自行执行 `RedisUtils.setRedissonClient(configuredClient)`。其中 `configuredClient` 是已创建的 `RedissonClient`。使用结束时调用 `RedisUtils.resetRedissonClient()`，再由客户端的创建方负责关闭连接。

| RedisUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `getClient()` | `RedissonClient` | 返回已初始化的客户端，尚未初始化时抛出 `IllegalStateException` |
| `setRedissonClient(RedissonClient redissonClient)` | `void` | 设置共享客户端，传入 `null` 时抛出 `NullPointerException` |
| `resetRedissonClient()` | `void` | 清空静态引用，保留底层客户端连接 |

## 分布式锁

当多个实例可能同时操作同一资源时，在 Spring Bean 的公开方法上使用 `@Lock4j`。锁名标识资源类型，业务键标识具体资源。多个入口操作同一份数据时，两部分都要一致。

### 同一资源互斥

[PluginLifecycleLock](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/support/PluginLifecycleLock.java) 的 `execute` 方法按插件标识加锁。同一插件的不同版本串行处理，不同插件可以并行。下面是该类中可复用的写法。

```java
import com.baomidou.lock.annotation.Lock4j;
import java.util.function.Supplier;
```

```java
/**
 * 在同一插件的各个版本之间串行执行管理操作。
 *
 * @param pluginId 已核验的插件标识
 * @param operation 需要互斥的操作
 * @param <T> 操作结果类型
 * @return 操作结果
 */
@Lock4j(name = "plugin:lifecycle", keys = "#pluginId")
public <T> T execute(String pluginId, Supplier<T> operation) {
    return operation.get();
}
```

[PluginRuntimeServiceImpl.configurePlugin](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/service/impl/PluginRuntimeServiceImpl.java) 通过注入的 `lifecycleLock` 调用该方法。取得锁后才开启事务，事务结束后退出回调并释放锁。类内直接调用 `this.execute(...)` 会绕过 Spring 代理。

```java
import org.springframework.transaction.support.TransactionTemplate;
```

```java
lifecycleLock.execute(getPluginId(change.getId()), () -> {
    TransactionTemplate transaction = new TransactionTemplate(transactions);
    transaction.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
    transaction.executeWithoutResult(status -> applyConfiguration(change));
    return null;
});
```

按默认配置，`pluginId` 为 `calendar` 时，Lock4j 生成的键为 `lock4j:plugin:lifecycle#calendar`。若再配置了 `redisson.key-prefix`，实际 Redis 键还会带上该前缀。只指定 `name`、不传业务键时，所有使用该锁名的请求共用一把锁，例如组织结构变更使用 `lock4j:system:organization#`。

| `@Lock4j` 参数 | 默认行为 | 如何使用 |
| --- | --- | --- |
| `name` | 留空时由方法的声明类名和方法名生成 | 多个方法要互斥时指定相同的锁名 |
| `keys` | 默认无业务键 | 用 SpEL 取值，如 `#pluginId`、`#p0` 或 `#p0.id`。`#p0` 表示第一个参数 |
| `acquireTimeout` | 默认 `-1`，沿用 `lock4j.acquire-timeout`，默认 3000 毫秒 | 控制等待获取锁的时间。插件恢复方法 `restore` 指定 `35000`，可等待 35 秒 |
| `expire` | 默认 `-1`，项目使用的 Redisson 执行器支持自动续期 | 显式正值是持锁租期，单位毫秒。租期过短可能导致业务尚未结束，其他请求已取得锁 |
| `executor` | 使用默认执行器 | 普通互斥可用 `RedissonLockExecutor`，共享读取和独占写入用下方两个项目执行器 |
| `autoRelease` | `true` | 方法正常返回或抛出异常后由拦截器释放已获取的锁 |
| `failStrategy` | 使用默认失败策略 | 获取失败时进入失败处理，受保护的方法不会执行 |
| `keyBuilderStrategy` | 使用默认键生成策略 | 有统一的自定义键规则时指定实现类 |

分布式锁只保证持锁期间的互斥。后到的请求仍可能在前一个请求完成后拿到锁。若要求一份报表只能生成一次，取得锁后还需重新检查任务状态。

### 读写锁

[文件服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java) 允许多个请求同时读取同一文件，删除时需要等读取结束。在对应方法上分别加下列注解，`#p0` 都指向文件 ID。

```java
import com.baomidou.lock.annotation.Lock4j;
import com.whim.redis.executor.RedissonReadLockExecutor;
import com.whim.redis.executor.RedissonWriteLockExecutor;
```

```java
// getFileThumbnail(Long id) 等读取方法
@Lock4j(name = "system:file:content", keys = "#p0",
        executor = RedissonReadLockExecutor.class, acquireTimeout = 5000)

// deleteFile(Long id)
@Lock4j(name = "system:file:content", keys = "#p0",
        executor = RedissonWriteLockExecutor.class, acquireTimeout = 5000)
```

| 场景 | 锁名 | 业务键和执行器 |
| --- | --- | --- |
| 查看缩略图、预览和删除文件 | `system:file:content` | 传文件 ID。预览加读锁，删除加写锁，不同文件互不阻塞 |
| 上传文件与切换存储配置 | `system:file:storage` | 省略业务键。上传使用读锁，修改配置使用写锁 |
| 查询上传任务与写入分片 | `system:file:upload` | ID 参数使用 `#p0`，DTO 使用 `#p0.id`，都指向同一任务，均使用普通互斥锁 |

[RedissonReadLockExecutor](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/executor/RedissonReadLockExecutor.java) 和 [RedissonWriteLockExecutor](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/executor/RedissonWriteLockExecutor.java) 已自动注册。二者的 `acquire(String lockKey, String lockValue, long expire, long acquireTimeout)` 分别从同一个 `RReadWriteLock` 取得读锁或写锁，成功返回 `RLock`，超时返回 `null` 交由 Lock4j 处理。对同一个资源要成对使用读写锁，不要把普通互斥锁当作对应的写锁。

### 让锁覆盖事务提交

如果在已经开启的外层事务中调用加锁方法，内部方法返回时，外层事务可能仍未提交。优先参考上面的插件示例，把事务放在锁的回调里。

已有事务内必须临时加锁时，可参考 [PluginLifecycleLock.lockOrganization](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/support/PluginLifecycleLock.java)。它用 `LockTemplate.lock(...)` 获取与组织服务相同的锁，返回 `null` 时抛出业务异常。获取成功后注册事务同步回调，在 `afterCompletion` 中调用 `releaseLock(lock)`，提交和回滚都会释放。手动加锁时须与注解采用相同的锁前缀、名称和业务键格式。

## Redisson 配置

[RedissonAutoConfiguration](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/config/RedissonAutoConfiguration.java) 通过 Redisson 的定制器开启脚本缓存，使用 `JsonJackson3Codec` 保留缓存对象的类型信息。HTTP 响应中的 JSON 格式配置不会直接套用到缓存。启用 `spring.threads.virtual.enabled` 时，项目还会为 Redisson 设置虚拟线程执行器。

在已有 Redis 连接配置之外，需要按应用和环境区分键时，可在 `application.yml` 中增加下列配置。示例以单机连接为例，项目默认没有设置这段前缀和连接池参数。

```yaml
redisson:
  key-prefix: "${spring.application.name}:${spring.profiles.active}"
  single-server-config:
    client-name: "${spring.application.name}"
    timeout: 3000
    connection-minimum-idle-size: 8
    connection-pool-size: 32
```

[KeyPrefixHandler](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/handler/KeyPrefixHandler.java) 会去掉前缀两端空白和末尾多余的冒号，再补上一个冒号。开发环境中，`map("report:progress:101")` 得到 `whim:dev:report:progress:101`，已含该前缀的名称不会重复添加。`unmap` 只去掉开头匹配的前缀。未配置前缀时名称保持原样。

::: warning 更改前缀会改变实际访问的键
切换前缀不会迁移旧数据。若同一服务的部分实例仍使用旧前缀，可能出现缓存不共享、同一资源分别加锁或消息无法互通的情况。部署前统一核对所有实例的配置。
:::

[RedissonProperties](../../../../../whim-framework/whim-redis/src/main/java/com/whim/redis/config/properties/RedissonProperties.java) 中的可选参数如下。未设置的线程数和连接参数沿用 Redisson 配置。`single-server-config` 和 `cluster-servers-config` 与实际连接拓扑保持一致，同时配置会导致启动失败。

| 配置位置 | 字段 | 用途 |
| --- | --- | --- |
| `redisson` | `key-prefix`、`threads`、`netty-threads` | 名称前缀、工作线程数、Netty 线程数 |
| 单机和集群各自的配置节点 | `client-name`、`timeout`、`idle-connection-timeout`、`subscription-connection-pool-size` | 客户端名称、命令响应超时和连接空闲超时（毫秒）、订阅连接池大小 |
| `redisson.single-server-config` | `connection-minimum-idle-size`、`connection-pool-size` | 单机最小空闲连接数和连接池大小 |
| `redisson.cluster-servers-config` | `master-connection-minimum-idle-size`、`master-connection-pool-size` | 主节点最小空闲连接数和连接池大小 |
| `redisson.cluster-servers-config` | `slave-connection-minimum-idle-size`、`slave-connection-pool-size` | 从节点最小空闲连接数和连接池大小 |
| `redisson.cluster-servers-config` | `read-mode`、`subscription-mode` | 分别用 Redisson 的 `ReadMode` 和 `SubscriptionMode` 指定读取和订阅使用的节点 |
