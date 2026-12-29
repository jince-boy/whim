---
description: 使用 whim-excel 导入并校验 Excel，定位错误行列，按列表、分页或游标导出数据，配置下拉与合并单元格，填充现有 xlsx 模板。
---

# whim-excel

`whim-excel` 基于 Apache Fesod 提供 Excel 导入、导出和模板填充。业务代码负责查询数据、检查权限和保存记录，组件负责读写工作簿、转换单元格和校验导入数据。

| 需求 | 入口 |
| --- | --- |
| 下载查询结果，选择导出的列 | [列表导出](#列表导出)、[选择列和调整样式](#选择列和调整样式) |
| 把状态编码转成中文，保留长数字和前导零 | [字典、枚举与数字转换](#字典、枚举与数字转换) |
| 生成带必填提示、批注和下拉选项的空表 | [定义导入模型](#定义导入模型)、[填写模板与下拉选项](#填写模板与下拉选项) |
| 读取上传文件，告诉用户哪些行需要修改 | [导入 Excel](#导入-excel)、[读取结果与错误位置](#读取结果与错误位置) |
| 每批处理一部分数据，或按行读取 | [分批和逐行处理](#分批和逐行处理) |
| 分页查询、按游标读取、拆分工作表或下载 ZIP | [大批量导出](#大批量导出) |
| 将不同模型写进同一个文件 | [多工作表导出](#多工作表导出) |
| 把同一部门连续多行的名称合并显示 | [合并相邻单元格](#合并相邻单元格) |
| 按已有报表样式写入标题和明细 | [填充已有模板](#填充已有模板) |

## 引入模块

在调用 Excel 组件的模块中加入依赖。[whim-system](../../../../../whim-modules/whim-system/pom.xml) 和 [whim-start](../../../../../whim-start/pom.xml) 已经引入。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-excel</artifactId>
</dependency>
```

常用入口是 `com.whim.excel.utils.ExcelBuilder`。下文的 Java 片段可以放在已有的控制器或服务方法中。导入、导出和模板填充分别使用以下类型。

| 包名 | 类型 |
| --- | --- |
| `com.whim.excel.utils` | `ExcelBuilder`、`ExcelResponseUtils` |
| `com.whim.excel.service` | `ExcelService` |
| `com.whim.excel.builder` | `ExcelReadBuilder`、`ExcelExportBuilder`、`ExcelTemplateBuilder` |
| `com.whim.excel.core` | `DropDownOptions`、`ExcelRowListener`、`ExcelWriterSession`、`ExcelOperationContext` |
| `com.whim.excel.model` | `ExcelResult`、`ExcelError` |
| `com.whim.excel.exception` | `ExcelImportException` |

### 列表导出

[字典数据控制器](../../../../../whim-start/src/main/java/com/whim/controller/system/SysDictDataController.java) 在 `exportDictData` 中取得列表后，直接将文件写入 `HttpServletResponse`。

```java
List<SysDictDataExportVO> list = dictService.getDictDataExportList(query);
ExcelBuilder.of(list, SysDictDataExportVO.class)
        .sheetName("字典数据")
        .toResponse(response);
```

浏览器下载 `字典数据.xlsx`。工作表名为“字典数据”，列名和顺序来自 [SysDictDataExportVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/dict/SysDictDataExportVO.java)。列表为空时仍会生成表头。下载接口返回 `void`，文件写入响应后无需再返回 `Result`。

### ExcelBuilder 与 ExcelService

[ExcelBuilder](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/utils/ExcelBuilder.java) 提供以下静态方法。`T` 是一行数据的 Java 类型，`headType` 指定列定义所在的类。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `of(Collection<T> rows, Class<T> headType)` | `ExcelExportBuilder<T>` | 用已有集合创建导出任务。生成空表时传 `List.of()`，不能传 `null` |
| `writer(Class<T> headType)` | `ExcelExportBuilder<T>` | 创建空的导出任务，适合分页、游标或多表写入 |
| `read(InputStream input, Class<T> headType)` | `ExcelReadBuilder<T>` | 从输入流读取指定模型 |
| `template(String classpath)` | `ExcelTemplateBuilder` | 按类路径加载已有模板，例如 `"excel/dictionary.xlsx"` |
| `template(Resource resource)` | `ExcelTemplateBuilder` | 使用 Spring 资源，例如 `new FileSystemResource(path)` |

[ExcelAutoConfiguration](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/config/ExcelAutoConfiguration.java) 在 Fesod 可用时自动注册 [ExcelService](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/service/ExcelService.java)。静态方法从 Spring 容器获取该服务。在带有 `@RequiredArgsConstructor` 的业务服务中也可以注入它，以上五个方法的参数和返回值相同。

```java
private final ExcelService excelService;
```

例如，服务方法中可以直接生成一份小文件的字节数组。

```java
byte[] bytes = excelService.of(list, SysDictDataExportVO.class).sheetName("字典数据").toBytes();
```

| ExcelService 其他方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getProperties()` | `ExcelProperties` | 获取本模块的默认配置 |
| `getValidator()` | `Validator` | 获取导入时使用的 Jakarta Validator |
| `execute(Supplier<T> action)` | `T` | 在独立的 Excel 操作上下文内执行回调并返回结果。常规读写方法已自动调用 |

每个读取、导出或模板构造器只能执行一次。需要再次导出或改读另一张表时，重新创建构造器。调用方负责关闭传入的流，`toFile` 和模板填充会关闭组件自行打开的文件流。

## 定义导入模型

下面以用户资料为例。将示例类放在业务模块的 `model/dto/user/UserImportDTO.java` 中，使用同一份列定义生成填写模板和读取文件。正式导出的字段不同，可以单独定义导出 VO。

```java
package com.whim.system.model.dto.user;

import com.whim.excel.annotation.ExcelEnumFormat;
import com.whim.excel.annotation.ExcelNotation;
import com.whim.excel.annotation.ExcelRequired;
import com.whim.excel.convert.ExcelMappingConverter;
import com.whim.system.model.enums.SysUserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.apache.fesod.sheet.annotation.ExcelIgnoreUnannotated;
import org.apache.fesod.sheet.annotation.ExcelProperty;

/**
 * @author Jince
 * @date 2026/12/29
 * @description 用户资料导入列。
 */
@Data
@ExcelIgnoreUnannotated
public class UserImportDTO {
    @ExcelProperty(value = "用户名", index = 0)
    @ExcelRequired
    @ExcelNotation("填写唯一的登录用户名")
    @NotBlank(message = "用户名不能为空")
    private String username;

    @ExcelProperty(value = "姓名", index = 1)
    private String name;

    @ExcelProperty(value = "主部门", index = 2)
    private String deptName;

    @ExcelProperty(value = "岗位", index = 3)
    private String postName;

    @ExcelProperty(value = "状态", index = 4, converter = ExcelMappingConverter.class)
    @ExcelEnumFormat(enumClass = SysUserStatus.class, textField = "description")
    @ExcelRequired
    @NotNull(message = "请选择状态")
    private Integer status;
}
```

| 注解 | 写法和作用 |
| --- | --- |
| `@ExcelIgnoreUnannotated` | 只处理显式标注 `@ExcelProperty` 的字段，防止内部字段出现在工作表 |
| `@ExcelProperty` | `value` 定义列名，`index` 从 0 开始，`converter` 指定列转换器。多级表头可写成 `@ExcelProperty({"组织信息", "主部门"})` |
| [`@ExcelRequired`](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/annotation/ExcelRequired.java) | 导出时将末级表头文字标红。导入必填校验使用 `@NotBlank`、`@NotNull` 等约束 |
| [`@ExcelNotation`](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/annotation/ExcelNotation.java) | `value` 是显示在表头批注中的填写说明 |
| [`@ExcelDictFormat`](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/annotation/ExcelDictFormat.java) | 声明固定编码和显示文本的对应关系，支持多值分隔符 |
| [`@ExcelEnumFormat`](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/annotation/ExcelEnumFormat.java) | 使用枚举的可读属性生成编码和显示文本的对应关系 |
| [`@CellMerge`](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/annotation/CellMerge.java) | 配合 `merge()` 合并相邻行，`mergeBy` 指定还要比较的字段名 |

### 字典、枚举与数字转换

**枚举。** 示例中的 [SysUserStatus](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/enums/SysUserStatus.java) 通过 `code` 和 `description` 表示状态。工作表选择“启用”时，读到的 `status` 是 `0`，选择“禁用”时是 `1`。导出时反向转换。

`@ExcelEnumFormat` 必须指定 `enumClass`。`codeField` 默认为 `"code"`，`textField` 默认为 `"text"`，对应属性需要有 getter。字段本身就是枚举时，枚举类型要一致，编码取枚举常量名。`dropdown` 默认开启。

**固定字典。** 例如，[字典数据导出模型](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/dict/SysDictDataExportVO.java) 用固定映射把回显样式写成中文。下面是只包含两种样式的示例。

```java
@ExcelProperty(value = "回显样式", converter = ExcelMappingConverter.class)
@ExcelDictFormat(readConverterExp = "default=默认,success=成功", dropdown = false)
private String listClass;
```

`readConverterExp` 以逗号隔开各项，用第一个等号分隔编码和文本。多值字段使用 `String`，例如下面的 `"A|B"` 会导出为 `"类别甲|类别乙"`。

```java
@ExcelProperty(value = "分类", converter = ExcelMappingConverter.class)
@ExcelDictFormat(readConverterExp = "A=类别甲,B=类别乙", separator = "|", dropdown = false)
private String categories;
```

`separator` 默认是逗号，`dropdown` 默认是 `true`。多值列应关闭单选下拉，编码和文本都不能包含选定的分隔符。

固定字典和枚举只能选一种，编码和显示文本分别保持唯一且非空。**双向转换需要在 `@ExcelProperty` 上指定 [ExcelMappingConverter](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/convert/ExcelMappingConverter.java)。** 未配置的编码或文本会导致转换失败。使用系统中可维护的字典时，业务服务负责查询和匹配。可参考[登录日志导出](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysLoginLogServiceImpl.java)如何给 `statusLabel` 赋值。

**数字和日期。** 组件自动为 `long`、`Long`、`BigInteger` 和 `BigDecimal` 注册 [ExcelNumberConverter](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/convert/ExcelNumberConverter.java)。超过 15 位有效数字的值按文本写入，避免被 Excel 舍入。读取整数时，带非零小数或超出目标类型范围的值会报错。需要保留前导零的编号直接声明成 `String`。

```java
@ExcelProperty("订单编号")
private String orderCode;

@ExcelProperty("金额")
private BigDecimal amount;

@ExcelProperty("创建时间")
@DateTimeFormat("yyyy-MM-dd HH:mm:ss")
private LocalDateTime createTime;
```

日期格式注解使用 `org.apache.fesod.sheet.annotation.format.DateTimeFormat`。例如 `"00125"` 会保留为文本，`2026-01-05 09:30:00` 按指定格式显示。

## 填写模板与下拉选项

### 下载空白填写模板

用空集合导出 `UserImportDTO`，用户会得到一份含五列表头的 `用户导入模板.xlsx`。用户名和状态标红，用户名带填写批注，状态列自动列出“启用”和“禁用”。

```java
ExcelBuilder.of(List.of(), UserImportDTO.class)
        .sheetName("用户资料")
        .filename("用户导入模板")
        .dropdownRows(2_000)
        .toResponse(response);
```

### 普通下拉和两级联动

[DropDownOptions](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/DropDownOptions.java) 按 Java 字段名匹配列。单列下拉传入业务层查询到的可选名称，例如 `List<String> deptNames`。

```java
ExcelBuilder.writer(UserImportDTO.class)
        .sheetName("用户资料")
        .options(List.of(DropDownOptions.of("deptName", deptNames)))
        .toResponse(response);
```

如果选定主部门后只能选择该部门的可用岗位，可以改用 `linked`。下面用两个部门说明传参结构。实际选项由业务层按授权范围准备。

```java
Map<String, List<String>> postsByDept = new LinkedHashMap<>();
postsByDept.put("研发部", List.of("开发工程师", "测试工程师"));
postsByDept.put("运营部", List.of("运营专员", "内容编辑"));

ExcelBuilder.writer(UserImportDTO.class)
        .sheetName("用户资料")
        .options(List.of(DropDownOptions.linked("deptName", "postName", postsByDept)))
        .toResponse(response);
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `of(String fieldName, List<String> options)` | `DropDownOptions` | 为单个字段指定下拉文本 |
| `linked(String fieldName, String nextFieldName, Map<String, List<String>> options)` | `DropDownOptions` | 指定父字段、子字段和每个父选项对应的子选项列表 |
| `getFieldName()` | `String` | 读取单列或父列字段名 |
| `getOptions()` | `List<String>` | 读取单列选项或全部父选项 |
| `getNextFieldName()` | `String` | 读取子字段名，普通下拉为 `null` |
| `getNextOptions()` | `Map<String, List<String>>` | 读取父子选项映射，普通下拉为空 Map |

- 显式选项覆盖同一列的注解选项。选项不能为空白，忽略大小写后也必须唯一。`dropdown(false)` 会关闭整次导出的下拉。
- 联动仅支持两级。父子列都要导出，同一子列只能关联一个父列。调整父项后，原子项可能仍在单元格中，导入时应再次校验部门、岗位、归属和权限。
- [ExcelSheetHandler](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/handler/ExcelSheetHandler.java) 把选项写入隐藏表。校验范围从实际表头的下一行开始，`dropdownRows` 控制可填写的行数，不限制导入总行数。

## 导入 Excel

### 读取上传文件

`file` 为接口收到的 `MultipartFile`。需要用户一次修正多行时，用 `failFast(false)` 收集错误。下面的代码放在能处理 `IOException` 的服务方法中。

```java
try (InputStream input = file.getInputStream()) {
    ExcelResult<UserImportDTO> result = ExcelBuilder.read(input, UserImportDTO.class)
            .sheetName("用户资料")
            .failFast(false)
            .maxErrors(100)
            .maxRows(50_000)
            .doRead();

    List<UserImportDTO> validRows = result.getList();
    List<String> messages = result.getErrors().stream().map(ExcelError::getDescription).toList();
    String summary = result.getAnalysis();
}
```

例如，文件包含 3 行非空数据，其中 1 行填写了无法识别的状态。此时 `summary` 为“共解析 3 行，成功 2 行，失败 1 行”，`validRows` 只包含通过转换和校验的 2 行。要求整份通过才写入时，先确认 `result.isSuccess()`，再由业务服务校验并保存。

### 选择工作表和读取方式

[ExcelReadBuilder](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/builder/ExcelReadBuilder.java) 默认读取第一张可见工作表，忽略空行。只需要成功列表、遇到错误就停止时，可直接用 `doReadSync()`。

```java
try (InputStream input = file.getInputStream()) {
    List<UserImportDTO> rows = ExcelBuilder.read(input, UserImportDTO.class)
            .sheetNo(0)
            .doReadSync();
}
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `sheetNo(int value)` | `ExcelReadBuilder<T>` | 按编号选表，从 `0` 开始。与 `sheetName` 同时指定时必须匹配同一张表 |
| `sheetName(String value)` | `ExcelReadBuilder<T>` | 按工作表名称精确匹配，名称不能为空白 |
| `headRowNumber(int value)` | `ExcelReadBuilder<T>` | 默认从模型推断。多级表头可显式设为 `2`，无表头设为 `0` 并在模型上指定列索引 |
| `password(String value)` | `ExcelReadBuilder<T>` | 指定打开加密工作簿的密码 |
| `autoTrim(boolean value)` | `ExcelReadBuilder<T>` | 是否自动去掉文本首尾空白，默认 `true` |
| `doRead()` | `ExcelResult<T>` | 读取单张表，返回解析结果 |
| `doReadAll()` | `ExcelResult<T>` | 按同一模型读取所有可见表，跳过隐藏表。不能同时指定表名或编号 |
| `doReadSync()` | `List<T>` | 读取单张表并返回成功列表，只要存在错误就抛出 `ExcelImportException` |
| `doReadAllSync()` | `List<T>` | 读取全部可见表并合并为一个列表，有错误时抛出异常 |

不同工作表使用不同模型时，为每张表重新打开输入流并按名称或编号分别读取。两个 `Sync` 方法都要求保留成功数据，不能搭配 `listener` 或 `batch`。

### 表头和字段校验

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `checkHead(boolean value)` | `ExcelReadBuilder<T>` | 默认 `true`。核对末级列名，指定索引时还要核对列的位置 |
| `validate(boolean value)` | `ExcelReadBuilder<T>` | 是否执行 Jakarta Validation，默认 `true` |
| `validationGroups(Class<?>... groups)` | `ExcelReadBuilder<T>` | 设置校验分组，未指定时使用默认分组 |
| `failFast(boolean value)` | `ExcelReadBuilder<T>` | 默认 `true`，首条行错误即中止。设为 `false` 可继续收集转换和字段校验错误 |
| `maxRows(long value)` | `ExcelReadBuilder<T>` | 本次读取允许的最大数据行数，跨表累计成功行和失败行，默认 100000 |
| `maxErrors(int value)` | `ExcelReadBuilder<T>` | 允许收集的错误行数上限，默认 100。达到上限立即抛出异常 |
| `registerConverter(Converter<?> converter)` | `ExcelReadBuilder<T>` | 注册本次读取使用的 Fesod 转换器 |

按名称匹配时，每个末级标题都要唯一。两列都叫“名称”时，分别用 `@ExcelProperty(value = "名称", index = 0)` 和 `index = 1` 指定位置。关闭字段校验仍会检查表头，关闭表头检查也仍会执行类型转换。

### 读取结果与错误位置

[ExcelResult](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/model/ExcelResult.java) 统计的是解析行数。使用分批处理时，成功计数也不能用来判断数据库已提交多少行。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `isSuccess()` | `boolean` | 已记录的失败行数是否为零 |
| `getTotalCount()` | `long` | 成功行数与失败行数之和 |
| `getSuccessCount()` | `long` | 通过解析和校验的行数 |
| `getFailureCount()` | `long` | 失败行数，同一行多个字段校验错误只计一行 |
| `getList()` | `List<T>` | 保留下来的成功数据，只读列表 |
| `getErrors()` | `List<ExcelError>` | 失败行详情，只读列表 |
| `getAnalysis()` | `String` | 返回总行数、成功行数和失败行数的中文摘要 |
| `addSuccess(T row, boolean retainRows)` | `void` | 监听器登记成功行，按 `retainRows` 决定是否保存行对象 |
| `addError(ExcelError error)` | `void` | 监听器登记错误并增加失败计数 |

例如，“用户资料”第 3 行的状态写成“待确认”。这列在模型中的 `index` 是 `4`，错误信息中显示为第 `5` 列。[ExcelError](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/model/ExcelError.java) 提供以下信息。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getSheetName()` | `String` | 工作表名称，例如“用户资料” |
| `getRowNumber()` | `int` | 从 1 开始的 Excel 实际行号，包含表头占用的行 |
| `getColumnNumber()` | `Integer` | 从 1 开始的列号，无法定位时为 `null` |
| `getFieldName()` | `String` | 转换错误对应的模型字段名，例如 `status`，无法定位时为 `null` |
| `getMessage()` | `String` | 错误原因。字段校验失败时合并同一行的字段名和校验提示 |
| `getDescription()` | `String` | 组合工作表、行号、可用的列号和错误原因，适合直接展示 |

字段校验错误按整行记录，`columnNumber` 和 `fieldName` 均为 `null`。例如用户名为空时，`getMessage()` 包含 `username：用户名不能为空`。

首错中止、错误数达到上限、行数超限、找不到工作表或表头不匹配时，会抛出 [ExcelImportException](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/exception/ExcelImportException.java)。通过 `getResult()` 取得中止时的 `ExcelResult<?>`。表头不匹配等错误可能还没有行记录，需同时读取异常消息。

```java
try (InputStream input = file.getInputStream()) {
    ExcelBuilder.read(input, UserImportDTO.class).doRead();
} catch (ExcelImportException exception) {
    ExcelResult<?> partial = exception.getResult();
    log.warn("用户资料导入中止，已解析 {} 行，原因为 {}", partial.getTotalCount(), exception.getMessage());
    throw exception;
}
```

### 分批和逐行处理

分批处理适合不想把所有成功行留在内存中的场景。下面的 `batchConsumer` 是业务服务提供的 `Consumer<List<UserImportDTO>>`。每批接收 500 条通过校验的记录，每张表结束时再处理不足 500 条的余量。

```java
try (InputStream input = file.getInputStream()) {
    ExcelResult<UserImportDTO> result = ExcelBuilder.read(input, UserImportDTO.class)
            .batch(500, batchConsumer)
            .doReadAll();
    long accepted = result.getSuccessCount();
}
```

需要同时取得原始行号时，可通过 [ExcelRowListener](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/ExcelRowListener.java) 的 `onRow(T row, AnalysisContext context)` 回调读取。例如，统计每个用户名首次出现的行号。

```java
Map<String, Integer> firstRows = new LinkedHashMap<>();
try (InputStream input = file.getInputStream()) {
    ExcelBuilder.read(input, UserImportDTO.class)
            .listener((row, context) -> firstRows.putIfAbsent(
                    row.getUsername(), context.readRowHolder().getRowIndex() + 1))
            .doRead();
}
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `listener(ExcelRowListener<T> listener)` | `ExcelReadBuilder<T>` | 每行转换和校验通过后调用，返回值为 `void` 的回调可读取行对象与上下文 |
| `batch(Consumer<List<T>> consumer)` | `ExcelReadBuilder<T>` | 按默认批量大小处理，只读列表按工作表分批 |
| `batch(int size, Consumer<List<T>> consumer)` | `ExcelReadBuilder<T>` | 指定每批行数，`size` 必须大于 0 |
| `retainRows(boolean value)` | `ExcelReadBuilder<T>` | 是否保留成功行。默认 `true`，配置任一回调后改为 `false`，需要保留时在回调配置之后再调用 `retainRows(true)` |

[DefaultExcelListener](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/DefaultExcelListener.java) 先执行逐行回调，再加入批次。业务回调抛出异常会中止读取并抛出 `ServiceException`，即使设置 `failFast(false)` 也会停止。先前已提交的批次不会自动撤销。要求全部成功或全部回滚时，可先完整校验再写入，或在业务服务中统一管理事务，并让失败触发回滚。

## 导出 Excel

### 选择列和调整样式

[ExcelExportBuilder](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/builder/ExcelExportBuilder.java) 可以设置文件名、工作表名、表头和列样式。比如，保留字典类型、标签和键值三列，统一设置宽度及行高。

```java
ExcelBuilder.of(list, SysDictDataExportVO.class)
        .sheetName("字典数据")
        .filename("字典清单")
        .includeFields(List.of("type", "label", "value"))
        .columnWidth(24)
        .rowHeight((short) 28, (short) 22)
        .toResponse(response);
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `sheetName(String value)` | `ExcelExportBuilder<T>` | 工作表名称，默认“数据”。需要符合 Excel 工作表命名规则 |
| `filename(String value)` | `ExcelExportBuilder<T>` | 下载文件名，省略时使用工作表名。自动补齐 `.xlsx` 或 `.zip` |
| `includeFields(Collection<String> value)` | `ExcelExportBuilder<T>` | 按 Java 字段名选择要导出的列 |
| `excludeFields(Collection<String> value)` | `ExcelExportBuilder<T>` | 按 Java 字段名排除列 |
| `orderByIncludeColumn(boolean value)` | `ExcelExportBuilder<T>` | 是否按 `includeFields` 的顺序排列，默认 `false`。需要动态排序时避免把列索引写死 |
| `needHead(boolean value)` | `ExcelExportBuilder<T>` | 是否生成表头，默认 `true` |
| `freezeHead(boolean value)` | `ExcelExportBuilder<T>` | 是否冻结表头，默认 `true` |
| `columnWidth(int value)` | `ExcelExportBuilder<T>` | 固定列宽，可取 1 至 255。省略时按内容自适应 |
| `rowHeight(short head, short content)` | `ExcelExportBuilder<T>` | 分别设置表头和数据行高度，两项取值均为 1 至 409 |
| `password(String value)` | `ExcelExportBuilder<T>` | 给输出工作簿设置打开密码 |
| `dropdown(boolean value)` | `ExcelExportBuilder<T>` | 是否生成下拉校验，默认 `true` |
| `options(List<DropDownOptions> value)` | `ExcelExportBuilder<T>` | 传入普通下拉或联动下拉选项 |
| `dropdownRows(int value)` | `ExcelExportBuilder<T>` | 从首个数据行起应用下拉校验，默认 1000 行。连同表头不能超出 Excel 行数上限 |
| `merge()` | `ExcelExportBuilder<T>` | 开启带 `@CellMerge` 的列合并，默认关闭 |
| `registerConverter(Converter<?> converter)` | `ExcelExportBuilder<T>` | 为本次导出注册 Fesod 转换器 |
| `registerWriteHandler(Supplier<? extends WriteHandler> factory)` | `ExcelExportBuilder<T>` | 传入写处理器工厂，每个工作簿分别创建处理器 |

### 合并相邻单元格

在导出 VO 上标注要合并的列。例如，同一部门下有多个岗位，可按部门 ID 合并连续的相同部门名称。

```java
@ExcelProperty("部门编号")
private Long deptId;

@ExcelProperty("部门名称")
@CellMerge(mergeBy = "deptId")
private String deptName;

@ExcelProperty("岗位名称")
private String postName;
```

导出时显式开启 `merge()`。下面的 `PostExportVO` 表示包含上述三个字段的导出模型，`rows` 已按部门和岗位排序。

```java
ExcelBuilder.of(rows, PostExportVO.class).sheetName("部门岗位").merge().toResponse(response);
```

[CellMergeHandler](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/handler/CellMergeHandler.java) 比较相邻行的原始值。当前字段非空且值相同，`mergeBy` 指定的依赖字段也全部相同时才合并。省略 `mergeBy` 时只比较当前字段。依赖字段必须在导出列中。合并可以跨写入批次，空白值或换表会中断分组。合并后只保留首行的值，后续还要逐行导入的字段应保持独立。

### 大批量导出

**按页码查询。** `pages` 从第 1 页开始请求数据。以下示例在[登录日志服务](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysLoginLogServiceImpl.java)的查询条件上演示分页写法。用 `IService.page` 每次查询 500 行，按登录时间和主键稳定排序，保留原有筛选条件。

```java
Map<String, String> labels = dictDataService.getDictDataByType(LogStatus.DICTIONARY_TYPE)
        .stream().collect(Collectors.toMap(SysDictDataVO::getValue, SysDictDataVO::getLabel));

ExcelBuilder.writer(SysLoginLogVO.class)
        .sheetName("登录日志")
        .pages(pageNo -> {
            List<SysLoginLog> records = page(
                    new Page<>(pageNo, 500, false), getLoginLogQuery(query)).getRecords();
            List<SysLoginLogVO> rows = BeanConvertUtils.convertList(records, SysLoginLogVO.class);
            rows.forEach(row -> {
                String value = row.getStatus().toString();
                row.setStatusLabel(labels.getOrDefault(value, value));
            });
            return rows;
        })
        .batchSize(1_000)
        .rowsPerSheet(50_000)
        .toResponse(response);
```

**按游标查询。** 项目中的 `exportLoginLogs` 实际使用 `cursor`。第一次回调接收 `null`，之后接收上一批的最后一个 [SysLoginLogVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/loginlog/SysLoginLogVO.java)。下面沿用上面的 `labels`，每次只查游标之后的 500 行。

```java
ExcelBuilder.writer(SysLoginLogVO.class)
        .sheetName("登录日志")
        .cursor(lastRow -> {
            LambdaQueryWrapper<SysLoginLog> wrapper = getLoginLogQuery(query);
            if (lastRow != null) {
                // 登录时间相同时继续按主键倒序，避免漏掉同一时刻的其他记录。
                wrapper.and(cursor -> cursor.lt(SysLoginLog::getLoginTime, lastRow.getLoginTime())
                        .or(sameTime -> sameTime.eq(SysLoginLog::getLoginTime, lastRow.getLoginTime())
                                .lt(SysLoginLog::getId, lastRow.getId())));
            }
            List<SysLoginLog> records = page(new Page<>(1, 500, false), wrapper).getRecords();
            List<SysLoginLogVO> rows = BeanConvertUtils.convertList(records, SysLoginLogVO.class);
            for (SysLoginLogVO row : rows) {
                String value = row.getStatus().toString();
                row.setStatusLabel(labels.getOrDefault(value, value));
            }
            return rows;
        })
        .toResponse(response);
```

两种查询都要在读完时返回空集合。返回 `null` 会报错，最后一批不足 500 条仍会继续请求下一批。[ExcelPageIterator](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/ExcelPageIterator.java) 的 `hasNext()` 返回 `boolean`，当前批次耗尽时会请求下一批。`next()` 返回下一条 `T`，数据耗尽后再调用会抛出 `NoSuchElementException`。

**分表和 ZIP。** `batchSize` 控制每次写入多少行，`rowsPerSheet` 控制一张表放多少行，`zip` 控制一个文件放多少行。这三项都不会改变业务查询的分页大小。

```java
ExcelBuilder.of(list, SysDictDataExportVO.class)
        .sheetName("字典数据")
        .filename("字典清单")
        .rowsPerSheet(5_000)
        .zip(10_000)
        .toResponse(response);
```

如果有 12000 条记录，浏览器会下载 `字典清单.zip`。其中 `数据_1.xlsx` 含“字典数据”和“字典数据_2”两张表，各 5000 条数据。`数据_2.xlsx` 含剩余 2000 条。即使没有数据或只有一个文件，输出仍为 ZIP。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `pages(IntFunction<? extends Collection<T>> provider)` | `ExcelExportBuilder<T>` | 按页码提供集合，页码从 1 递增。与 `cursor` 任选一种 |
| `cursor(Function<T, ? extends List<T>> provider)` | `ExcelExportBuilder<T>` | 按上一批最后一行提供下一批列表，排序条件要与游标条件一致 |
| `batchSize(int value)` | `ExcelExportBuilder<T>` | 每次写入的最大行数，必须大于 0，默认 1000 |
| `rowsPerSheet(int value)` | `ExcelExportBuilder<T>` | 单表数据行上限，取值 1 至 1000000，默认 1000000。后续表名追加 `_2`、`_3` |
| `zip(int rowsPerFile)` | `ExcelExportBuilder<T>` | 每个工作簿的数据行数，必须大于 0。可与自动分表同时使用 |

数据量大时，优先用 `writer` 配合 `pages` 或 `cursor` 直接输出到响应或文件。`of` 接收的集合已经在内存中，单独调小 `batchSize` 无法减少查询时加载的记录数。

### 多工作表导出

同一个工作簿可以同时写入[字典类型](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/dict/SysDictTypeExportVO.java)和[字典数据](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/dict/SysDictDataExportVO.java)。`types` 和 `list` 分别是这两个导出模型的集合。

```java
ExcelBuilder.writer(SysDictTypeExportVO.class)
        .sheetName("字典类型")
        .filename("字典汇总")
        .toResponse(response, workbook -> {
            workbook.write(types);
            workbook.configureSheet("字典数据", SysDictDataExportVO.class,
                    sheet -> sheet.includeColumnFieldNames(List.of("type", "label", "value")));
            workbook.write("字典数据", SysDictDataExportVO.class, list);
        });
```

| ExcelWriterSession 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `write(Collection<T> data)` | `void` | 向默认工作表追加本批数据 |
| `write(String sheetName, Class<R> headType, Collection<R> data)` | `void` | 向指定工作表追加数据，首次写入时自动创建。`R` 为该表的行类型 |
| `configureSheet(String sheetName, Class<?> headType, Consumer<ExcelWriterSheetBuilder> configuration)` | `void` | 首次写入前配置单张表，只能配置一次。表名和编号由会话管理 |
| `finishSession()` | `void` | 结束会话，回调退出时组件自动执行 |

[ExcelWriterSession](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/ExcelWriterSession.java) 按表名识别工作表，忽略大小写。同名表只能使用同一模型。回调期间应在当前线程显式调用 `write`，不要把会话留给异步任务。回调模式由业务代码分配工作表和控制行数，不执行自动分表，不能同时设置 `zip`。

### 文件输出方式

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `toResponse(HttpServletResponse response)` | `void` | 按下载附件写入 HTTP 响应 |
| `toResponse(HttpServletResponse response, Consumer<ExcelWriterSession<T>> consumer)` | `void` | 用多表写入回调输出到 HTTP 响应 |
| `toStream(OutputStream output)` | `void` | 写入调用方提供的输出流，不关闭该流 |
| `toStream(OutputStream output, Consumer<ExcelWriterSession<T>> consumer)` | `void` | 用多表写入回调输出到指定流 |
| `toFile(Path path)` | `void` | 写入指定路径并关闭文件流，文件扩展名由调用方指定 |
| `toBytes()` | `byte[]` | 将整个文件放入内存并返回字节数组，适合小文件 |

## 填充已有模板

### 填充标题和明细

<a href="/excel/dictionary.xlsx" download="dictionary.xlsx">下载字典明细模板（.xlsx）</a>，将它放到 `whim-start/src/main/resources/excel/dictionary.xlsx`。文件中有一张“字典明细”工作表，可以直接使用项目里的字典数据列表填充。

```java
List<SysDictDataExportVO> list = dictService.getDictDataExportList(query);
ExcelBuilder.template("excel/dictionary.xlsx")
        .filename("字典明细")
        .data(Map.of("title", "系统字典数据清单"))
        .list("items", list)
        .toResponse(response);
```

`data` 会把 B2 的 `{title}` 替换为“系统字典数据清单”。`list` 会从第 6 行开始，每条记录填一行。模板里使用的是 Java 属性名，和工作表显示的列名可以不同。

| 行号 | B 列 | C 列 | D 列 | E 列 | F 列 |
| --- | --- | --- | --- | --- | --- |
| 第 5 行 | 字典类型 | 字典标签 | 字典键值 | 排序 | 备注 |
| 第 6 行 | `{items.type}` | `{items.label}` | `{items.value}` | `{items.sort}` | `{items.remark}` |

例如，传入两条数据时，明细写到第 6、7 行。键值列使用文本格式，`"001"` 和 `"002"` 会保留前导零，排序列仍为数字。

没有前缀的列表占位符写成 `{.label}`，对应 `.data(list)`。有前缀时，`{items.label}` 中的 `items` 必须与 `.list("items", list)` 一致。需要用户下载后逐行填写的空模板，直接用[空集合导出](#下载空白填写模板)即可。

### 多个列表和多个工作表

在同一张表中填充标题和多个命名列表时，用 `multiList`。例如，模板上分别写入 `{title}`、`{types.name}` 和 `{items.label}`。

```java
ExcelBuilder.template("excel/summary.xlsx")
        .multiList(Map.of("title", "字典汇总", "types", types, "items", list))
        .toResponse(response);
```

如果自定义模板有两张工作表，第一张按行列出字典类型，第二张按列展开字典标签，可以分别设置填充方向。

```java
ExcelBuilder.template("excel/two-sheets.xlsx")
        .sheet(0).list("types", types)
        .sheet(1).horizontal(true).list("items", list)
        .toResponse(response);
```

`sheet`、`horizontal` 和 `forceNewRow` 只影响之后登记的填充操作。下载的示例文件只有一张表，上面两个示例需要相应布局的自定义模板。

| ExcelTemplateBuilder 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `filename(String value)` | `ExcelTemplateBuilder` | 设置下载文件名，默认“模板数据” |
| `password(String value)` | `ExcelTemplateBuilder` | 设置输出工作簿的密码 |
| `sheet(int value)` | `ExcelTemplateBuilder` | 选择模板中的工作表，编号从 0 开始，默认选择第 1 张 |
| `forceNewRow(boolean value)` | `ExcelTemplateBuilder` | 默认 `true`，纵向填充时为明细插入新行，保留下方内容。大列表会增加内存开销 |
| `horizontal(boolean value)` | `ExcelTemplateBuilder` | 默认 `false`，按行向下填充。设为 `true` 后向右填充 |
| `data(Object data)` | `ExcelTemplateBuilder` | 填充单个对象、变量 Map 或无前缀的列表 |
| `list(String prefix, Collection<?> rows)` | `ExcelTemplateBuilder` | 按非空前缀填充命名列表，空列表传 `List.of()` |
| `multiList(Map<String, ?> data)` | `ExcelTemplateBuilder` | 把 Map 中的集合按键名作为列表填充，其他值作为普通变量 |
| `multiSheet(List<? extends Map<String, ?>> data)` | `ExcelTemplateBuilder` | 列表第 1 项填到第 1 张表，依次调用 `multiList` |
| `registerConverter(Converter<?> converter)` | `ExcelTemplateBuilder` | 为模板填充注册 Fesod 转换器 |
| `registerWriteHandler(Supplier<? extends WriteHandler> factory)` | `ExcelTemplateBuilder` | 为模板填充注册写处理器工厂 |
| `toResponse(HttpServletResponse response)` | `void` | 下载填充后的工作簿 |
| `toStream(OutputStream output)` | `void` | 填充后写入指定输出流，由调用方关流 |
| `toFile(Path path)` | `void` | 填充后写入指定文件并关闭文件流 |
| `toBytes()` | `byte[]` | 返回完整工作簿的字节数组 |

[ExcelTemplateBuilder](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/builder/ExcelTemplateBuilder.java) 默认沿用模板布局。需要下拉、批注或合并区域时，可以预先在文件中设置。前文的 `options`、`dropdownRows` 和 `merge` 属于普通导出构造器。

## 下载响应与扩展

### ExcelResponseUtils

普通下载用 `toResponse` 即可。业务已经有自己的输出流写入逻辑时，可用 [ExcelResponseUtils](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/utils/ExcelResponseUtils.java) 设置附件名和响应头。

```java
ExcelResponseUtils.write(response, "字典数据", false, output ->
        ExcelBuilder.of(list, SysDictDataExportVO.class).sheetName("字典数据").toStream(output));
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `write(HttpServletResponse response, String filename, boolean zip, Consumer<OutputStream> writer)` | `void` | 准备响应并把输出流交给回调。写入失败且响应尚未提交时清空缓冲区并移除附件名和内容类型 |
| `prepare(HttpServletResponse response, String filename, boolean zip)` | `void` | 只设置响应头，文件内容由调用方写入 |

`zip` 为 `false` 时使用 `.xlsx` 和工作簿内容类型，为 `true` 时使用 `.zip` 和 `application/zip`。该标记只决定响应头，实际写入 ZIP 要调用 `.zip(rowsPerFile)`。文件名不能为空白或含有控制字符、正斜杠、反斜杠。响应已经提交后不能再设置下载头。

### 自定义转换器和写处理器

读取、导出和模板填充均支持 `registerConverter`。自定义写处理器以工厂形式注册，例如使用 Fesod 的列宽策略。普通导出已内置列宽设置，下面为模板填充注册 `org.apache.fesod.sheet.write.style.column.SimpleColumnWidthStyleStrategy`。

```java
ExcelBuilder.template("excel/dictionary.xlsx")
        .registerWriteHandler(() -> new SimpleColumnWidthStyleStrategy(24))
        .data(Map.of("title", "字典清单"))
        .list("items", list)
        .toStream(output);
```

如果自定义转换器需要复用字段上的字典或枚举配置，可以在转换期间访问 [ExcelOperationContext](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/core/ExcelOperationContext.java)。映射只在本次操作中缓存，直接在操作外调用 `current()` 会抛出 `IllegalStateException`。

```java
ExcelOperationContext context = ExcelOperationContext.current();
Map<String, String> labels = context.getMapping(property.getField());
Map<String, String> codes = context.getReverseMapping(property.getField());
```

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `current()` | `ExcelOperationContext` | 在组件的读写或填充回调中获取当前上下文 |
| `getMapping(Field field)` | `Map<String, String>` | 读取字段的编码到显示文本映射 |
| `getReverseMapping(Field field)` | `Map<String, String>` | 读取字段的显示文本到编码映射 |
| `execute(Supplier<T> action)` | `T` | 在当前实例绑定的作用域内执行操作并返回结果，通常由 `ExcelService` 调用 |

## 默认配置

[ExcelProperties](../../../../../whim-framework/whim-excel/src/main/java/com/whim/excel/config/properties/ExcelProperties.java) 提供以下默认值。无需额外配置即可使用，单次任务显式传入的参数优先。

```yaml
whim:
  excel:
    max-import-rows: 100000
    max-errors: 100
    batch-size: 1000
    dropdown-rows: 1000
```

| 配置项 | 允许范围 | 生效位置 |
| --- | --- | --- |
| `max-import-rows` | 大于 0 | 一次导入的最大数据行数，单次用 `maxRows` 覆盖 |
| `max-errors` | 大于 0 | 收集的错误行数上限，单次用 `maxErrors` 覆盖 |
| `batch-size` | 1 至 100000 | 导入回调和导出写入的默认批量大小，单次用 `batch(size, consumer)` 或 `batchSize` 覆盖 |
| `dropdown-rows` | 1 至 1048575 | 下拉校验覆盖的数据行数，单次用 `dropdownRows` 覆盖 |
