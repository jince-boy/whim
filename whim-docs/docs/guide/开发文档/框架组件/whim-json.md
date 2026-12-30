---
description: 使用 whim-json 和 JsonUtils 读写对象、泛型集合和 JSON 树，了解大整数、金额、时间和字符串空白的处理规则，按字段或类型扩展 Jackson 配置。
---

# whim-json

`whim-json` 统一 Spring MVC 接口和 [JsonUtils](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/utils/JsonUtils.java) 的 JSON 格式。控制器直接接收 DTO、返回业务对象即可。需要读取配置文本、转换泛型集合、提取某个字段或生成 JSON 字节时，使用 `JsonUtils`。

| 需求 | 用法 |
| --- | --- |
| 把 JSON 文本或字节读成 Java 对象，再写回 JSON | [读写对象](#读写对象) |
| 了解前端收到的 ID、金额、日期和字符串 | [大整数与金额](#大整数与金额)、[日期与时区](#日期与时区)、[字符串空白](#字符串空白) |
| 解析列表、Map 或嵌套泛型 | [集合与泛型](#集合与泛型) |
| 将已有 Map 或对象转换为目标类型 | [对象转换](#对象转换) |
| 从响应中取出一部分字段，判断内容是否合法 | [读取 JSON 树](#读取-json-树)、[判断 JSON 类型](#判断-json-类型) |
| 解析失败时使用默认值 | [空值和异常](#空值和异常) |
| 单独调整一个字段，或统一某个类型的格式 | [扩展 JSON 格式](#扩展-json-格式) |
| 使用项目已配置的 Jackson 读取器 | [获取与初始化 JsonMapper](#获取与初始化-jsonmapper) |

## 引入模块

在使用 JSON 工具的 Maven 模块中引入以下依赖，版本由[根 POM](../../../../../pom.xml) 管理。[whim-start](../../../../../whim-start/pom.xml)、[whim-web](../../../../../whim-framework/whim-web/pom.xml)、[whim-log](../../../../../whim-framework/whim-log/pom.xml) 已直接引入。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-json</artifactId>
</dependency>
```

[自动配置入口](../../../../../whim-framework/whim-json/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) 加载 [JacksonConfig](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/config/JacksonConfig.java)，向 Spring Boot 的 Jackson 3 注册日期格式、数字序列化和字符串反序列化规则。主应用启动后即可调用 `JsonUtils` 的静态方法，无需手动创建 `JsonMapper`。下文按用途列出 `JsonUtils` 的 25 个公开静态方法及重载。

## 读写对象

以 [SysFileVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/file/SysFileVO.java) 为例。下面的代码可放在 `whim-system` 的业务方法中，读取一段包含文件信息的 JSON。后续示例沿用这里的 `json` 和 `file`。

```java
import com.whim.json.utils.JsonUtils;
import com.whim.system.model.vo.file.SysFileVO;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
```

```java
String json = """
        {
          "id": "9007199254740992",
          "originalName": "  一季度  报表.xlsx  ",
          "fileSize": 1024,
          "createTime": "2026-01-02 09:30:05"
        }
        """;

SysFileVO file = JsonUtils.fromJson(json, SysFileVO.class);
String text = JsonUtils.toJson(file);
String formatted = JsonUtils.toPrettyJson(file);
byte[] bytes = JsonUtils.toBytes(file);
SysFileVO copy = JsonUtils.fromJson(bytes, SysFileVO.class);
```

这四个字段的读写结果如下。`SysFileVO` 还有其他属性，示例未赋值的属性使用它们的默认值。

| 字段 | Java 读取结果 | 写回 JSON 时的值 |
| --- | --- | --- |
| `file.getId()` | `Long`，值为 `9007199254740992L` | `"9007199254740992"` |
| `file.getOriginalName()` | `String`，两端空白已移除，中间两个空格保留 | `"一季度  报表.xlsx"` |
| `file.getFileSize()` | `Long`，值为 `1024L` | `1024` |
| `file.getCreateTime()` | `LocalDateTime.of(2026, 1, 2, 9, 30, 5)` | `"2026-01-02 09:30:05"` |

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `toJson(Object value)` | `String` | 生成紧凑的 JSON 文本。传入 Java 字符串会将其作为一个字符串值编码 |
| `toPrettyJson(Object value)` | `String` | 生成带缩进和换行的 JSON 文本，便于查看嵌套结构 |
| `toBytes(Object value)` | `byte[]` | 直接生成 UTF-8 编码的 JSON 字节，适合写入文件或计算序列化后的大小 |
| `fromJson(String json, Class<T> targetType)` | `T` | 将 JSON 文本绑定到明确的目标类型，例如 `SysFileVO.class` |
| `fromJson(byte[] jsonBytes, Class<T> targetType)` | `T` | 直接读取 JSON 字节，无需先转成字符串 |

接收 JSON 请求时，由 Spring MVC 将 `@RequestBody` 绑定为 DTO。控制器直接返回 `Result<T>`，如果先对对象调用 `toJson` 再把结果放入 `data`，前端会收到一段带转义符的字符串。处理已知 JSON 文本时，先用 `fromJson` 或 `readTree` 读取。

[操作日志](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/handler/WebOperationLogAdvice.java) 用 `toJson` 保存响应摘要。[公告服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysNoticeServiceImpl.java) 用 `toBytes(html).length` 检查序列化后的字节数，结果包含 JSON 字符串外层的引号和转义字符。

## 大整数与金额

### Long 和 BigInteger

[BigNumberJacksonModule](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/module/BigNumberJacksonModule.java) 为 `long`、`Long` 和 `BigInteger` 注册序列化器。是否加引号取决于数值，字段名叫 `id` 还是 `fileSize` 都使用同一规则。

| Java 值 | JSON 值 | 原因 |
| --- | --- | --- |
| `1024L` | `1024` | 在安全整数范围内 |
| `9007199254740991L` | `9007199254740991` | 等于上限 |
| `9007199254740992L` | `"9007199254740992"` | 超过上限 |
| `-9007199254740991L` | `-9007199254740991` | 等于下限 |
| `-9007199254740992L` | `"-9007199254740992"` | 低于下限 |
| `new BigInteger("12345678901234567890")` | `"12345678901234567890"` | 超出安全整数范围 |

前端使用 ID 做查询、比较或回传时，可以在拿到响应后统一转为字符串。不要把大整数文本再用 `Number` 或 `parseInt` 转回数字，已经丢失的末位无法通过 `String` 恢复。

```ts
function normalizeId(id: string | number | null) {
  return id === null ? null : String(id)
}
```

::: warning 批量返回 ID 时注意数组类型
当前 Jackson 配置下，`long[]` 使用专门的数组序列化器。`JsonUtils.toJson(new long[]{9007199254740992L})` 输出 `[9007199254740992]`，换成 `Long[]` 或 `List<Long>` 后输出 `["9007199254740992"]`。返回可能超出安全整数范围的 ID 集合时，使用 `List<Long>`、`Long[]` 或按接口约定显式返回字符串。

`readTree` 读取的原始数字节点也会保留数字类型。需要套用上述规则时，先将字段绑定为 `Long` 或 `BigInteger` 再序列化。
:::

### BigDecimal

判断金额是否需要加引号时，组件先用 `stripTrailingZeros()` 去掉末尾的零，再按数值判断。输出时仍使用原来的 `BigDecimal`。

- 去掉末尾的零后是整数，沿用上面的安全整数范围。
- 仍有小数时，转为有限的 `double`，再用 `BigDecimal.valueOf` 转回并比较数值。数值相同就写数字，数值变化或超出有限范围就用 `toPlainString()` 写字符串。

```java
String amounts = JsonUtils.toJson(List.of(
        new BigDecimal("12.3400"),
        new BigDecimal("0.1"),
        new BigDecimal("0.1234567890123456789"),
        new BigDecimal("1E+3"),
        new BigDecimal("9007199254740992.00")));
```

```json
[12.3400, 0.1, "0.1234567890123456789", 1000, "9007199254740992.00"]
```

`JacksonConfig` 启用了 `WRITE_BIGDECIMAL_AS_PLAIN`，上例中的 `1E+3` 写成 `1000`。客户端将 `12.3400` 解析为数字后，末尾的零可能消失。需要固定显示两位小数时，由展示层格式化，或由接口另行返回约定好的展示文本。

## 日期与时区

[DateTimeProperties](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/config/properties/DateTimeProperties.java) 绑定 `whim.time`。[主应用配置](../../../../../whim-start/src/main/resources/application.yml) 当前没有覆盖这些值。需要让部署在不同时区的服务器输出一致的时间时，可在已有的 `whim` 节点下添加 `time`。

```yaml
whim:
  time:
    zone-id: Asia/Shanghai
    date-time-pattern: "yyyy-MM-dd HH:mm:ss"
    date-pattern: "yyyy-MM-dd"
    time-pattern: "HH:mm:ss"
```

| 配置项 | 默认值 | 使用范围 |
| --- | --- | --- |
| `whim.time.zone-id` | `ZoneId.systemDefault().getId()` | JVM 默认时区。示例显式指定 `Asia/Shanghai` |
| `whim.time.date-time-pattern` | `yyyy-MM-dd HH:mm:ss` | `LocalDateTime`、`Instant`、`java.util.Date`、`OffsetDateTime`、`ZonedDateTime` |
| `whim.time.date-pattern` | `yyyy-MM-dd` | `LocalDate` |
| `whim.time.time-pattern` | `HH:mm:ss` | `LocalTime` |

### 七种时间类型的输出

下表使用上面的上海时区。`instant` 表示 `2026-01-02T01:30:05Z`，对应上海时间上午 9 点 30 分 5 秒。

| Java 类型 | 示例值 | JSON 输出 |
| --- | --- | --- |
| `LocalDate` | `LocalDate.of(2026, 1, 2)` | `"2026-01-02"` |
| `LocalTime` | `LocalTime.of(9, 30, 5)` | `"09:30:05"` |
| `LocalDateTime` | `LocalDateTime.of(2026, 1, 2, 9, 30, 5)` | `"2026-01-02 09:30:05"` |
| `Instant` | `Instant.parse("2026-01-02T01:30:05Z")` | `"2026-01-02 09:30:05"` |
| `java.util.Date` | `Date.from(instant)` | `"2026-01-02 09:30:05"` |
| `OffsetDateTime` | `instant.atOffset(ZoneOffset.UTC)` | `"2026-01-02 09:30:05"` |
| `ZonedDateTime` | `instant.atZone(ZoneId.of("UTC"))` | `"2026-01-02 09:30:05"` |

`LocalDateTime` 直接按本地年月日时分秒读写。后四种类型输出时使用指定时区。默认格式精确到秒，不包含小数秒、时区名称或偏移量。

```java
String timeJson = JsonUtils.toJson(LocalDateTime.of(2026, 1, 2, 9, 30, 5));
LocalDateTime localTime = JsonUtils.fromJson(timeJson, LocalDateTime.class);
Instant instant = JsonUtils.fromJson(timeJson, Instant.class);
```

在示例配置下，`localTime` 为 `2026-01-02T09:30:05`，`instant` 为 `2026-01-02T01:30:05Z`。**同一段默认文本缺少偏移量，无法直接还原成 `OffsetDateTime`。** 需要接收偏移量时参见[只调整一个字段](#只调整一个字段)。

GET 请求中的 `LocalDateTime` 查询参数由 [StringToLocalDateTimeConverter](../../../../../whim-framework/whim-web/src/main/java/com/whim/web/converter/StringToLocalDateTimeConverter.java) 解析，它也读取 `date-time-pattern`。调整全局格式后，JSON 请求、响应和使用该转换器的查询参数都需要一起核对。

## 字符串空白

[TrimStringDeserializer](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/deserializer/TrimStringDeserializer.java) 的 `deserialize(JsonParser, DeserializationContext)` 在绑定到 `String` 时调用 `String.strip()`。两端的空白会去掉，正文中的空格保持原样。

| 输入的 JSON 值 | 绑定到 Java `String` 后 |
| --- | --- |
| `"  一季度  报表.xlsx  "` | `"一季度  报表.xlsx"` |
| `"  "` | 空字符串 `""` |
| `""` | 空字符串 `""` |
| `null` | Java `null` |
| `"null"` | 四个字符组成的字符串 `"null"` |

下面使用同一份文件数据，比较读取原文、绑定字段和写出字符串三种操作。

```java
tools.jackson.databind.JsonNode root = JsonUtils.readTree(json);
String original = root.get("originalName").asString();
String bound = JsonUtils.treeToValue(root, SysFileVO.class).getOriginalName();
String encoded = JsonUtils.toJson("  报表  ");
```

`original` 仍有首尾空格，`bound` 去掉了首尾空格，`encoded` 的内容是 `"  报表  "`，包括 JSON 外层引号。该规则只在绑定为字符串时执行。必填字段如果要拒绝空白输入，继续在请求 DTO 上使用 `@NotBlank`。

## 集合与泛型

### 列表和 Map

元素类型能用一个 `Class` 表示时，直接使用 `toList` 和 `toMap`。沿用[读写对象](#读写对象)里的 `json`，下面的列表只包含一份文件，Map 用 `report` 作为索引。

```java
String fileListJson = "[" + json + "]";
String fileMapJson = "{\"report\":" + json + "}";

List<SysFileVO> files = JsonUtils.toList(fileListJson, SysFileVO.class);
Map<String, SysFileVO> filesByName = JsonUtils.toMap(
        fileMapJson, String.class, SysFileVO.class);
Long firstId = files.getFirst().getId();
String reportName = filesByName.get("report").getOriginalName();
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `toList(String json, Class<T> elementType)` | `List<T>` | 将 JSON 数组中的每个元素绑定为 `elementType` |
| `toMap(String json, Class<K> keyType, Class<V> valueType)` | `Map<K, V>` | 将 JSON 对象的键和值分别绑定为 `keyType`、`valueType` |

只传 `List.class` 会丢失元素类型。需要直接调用元素的 `getId()` 等方法时，请传入 `SysFileVO.class` 或使用下面的泛型写法。

### 嵌套泛型

例如，一个分组名对应多个文件，目标类型为 `Map<String, List<SysFileVO>>`。`JsonUtils` 支持 Jackson 和 Spring 的类型引用，可以沿用调用方已有的类型。注意 Jackson 3 的 `TypeReference` 包名。

```java
import org.springframework.core.ParameterizedTypeReference;
import tools.jackson.core.type.TypeReference;
```

```java
String groupJson = "{\"reports\":" + fileListJson + "}";
TypeReference<Map<String, List<SysFileVO>>> groupsType = new TypeReference<>() {};
ParameterizedTypeReference<List<SysFileVO>> listType = new ParameterizedTypeReference<>() {};

Map<String, List<SysFileVO>> groups = JsonUtils.fromJson(groupJson, groupsType);
List<SysFileVO> reports = JsonUtils.fromJson(fileListJson, listType);
SysFileVO first = groups.get("reports").getFirst();
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `fromJson(String json, TypeReference<T> targetType)` | `T` | 按 Jackson 类型引用解析，可以保留嵌套的泛型信息 |
| `fromJson(String json, ParameterizedTypeReference<T> targetType)` | `T` | 按 Spring 类型引用解析，可复用调用 HTTP 接口时已有的类型声明 |

`new TypeReference<>() {}` 和 `new ParameterizedTypeReference<>() {}` 的末尾保留空类体，让 Jackson 或 Spring 能读取实际的泛型参数。`fromJson(byte[], Class<T>)` 只接受 `Class`。如果拿到字节并且要读取嵌套泛型，可以直接使用配置好的映射器。

```java
byte[] groupBytes = JsonUtils.toBytes(groups);
Map<String, List<SysFileVO>> restored =
        JsonUtils.getJsonMapper().readValue(groupBytes, groupsType);
```

## 对象转换

已拿到 Java 对象、Map 或 `JsonNode` 时，用 `convert` 直接转换。下面的 `source` 中，ID 是字符串，时间也是文本。转换为 `SysFileVO` 后，分别得到 `Long` 和 `LocalDateTime`。

```java
Map<String, Object> source = Map.of(
        "id", "9007199254740992",
        "originalName", "  季度报表.xlsx  ",
        "createTime", "2026-01-02 09:30:05");

SysFileVO report = JsonUtils.convert(source, SysFileVO.class);
Map<String, List<SysFileVO>> convertedGroups =
        JsonUtils.convert(Map.of("reports", List.of(source)), groupsType);
List<SysFileVO> convertedFiles = JsonUtils.convert(List.of(source), listType);
Optional<Long> invalidId = JsonUtils.tryConvert("abc", Long.class);
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `convert(Object source, Class<T> targetType)` | `T` | 把已有值转换为目标类，使用项目的 Jackson 读写规则 |
| `convert(Object source, TypeReference<T> targetType)` | `T` | 根据 Jackson 泛型声明转换嵌套对象 |
| `convert(Object source, ParameterizedTypeReference<T> targetType)` | `T` | 根据 Spring 泛型声明转换嵌套对象 |
| `tryConvert(Object source, Class<T> targetType)` | `Optional<T>` | 转换结果为 `null` 或发生 `IllegalArgumentException` 时返回 `Optional.empty()` |

`invalidId` 为 `Optional.empty()`。如果 `source` 本身是包含 JSON 的字符串，请用 `fromJson` 解析。`convert` 会将它当成普通字符串值。业务 DTO、VO 与实体之间已有明确字段映射时，可直接使用 [whim-core 的 BeanConvertUtils](./whim-core.md#beanconvertutils-对象转换)。

## 读取 JSON 树

当响应只需要部分字段，或内部结构由配置决定时，先用 `JsonNode` 读取。下面从 `reports` 数组取出第一条文件数据，再将该节点绑定为 `SysFileVO`。

```java
import tools.jackson.databind.JsonNode;
```

```java
JsonNode root = JsonUtils.readTree(groupJson);
JsonNode item = root.path("reports").path(0);
String originalName = item.path("originalName").asString();
SysFileVO report = JsonUtils.treeToValue(item, SysFileVO.class);
JsonNode normalized = JsonUtils.toTree(report);
Optional<JsonNode> candidate = JsonUtils.tryReadTree("{");
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `toTree(Object value)` | `JsonNode` | 将已有 Java 值转换为树，应用序列化规则。Java `null` 转为 JSON 空值节点 |
| `readTree(String json)` | `JsonNode` | 解析 JSON 文本，返回根节点。对象、数组、字符串、数值、布尔值和 `null` 都可以是根节点 |
| `tryReadTree(String json)` | `Optional<JsonNode>` | 尝试解析文本，输入为空白或解析失败时返回空结果 |
| `treeToValue(JsonNode jsonNode, Class<T> targetType)` | `T` | 把整棵树或选中的子节点绑定为目标类 |

`originalName` 保留输入中的空白，`normalized` 使用绑定后的文件名，`candidate` 是空结果。遇到结构不固定的响应，先判断节点类型再取值。

| 要判断的情况 | 写法 | 结果 |
| --- | --- | --- |
| 没有这个字段 | `root.path("unknown").isMissingNode()` | 字段缺失时为 `true`，可以继续链式调用 `path` |
| 字段明确写了 `null` | `root.path("error").isNull()` | 字段存在且值为 JSON `null` 时为 `true` |
| 数组中有文件 | `root.path("reports").isArray() && !root.path("reports").isEmpty()` | 节点是非空数组时为 `true` |
| 文件 ID 是文本 | `item.path("id").isString()` | 示例中的 ID 带引号，结果为 `true` |

## 判断 JSON 类型

只需要判断文本能否解析或顶层结构时，可以用下面三个方法。如果后面还要使用内容，调用一次 `tryReadTree` 并复用返回的节点，避免重复解析。

```java
boolean valid = JsonUtils.isValidJson(groupJson);
boolean object = JsonUtils.isJsonObject(groupJson);
boolean array = JsonUtils.isJsonArray(fileListJson);
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `isValidJson(String json)` | `boolean` | 当前映射器能否将文本读取为 JSON 节点 |
| `isJsonObject(String json)` | `boolean` | 顶层是否为对象 |
| `isJsonArray(String json)` | `boolean` | 顶层是否为数组 |

| 传入的文本 | `isValidJson` | `isJsonObject` | `isJsonArray` |
| --- | --- | --- | --- |
| `{"reports":[]}` | `true` | `true` | `false` |
| `[]` | `true` | `false` | `true` |
| `123`、`true`、`"报表"`、`null` | `true` | `false` | `false` |
| `{`、空字符串、纯空白或 Java `null` | `false` | `false` | `false` |

这些判断只检查文本及顶层结构。字段是否齐全、ID 是否存在、用户能否读取这份文件，仍由 DTO 校验和业务服务决定。

## 空值和异常

需要向用户报告配置错误时，使用 `fromJson`、`convert` 或 `readTree` 保留失败原因。允许缺少数据、解析失败可以回退时，使用返回 `Optional` 的方法。

```java
Optional<SysFileVO> parsed = JsonUtils.tryFromJson(json, SysFileVO.class);
List<SysFileVO> available = JsonUtils.tryFromJson(fileListJson, listType)
        .orElseGet(List::of);
```

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `tryFromJson(String json, Class<T> targetType)` | `Optional<T>` | 尝试读取指定类，例如单个文件对象 |
| `tryFromJson(String json, ParameterizedTypeReference<T> targetType)` | `Optional<T>` | 尝试读取 Spring 泛型类型，例如文件列表。此方法没有 Jackson `TypeReference` 重载 |

| 输入或异常 | 实际行为 |
| --- | --- |
| `JsonUtils.toJson(null)` | 返回内容为 `null` 的四个字符，Java 返回值是字符串 |
| `JsonUtils.fromJson("null", SysFileVO.class)` | 返回 Java `null`，对应的 `tryFromJson` 返回 `Optional.empty()` |
| `JsonUtils.tryReadTree("null")` | 返回包含空值节点的 `Optional`，用 `isNull()` 判断 |
| `JsonUtils.tryFromJson("\"  \"", String.class)` | 输入是合法的 JSON 字符串，结果包含去掉空白后的空字符串 |
| 文本为 Java `null`、空白或格式不合法 | `fromJson`、`readTree` 抛出 `IllegalArgumentException`，`tryFromJson`、`tryReadTree` 返回空结果 |
| 字段无法转换为目标类型 | `fromJson`、`convert`、`treeToValue` 抛出 `IllegalArgumentException`，可通过 `getCause()` 查看底层原因 |
| 类型参数、字节数组或 `treeToValue` 的节点引用传入 Java `null` | 直接调用相应读写方法时，参数检查会抛出 `NullPointerException`，应传入明确的目标类型和有效引用 |

`tryFromJson`、`tryReadTree` 和 `tryConvert` 只捕获 `IllegalArgumentException`。不要依靠它们处理错误的类型参数或缺失的初始化配置。

## 扩展 JSON 格式

### 只调整一个字段

例如，一个外部系统要求时间包含 `+08:00`，模板正文还要保留两端空格。可以在对应 DTO 的字段上单独声明规则，其他字段继续使用项目默认配置。

```java
import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import java.time.OffsetDateTime;
```

```java
@JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX")
private OffsetDateTime sentAt;

@JsonDeserialize(using = StringDeserializer.class)
private String template;

private String name;
```

在 `Asia/Shanghai` 时区下，传入下面的 JSON。

```json
{
  "sentAt": "2026-01-02T09:30:05+08:00",
  "template": "  正文  ",
  "name": "  报表通知  "
}
```

`sentAt` 能按带偏移量的格式读写，`template` 保留两端空格，`name` 的值为 `报表通知`。`@JsonFormat` 来自 `com.fasterxml.jackson.annotation`，`@JsonDeserialize` 和反序列化器使用 Jackson 3 的 `tools.jackson` 包。字段上的设置只影响 Jackson 处理过程。

### 为一种类型增加全局格式

例如，业务约定所有 `YearMonth` 都使用 `2026/01`。在业务模块已加载的配置类中增加一个 `JsonMapperBuilderCustomizer` Bean 即可。若放在新的框架自动配置类中，还要在该模块的 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 中登记配置类。

```java
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import java.time.YearMonth;
```

```java
/**
 * 统一业务账期的年月读写格式。
 *
 * @return 年月格式定制器
 */
@Bean
public JsonMapperBuilderCustomizer billingMonthJsonCustomizer() {
    return builder -> builder.withConfigOverride(YearMonth.class,
            options -> options.setFormat(JsonFormat.Value.forPattern("yyyy/MM")));
}
```

应用重新启动后，以下两次调用分别得到 JSON 文本 `"2026/01"` 和 `YearMonth.of(2026, 1)`。

```java
String monthJson = JsonUtils.toJson(YearMonth.of(2026, 1));
YearMonth month = JsonUtils.fromJson(monthJson, YearMonth.class);
```

自定义类型需要更复杂的规则时，参考 [JacksonConfig](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/config/JacksonConfig.java) 中的 `serializationJsonMapperCustomizer(DateTimeProperties props)`。在 `SimpleModule` 中通过 `addSerializer` 注册写出规则，通过 `addDeserializer` 注册读取规则，再用 `builder.addModules(...)` 添加模块。项目中的 [BigNumberJacksonModule](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/module/BigNumberJacksonModule.java) 和 [TrimStringDeserializer](../../../../../whim-framework/whim-json/src/main/java/com/whim/json/deserializer/TrimStringDeserializer.java) 分别展示了这两种写法。给业务类型添加新规则前，确认是否也要影响其他模块使用的同一类型。

## 获取与初始化 JsonMapper

### 单次读取使用独立规则

需要在某一次读取中开启附加检查时，从项目映射器创建读取器。例如，[系统配置服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysConfigServiceImpl.java) 校验 JSON 配置值时显式要求读完一个值后不能再跟其他内容。

```java
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
```

```java
JsonMapper mapper = JsonUtils.getJsonMapper();
JsonNode config = mapper.readerFor(JsonNode.class)
        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .readTree(json);
```

这样会拒绝 `{"a":1} {"b":2}` 这类连续放置两个根对象的内容。项目中的调用还检查空结果和缺失节点，并捕获 `tools.jackson.core.JacksonException` 转成业务可读的参数错误。直接调用 Jackson 读取器时，异常不会经过 `JsonUtils.readTree` 的包装。

### 映射器的生命周期

| JsonUtils 方法 | 返回类型 | 用途 |
| --- | --- | --- |
| `getJsonMapper()` | `JsonMapper` | 获取工具类当前使用的映射器。未初始化或已重置时抛出 `IllegalStateException` |
| `setJsonMapper(JsonMapper jsonMapper)` | `void` | 替换当前类加载器中 `JsonUtils` 使用的映射器。参数不能为 `null` |
| `resetJsonMapper()` | `void` | 清除工具类保存的映射器引用，之后必须重新初始化才能正常读写 |

`JacksonConfig.jsonUtilsInitializer(JsonMapper jsonMapper)` 会创建 `JsonUtils.Initializer`，它的构造器调用 `setJsonMapper`。已有同名 `jsonUtilsInitializer` Bean 时，自动配置跳过该初始化器。业务方法中无需手动调用 `setJsonMapper` 或 `resetJsonMapper`，它们会影响同一类加载器中的其他调用，也不会替换 Spring MVC 已经持有的映射器。

仅在独立进程自行管理工具类生命周期时，可以按以下方式绑定和释放。这里的 `configuredMapper` 是该进程已配置好的 `JsonMapper`，进程结束前应确保其他调用都已完成。

```java
JsonUtils.setJsonMapper(configuredMapper);
try {
    String content = JsonUtils.toJson(file);
} finally {
    JsonUtils.resetJsonMapper();
}
```

插件运行时有独立的映射器。[PluginContext](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/runtime/PluginContext.java) 注册 `pluginJsonMapper` 和插件类加载器中的 `jsonUtilsInitializer`，启用大数处理及未知字段检查。插件内读取数据时，应以插件实际绑定的规则为准，宿主的 `whim.time` 配置和字符串去空白规则不会自动复制到该映射器。
