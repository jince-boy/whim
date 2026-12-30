---
description: 使用 whim-file 将文件保存到本地、MinIO 或阿里云 OSS，读取文件元数据，流式下载附件，生成图片缩略图，上传分片并恢复中断的任务。以腾讯云 COS 和七牛云 Kodo 为例说明如何扩展存储平台。
---

# whim-file

`whim-file` 提供本地、MinIO 和阿里云 OSS 三种存储实现，支持上传、下载、查询、删除、图片缩略图和分片传输。

业务自己管理附件时，注入 [FileStorageService](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/FileStorageService.java)，保存上传返回的存储位置。如果要在管理后台查看文件、按文件 ID 下载或恢复上传任务，注入 [ISysFileService](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/ISysFileService.java)。

| 需求 | 用法 |
| --- | --- |
| 保存附件并取得文件大小、类型和存储位置 | [普通上传](#普通上传)、[上传返回的信息](#上传返回的信息) |
| 在文件管理中生成一条文件记录 | [登记到系统文件管理](#登记到系统文件管理) |
| 切换本地目录、存储桶或默认实例 | [配置存储](#配置存储) |
| 接入腾讯云 COS、七牛云 Kodo 等新平台 | [存储扩展](#存储扩展)、[接入后台文件管理](#接入后台文件管理) |
| 读取文件、生成下载地址、删除附件 | [查询与删除](#查询与删除)、[下载文件](#下载文件) |
| 上传大文件，暂停后补传缺失分片 | [分片上传与断点续传](#分片上传与断点续传) |
| 查询分片清单、合并或终止存储会话 | [分片存储接口](#分片存储接口) |
| 处理路径、校验文件类型、生成 PNG 预览 | [文件工具](#文件工具)、[图片缩略图](#imagethumbnailgenerator-图片缩略图) |

## 引入模块

在使用文件存储的业务模块中添加依赖。项目的 [whim-system](../../../../../whim-modules/whim-system/pom.xml)、[whim-plugin](../../../../../whim-modules/whim-plugin/pom.xml) 和 [whim-start](../../../../../whim-start/pom.xml) 已经引入。

```xml
<dependency>
    <groupId>com.whim</groupId>
    <artifactId>whim-file</artifactId>
</dependency>
```

[FileStorageAutoConfiguration](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/config/FileStorageAutoConfiguration.java) 默认启用。主应用已经配置本地存储。在使用 `@RequiredArgsConstructor` 的 Service 中注入 `com.whim.file.FileStorageService`。

```java
private final FileStorageService fileStorageService;
```

## 普通上传

### 保存附件

在业务服务中接收 `MultipartFile file`，将它放入默认存储的 `attachments` 目录。`MetaData` 位于 `com.whim.file.model` 包。

```java
MetaData saved = fileStorageService.upload(file, options -> options.storagePath("attachments"));
String platform = saved.getPlatform();
String configName = saved.getPlatformConfigName();
String objectKey = saved.getObjectKey();
```

例如，上传 `说明书.pdf` 后，`objectKey` 形如 `attachments/9f71c6bbfe2941ab8d56aa043ea968f1.pdf`。只需要默认存储和自动文件名时，直接调用 `fileStorageService.upload(file)`。

**请一起保存 `platform`、`platformConfigName` 和 `objectKey`。** 默认存储改变后，旧文件仍要按原来的三个值读取。需要按原名下载时，另存原始文件名。直接调用该服务只写入存储，文件索引和业务关联由调用方维护。

[插件附件服务](../../../../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/service/impl/PluginAttachmentServiceImpl.java) 按安装版本生成对象路径，保存平台和配置名。如果附件索引所在事务回滚，服务会清理已经上传的对象。

### 支持的输入类型

| FileStorageService 上传方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `upload(Object file)` | `MetaData` | 写入默认存储，自动生成文件名 |
| `upload(Object file, Consumer<FileHandler.Builder> configurator)` | `MetaData` | 指定存储实例、对象路径等选项后上传 |

| `file` 的类型 | 读取方式 | 默认文件名依据 |
| --- | --- | --- |
| `MultipartFile` | 读取表单文件的大小、类型和输入流 | 原始文件名 |
| `File`、`Path` | 读取服务器本地文件 | 路径末尾的文件名 |
| `byte[]` | 直接读取字节数组 | 无原始名称，默认使用 `.bin` |
| `InputStream` | 流式读取，初始大小记为 `-1` | 无原始名称，默认使用 `.bin` |
| `URI` | 从允许的 HTTP 或 HTTPS 主机读取 | URI 路径 |

自动命名使用 32 位 UUID，保留由 1 至 16 个英文字母或数字组成的扩展名。缺少有效扩展名时使用 `.bin`。`upload` 结束后会关闭已打开的文件源，包括传入的 `InputStream`。路径字符串和 URL 字符串需要先分别转换为 `Path` 和 `URI`。

例如，将导出的 Excel 字节保存到 `reports` 目录。显式命名时要保留文件后缀，避免不同报表使用同一个对象键。

```java
byte[] content = ExcelBuilder.of(list, SysDictDataExportVO.class).toBytes();
MetaData report = fileStorageService.upload(content, options -> options
        .storagePath("reports")
        .fileName(IdUtils.uuid32() + ".xlsx"));
```

这里的 `list` 是 [字典数据列表](./whim-excel.md#列表导出)，`IdUtils` 来自 [whim-core](./whim-core.md#idutils-生成-uuid)。大文件可直接传 `Path` 或输入流。

### 指定存储和对象路径

[FileHandler.Builder](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/handler/FileHandler.java) 允许两种路径写法。可以用 `storagePath` 加 `fileName`，也可以把完整的相对路径交给 `objectKey`。两种写法不能混用。

```java
MetaData saved = fileStorageService.upload(file, options -> options
        .platform("minio")
        .platformConfigName("assets")
        .objectKey("manuals/" + StoragePath.generateFileName(file.getOriginalFilename())));
```

| FileHandler.Builder 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `platform(String value)` | `FileHandler.Builder` | 选择平台。内置值为 `local`、`minio`、`aliyunOss`，区分大小写 |
| `platformConfigName(String value)` | `FileHandler.Builder` | 选择该平台下配置的 `name` |
| `objectKey(String value)` | `FileHandler.Builder` | 指定相对存储根目录的完整对象键，如 `manuals/guide.pdf` |
| `storagePath(String value)` | `FileHandler.Builder` | 指定相对目录，如 `manuals/2026`，不加首尾斜杠 |
| `fileName(String value)` | `FileHandler.Builder` | 指定文件名，不能包含目录。上传时省略会自动生成 |
| `contentType(String value)` | `FileHandler.Builder` | 校验调用方声明的媒体类型，普通上传实际使用文件头检测结果 |
| `build()` | `FileHandler` | 取得本次选项。通过服务的回调传参时由服务自动调用 |

`FileHandler` 提供 `getPlatform()`、`getPlatformConfigName()`、`getObjectKey()`、`getStoragePath()`、`getFileName()` 和 `getContentType()` 读取对应设置。指定固定键前要确认允许替换同名对象。业务上传应由服务端决定目标路径。

### 上传返回的信息

[MetaData](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/model/MetaData.java) 包含以下七个字段。下表以本地存储为例。

| 字段 | Java 类型 | 读取方法 | 含义 |
| --- | --- | --- | --- |
| `platform` | `String` | `getPlatform()` | 存储平台，例如 `local` |
| `platformConfigName` | `String` | `getPlatformConfigName()` | 该平台下的配置名，例如 `local` |
| `objectKey` | `String` | `getObjectKey()` | 完整相对路径，包含目录和文件名，不含本地根目录或云端前缀 |
| `fileName` | `String` | `getFileName()` | 存储端文件名，即对象键的最后一段 |
| `storagePath` | `String` | `getStoragePath()` | 对象键中的目录部分，根目录下的文件返回空字符串 |
| `fileSize` | `Long` | `getFileSize()` | 已保存的文件大小，单位为字节 |
| `contentType` | `String` | `getContentType()` | 上传时根据文件头识别的媒体类型，缺少类型时使用 `application/octet-stream` |

重新调用 `getFileMetaData` 时，本地文件由操作系统探测类型，云端读取对象的存储属性。MinIO 和 OSS 将原文件按附件写入，查到的类型可能是 `application/octet-stream`。业务需要上传时识别的类型时，应将其随文件记录一起保存。

### 登记到系统文件管理

需要取得系统文件 ID 时，在依赖 `whim-system` 的业务服务中注入 `ISysFileService`。下面的 `fileService` 是该接口的实例，`file` 是上传的 `MultipartFile`。

```java
SysFileUploadDTO upload = new SysFileUploadDTO();
upload.setFile(file);
upload.setUploadSource("fileManagement");
SysFileVO savedFile = fileService.addFile(upload);
Long fileId = savedFile.getId();
```

[SysFileUploadDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/file/SysFileUploadDTO.java) 的 `file` 必须非空，`uploadSource` 默认是 `fileManagement`，来源编码必须存在于 `sys_file_upload_source` 字典。其他业务可参考[用户头像上传](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysUserServiceImpl.java)，它使用 `userAvatar` 标识来源。

[SysFileVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/file/SysFileVO.java) 提供以下字段。系统文件 ID 用于关联业务记录，存储对象键用于定位文件。

| 分类 | 字段及含义 |
| --- | --- |
| 文件标识 | `id` 为文件记录 ID，`uploadSource` 为上传来源 |
| 存储位置 | `storageId` 为存储实例 ID，`storageName` 为存储名称，`platform` 为平台，`objectKey` 为对象键 |
| 文件名称 | `originalName` 为原始文件名，`fileName` 为存储文件名，`fileSuffix` 为原文件扩展名 |
| 文件属性 | `fileSize` 为字节数，`contentType` 为检测出的媒体类型 |
| 上传信息 | `createBy` 为创建人 ID，`createByName` 为创建人名称，`createTime` 为创建时间。上传响应可能没有填充创建人名称 |

后台普通上传使用 `POST /system/file/upload`，要求 `system:file:upload` 权限。以 `multipart/form-data` 提交 `file` 和 `uploadSource`。业务服务保存文件记录失败时，会尝试删除本次写入的对象。

## 配置存储

### 默认存储在哪里设置

| 调用入口 | 默认实例从哪里读取 | 修改方式 |
| --- | --- | --- |
| `FileStorageService`，例如插件附件 | [file.storage](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/config/properties/FileStorageProperties.java) 下的配置列表 | 在 [application.yml](../../../../../whim-start/src/main/resources/application.yml) 或运行环境中配置，重启应用后生效 |
| `ISysFileService`，例如文件管理、头像和公告图片 | `sys_file_storage` 中 `default_flag = 1` 的记录 | 在后台文件管理的存储配置中设置默认实例 |

主应用的 YAML 和[初始化脚本](../../../../../whim-start/src/main/resources/db/migration/V1__init.sql) 都使用本地目录 `/opt/data/file/`。**设置 `FILE_STORAGE_PATH` 只会修改 YAML 里的本地目录。** 如果后台上传仍使用旧目录，请检查后台的默认存储配置。切换默认实例只影响后续选择存储的操作，已有文件和已创建的任务继续使用原实例。

### 本地存储

下面是主应用的本地配置。[LocalFileStorageImpl](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/impl/LocalFileStorageImpl.java) 会创建目录并解析实际路径。应用进程需要有读写权限，目录不会自动映射成公开网址。

```yaml
file:
  storage:
    enabled: true
    default-storage: local
    default-config-name: local
    max-file-size: 200MB
    secret-key: ${FILE_STORAGE_SECRET_KEY:}
    local:
      - name: local
        base-path: ${FILE_STORAGE_PATH:/opt/data/file/}
```

例如，根目录配置为 `/opt/data/file/`，对象键为 `attachments/manual.pdf`，文件会保存在 `/opt/data/file/attachments/manual.pdf`。Windows 可将 `FILE_STORAGE_PATH` 设为 `D:/whim/files`。相对目录按应用启动时的工作目录解析。

### MinIO 和阿里云 OSS

下面的示例同时注册两个云端实例，默认选择 MinIO。只用一种存储时可删除另一组配置，并将 `default-storage` 和 `default-config-name` 同时指向保留的实例。示例中的环境变量名可按部署环境调整。

```yaml
file:
  storage:
    default-storage: minio
    default-config-name: assets
    minio:
      - name: assets
        url: ${MINIO_ENDPOINT}
        access-key: ${MINIO_ACCESS_KEY}
        secret-key: ${MINIO_SECRET_KEY}
        bucket: ${MINIO_BUCKET}
        base-path: attachments
    aliyun-oss:
      - name: archive
        url: ${OSS_ENDPOINT}
        access-key: ${OSS_ACCESS_KEY}
        secret-key: ${OSS_SECRET_KEY}
        bucket: ${OSS_BUCKET}
        region: ${OSS_REGION}
        base-path: documents
```

| 配置 | [MinIO](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/impl/MinioFileStorageImpl.java) | [阿里云 OSS](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/impl/AliyunOssFileStorageImpl.java) |
| --- | --- | --- |
| YAML 列表名 | `minio` | `aliyun-oss` |
| `default-storage` 或 `platform(...)` | `minio` | `aliyunOss` |
| `name` | 必填，示例为 `assets` | 必填，示例为 `archive` |
| `url` | 服务地址，包含协议和实际服务端口 | OSS 服务地址，包含协议 |
| `access-key`、`secret-key` | 访问标识和访问密钥，必填 | 访问标识和访问密钥，必填 |
| `bucket` | 已存在的存储桶，必填 | 已存在的存储桶，必填 |
| `region` | 可选 | 必填，填写桶所在地域 |
| `base-path` | 可选，桶内相对路径前缀 | 可选，桶内相对路径前缀 |

例如，将一份附件保存到 OSS 的 `archive` 实例，下面代码返回的 `objectKey` 以 `manuals/` 开头，桶内实际路径以 `documents/manuals/` 开头。下载时传回原始 `objectKey`，无需再拼接 `documents/`。

```java
MetaData archived = fileStorageService.upload(file, options -> options
        .platform("aliyunOss")
        .platformConfigName("archive")
        .storagePath("manuals"));
```

同一平台内 `name` 必须唯一，只能包含字母、数字、下划线和连字符。未指定平台时使用默认平台。在默认平台上省略配置名时，先使用 `default-config-name`。仍无配置名时取该平台第一个匹配实例。配置多个实例时建议明确指定名称。

后台新增云存储时，另需给主应用配置 `FILE_STORAGE_SECRET_KEY`，对应顶层 `file.storage.secret-key`。它是用于保存数据库中云存储凭据的主密钥，值为 32 字节随机数据的 Base64 编码。各实例的 `secret-key` 是访问云服务的凭据。主密钥需持久保存，更换后原有密文无法直接解密。

### 大小限制与超时

| 配置项 | 默认值 | 作用 |
| --- | --- | --- |
| `file.storage.enabled` | `true` | 为 `false` 时跳过本模块自动配置。主应用已有服务依赖相关 Bean |
| `file.storage.default-storage` | `local` | 默认平台，启动时必须能匹配到已注册的实例 |
| `file.storage.default-config-name` | 未指定 | 主应用显式设为 `local` |
| `file.storage.max-file-size` | `200MB` | 普通上传及系统分片任务的整文件上限，必须大于 0 且不超过 5 GiB |
| `file.storage.connect-timeout` | `10s` | 连接远程文件主机及云存储的等待时间 |
| `file.storage.read-timeout` | `30s` | 远程 URI 读取、MinIO 读写的等待时间 |
| `file.storage.request-timeout` | `5m` | 云存储单次请求的时限，普通上传读取文件时也会检查这个时间限制 |
| `file.storage.remote-allowed-hosts` | 空集合 | 可用 `URI` 上传的远程主机列表，默认不允许远程抓取 |
| `file.storage.upload-part-size-rules` | [四档规则](#分片大小) | 创建系统上传任务时选择分片大小 |

三个超时配置换算为毫秒后均须在 1 到 2147483647 之间。普通表单上传还受主应用 `spring.servlet.multipart.max-file-size` 和 `max-request-size` 限制，当前分别是 `200MB` 和 `201MB`。提高普通上传上限时要同时为整个请求预留表单开销。分片上传的每次 HTTP 请求只携带一个分片，整文件仍受 `file.storage.max-file-size` 限制。

### 从远程地址上传

在已有 `file.storage` 下加入允许抓取的主机。填写精确主机名，不加协议或路径。

```yaml
file:
  storage:
    remote-allowed-hosts:
      - files.example.com
```

```java
URI source = URI.create("https://files.example.com/manual.pdf");
MetaData copy = fileStorageService.upload(source, options -> options.storagePath("manuals"));
```

示例域名需替换为实际文件服务。主机名匹配忽略大小写，不支持通配符。仅接受 HTTP 的 80 端口和 HTTPS 的 443 端口，可省略默认端口。地址不能带用户信息或片段，组件不跟随重定向，远端须返回 HTTP 200。

## 查询与删除

从业务记录还原存储位置时，用 `Consumer<FileHandler.Builder>` 保存三个定位字段。以下变量来自服务端已经校验访问权限的附件记录。

```java
Consumer<FileHandler.Builder> location = options -> options
        .platform(platform)
        .platformConfigName(configName)
        .objectKey(objectKey);

boolean present = fileStorageService.exists(location);
MetaData metadata = fileStorageService.getFileMetaData(location);
```

只需要判断存在性时调用 `exists`。如果需要文件信息，可直接调用 `getFileMetaData`，避免重复请求。文件不存在时查询元数据会抛出异常。

| FileStorageService 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getStorage(String platform, String configName)` | `IFileStorage` | 按平台和配置名获取存储实例，找不到时抛出 `FileStorageException` |
| `exists(Consumer<FileHandler.Builder> configurator)` | `boolean` | 判断对象是否存在。存储连接故障会抛出异常 |
| `getFileMetaData(Consumer<FileHandler.Builder> configurator)` | `MetaData` | 获取已有文件的存储位置、大小和类型 |
| `deleteFile(Consumer<FileHandler.Builder> configurator)` | `boolean` | 按配置和对象键删除文件，调用正常结束时返回 `true` |
| `deleteFile(MetaData metadata)` | `boolean` | 使用元数据中的三个定位字段删除文件 |
| `close()` | `void` | 关闭该服务负责管理的内置存储实例，由 Spring 在销毁 Bean 时调用 |

业务确认可以删除独立附件后，执行下面的调用即可。删除操作成功返回 `true`，这个值不能证明对象此前一定存在。

```java
fileStorageService.deleteFile(metadata);
```

通过 `ISysFileService.addFile` 登记的文件应调用 `fileService.deleteFile(fileId)`，由系统服务维护文件记录和实际对象。后台对应 `DELETE /system/file/delete`，查询参数为 `id`，要求 `system:file:delete` 权限。只删除底层对象会留下失效的文件记录。

## 下载文件

### 流式下载

只需要转发文件时，使用 `writeToOutputStream`。下面的 `metadata` 是上传结果或查询到的元数据，`output` 是调用方提供的 `OutputStream`。

```java
fileStorageService.download(metadata).writeToOutputStream(output);
```

写入 HTTP 响应时，应先校验业务访问权限，再设置附件名和响应头。下面的代码可放在允许抛出 `IOException` 的下载方法中，`originalName` 为服务端保存的原始文件名。

```java
try (DownloadHandler download = fileStorageService.download(metadata)) {
    response.setContentType(FileUploadSecurity.DOWNLOAD_CONTENT_TYPE);
    response.setContentLengthLong(metadata.getFileSize());
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Content-Security-Policy", FileUploadSecurity.CONTENT_SECURITY_POLICY);
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
            .filename(originalName, StandardCharsets.UTF_8).build().toString());
    download.writeToOutputStream(response.getOutputStream());
}
```

`DownloadHandler` 位于 `com.whim.file.handler`，`FileUploadSecurity` 位于 `com.whim.file.support`。`HttpHeaders`、`ContentDisposition` 使用 `org.springframework.http` 下的类型。系统文件可直接调用 `fileService.downloadFile(fileId, response)`，后台对应 `GET /system/file/download`，查询参数为 `id`，要求 `system:file:download` 权限。实际写法见 [SysFileServiceImpl.downloadFile](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java)。

### 小文件和输入流

读取小文件时可指定内存上限。下面的 `location` 复用[查询与删除](#查询与删除)中的定位参数，最多读取 2 MiB。

```java
byte[] content = fileStorageService.download(location).toByteArray(2 * 1024 * 1024);
```

只读取一部分内容时，可在 `try` 中取得输入流。例如，读取前 64 个字节。

```java
try (DownloadHandler download = fileStorageService.download(location)) {
    byte[] prefix = download.getInputStream().readNBytes(64);
}
```

| FileStorageService 下载方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `download(Consumer<FileHandler.Builder> configurator)` | `DownloadHandler` | 用存储位置参数打开下载流 |
| `download(MetaData metadata)` | `DownloadHandler` | 根据上传结果或已有元数据打开下载流 |

| DownloadHandler 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `of(InputStream inputStream)` | `DownloadHandler` | 把已有输入流包装成下载处理器，供存储实现使用 |
| `getInputStream()` | `InputStream` | 获取当前流，读取完成后由调用方关闭处理器 |
| `consumeInputStream(Consumer<InputStream> consumer)` | `void` | 将流交给回调，回调结束自动关闭，需在回调中完成读取 |
| `toByteArray()` | `byte[]` | 全部读入内存，默认上限 20 MiB，完成后自动关闭输入流 |
| `toByteArray(int maximumBytes)` | `byte[]` | 按指定字节数限制读取，负数或超过上限时抛出 `FileStorageException` |
| `writeToOutputStream(OutputStream output)` | `void` | 将输入流复制到目标流并关闭输入流，目标流由调用方管理 |
| `close()` | `void` | 关闭输入流，可重复调用 |

每个 [DownloadHandler](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/handler/DownloadHandler.java) 只持有一条流，读取后需要再次下载时重新调用 `download`。`toByteArray` 超限会报错，不会返回截断内容。

### 临时下载地址

MinIO 和阿里云 OSS 支持生成临时 GET 地址。本地存储使用流式下载。下面的示例为已授权的云端文件生成有效期 5 分钟的下载地址。

```java
String url = fileStorageService.getFilePreSignedUrl(location, Duration.ofMinutes(5));
```

| FileStorageService 签名方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getFilePreSignedUrl(Consumer<FileHandler.Builder> configurator, Duration expiration)` | `String` | 生成下载签名地址，有效期为 1 秒到 7 天的整数秒 |
| `getFilePreSignedUrl(Consumer<FileHandler.Builder> configurator, Integer expire, TimeUnit unit)` | `String` | 按数值和时间单位设置有效期，例如 `5, TimeUnit.MINUTES` |
| `uploadFilePreSignedUrl(Consumer<FileHandler.Builder> configurator, Duration expiration)` | `String` | 当前禁用整文件单次直传，调用会抛出 `FileStorageException` |
| `uploadFilePreSignedUrl(Consumer<FileHandler.Builder> configurator, Integer expire, TimeUnit unit)` | `String` | 时间单位重载同样禁用。上传请用 `upload` 或分片任务 |

签名地址在有效期内可直接下载，生成前需确认调用人有权访问该文件。业务记录应保存存储位置，下载时按需签发临时地址。

## 分片上传与断点续传

项目已通过 [SysFileController](../../../../../whim-start/src/main/java/com/whim/controller/system/SysFileController.java) 和 [SysFileServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java) 提供上传任务。后台页面可以复用[文件请求函数](../../../../../whim-vue/src/views/system/file/hooks/api.ts)和[上传队列](../../../../../whim-vue/src/views/system/file/hooks/useFileUpload.ts)。以下接口均要求系统账号登录并具备 `system:file:upload` 权限。

| 操作 | 接口 | 参数与结果 |
| --- | --- | --- |
| 查询上限 | `GET /system/file/uploadLimit` | 返回允许的整文件大小，单位为字节 |
| 创建或恢复任务 | `POST /system/file/uploadTask` | JSON 提交文件信息及 `requestId`，返回上传任务 |
| 查询进度 | `GET /system/file/uploadTask` | 查询参数 `id` 为任务 ID，返回已确认分片 |
| 上传一片 | `POST /system/file/uploadPart` | 表单提交 `id`、`partNumber` 和二进制 `file`，返回操作结果 |
| 合并并登记 | `POST /system/file/completeUpload` | 查询参数 `id` 为任务 ID，成功后从任务中读取 `fileId` |
| 取消任务 | `DELETE /system/file/cancelUpload` | 查询参数 `id` 为任务 ID，返回任务状态 |

### 创建任务

[SysFileUploadTaskAddDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/file/SysFileUploadTaskAddDTO.java) 接收以下参数。`requestId` 在用户选择文件时生成，重试同一次上传时保留原值。

| 参数 | 类型 | 要求 |
| --- | --- | --- |
| `requestId` | `String` | 32 位小写十六进制字符串，同一用户重复提交时用于找回任务 |
| `originalName` | `String` | 原始文件名，必填，最长 255 个字符 |
| `fileSize` | `Long` | 总字节数，必须大于 0 且不超过服务端上限 |
| `contentType` | `String` | 文件媒体类型，必填，最长 255 个字符。浏览器未提供时可用 `application/octet-stream` |
| `uploadSource` | `String` | 上传来源字典编码，最长 64 个字符，默认 `fileManagement` |

例如，前端可以在文件选择事件中创建任务参数。`file` 为用户选中的浏览器 `File` 对象。

```ts
const request = {
  requestId: Array.from(crypto.getRandomValues(new Uint8Array(16)), byte =>
    byte.toString(16).padStart(2, '0'),
  ).join(''),
  originalName: file.name,
  fileSize: file.size,
  contentType: file.type || 'application/octet-stream',
  uploadSource: 'fileManagement',
}
```

同一用户用原 `requestId` 重试时，原始文件名、大小、上传来源和内容类型必须一致。任务归创建者所有，已过期或已取消时需要新的请求标识。重试时要使用原文件，不能仅凭同名和同大小断定内容一致。

### 任务返回哪些信息

创建、查询、完成和取消接口的 `data` 均为 [SysFileUploadTaskVO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/vo/file/SysFileUploadTaskVO.java)。前端对应 [FileUploadSession](../../../../../whim-vue/src/views/system/file/hooks/types.ts)。

| 字段 | Java 类型 | 含义 |
| --- | --- | --- |
| `id` | `Long` | 任务 ID，上传分片、查进度、合并和取消时使用 |
| `partSize` | `Integer` | 服务端确定的单片字节数，同一任务始终沿用 |
| `fileSize` | `Long` | 整个文件的字节数 |
| `uploadedParts` | `List<Integer>` | 已确认的分片编号，从 1 开始。续传时跳过这些编号 |
| `fileId` | `Long` | 完成后生成的系统文件 ID。尚未登记时为 `null` |
| `cancelled` | `Boolean` | 任务是否已取消 |
| `expiresAt` | `LocalDateTime` | 任务过期时间。创建、成功上传分片和完成文件登记时，都会设为当前时间的一天后 |

前端将 `id` 和 `fileId` 作为字符串传递。分片传完后仍要调用完成接口，拿到 `fileId` 才能将文件关联到业务记录。任务过期后，已登记的文件仍可通过 `fileId` 访问。

### 上传和续传示例

下面的函数复用项目现有请求封装。首次调用时省略 `taskId`。已有任务 ID 时先查询进度，创建请求的响应丢失时可用原 `request` 再次创建。`signal` 用于暂停当前传输，`onTaskReady` 用于保存任务 ID，`onProgress` 回传片号和当前片的上传百分比。

```ts
import * as api from '@/views/system/file/hooks/api'
import type { FileUploadTaskRequest } from '@/views/system/file/hooks/types'

async function uploadFile(
  file: File,
  request: FileUploadTaskRequest,
  signal: AbortSignal,
  onTaskReady: (id: string) => void,
  onProgress: (partNumber: number, percent: number) => void,
  taskId?: string,
) {
  const result = taskId
    ? await api.getFileUploadTask(taskId, signal)
    : await api.addFileUploadTask(request, signal)
  if (result.code !== 200) throw new Error(result.message)

  const task = result.data
  if (task.cancelled) throw new Error('上传任务已取消')
  if (task.fileId) return task.fileId
  if (Number(task.fileSize) !== file.size) throw new Error('文件大小与上传任务不一致')

  onTaskReady(task.id)
  const uploaded = new Set(task.uploadedParts)
  const count = Math.ceil(file.size / task.partSize)
  for (let partNumber = 1; partNumber <= count; partNumber++) {
    signal.throwIfAborted()
    if (uploaded.has(partNumber)) continue
    const start = (partNumber - 1) * task.partSize
    const part = file.slice(start, Math.min(start + task.partSize, file.size))
    const response = await api.uploadFilePart(
      { id: task.id, partNumber, file: part },
      percent => onProgress(partNumber, percent),
      signal,
    )
    if (response.code !== 200) throw new Error(response.message)
  }

  const completed = await api.completeFileUpload(task.id, signal)
  if (completed.code !== 200) throw new Error(completed.message)
  if (!completed.data.fileId) throw new Error('文件尚未完成登记')
  return completed.data.fileId
}
```

页面可以为每个文件保留一个任务 ID。下面的 `startOrResume` 复用选择文件时生成的 `request`。暂停后再次调用它，会使用新的 `AbortSignal` 查询同一任务。页面可根据 `progress` 显示当前分片进度。

```ts
let taskId: string | undefined
let controller: AbortController
let progress = { partNumber: 0, percent: 0 }

function startOrResume() {
  controller = new AbortController()
  return uploadFile(
    file,
    request,
    controller.signal,
    id => { taskId = id },
    (partNumber, percent) => { progress = { partNumber, percent } },
    taskId,
  )
}
```

例如，20 MiB 文件按 8 MiB 分片，会得到 8、8、4 MiB 三片。若查询结果中 `uploadedParts` 是 `[1, 3]`，只需补传第 2 片，再调用完成接口。后端逐片核对实际长度，最后一片上传实际剩余字节。

### 暂停、重试和清理

| 情况 | 处理方式 |
| --- | --- |
| 临时暂停 | 调用 `controller.abort()` 停止本次请求，保留文件和任务信息。请求中止后捕获异常并标记为暂停，恢复时调用 `startOrResume()` |
| 创建请求超时 | 复用同一个 `requestId` 和文件信息。已保存任务时会返回原任务，避免重复创建 |
| 分片响应丢失 | 重新获取 `uploadedParts`，以存储端已经确认的分片为准 |
| 合并响应丢失 | 完成登记后一天内可查任务取回 `fileId`。若 `fileId` 仍为空，可重试完成接口，服务会校验并登记已生成的对象 |
| 用户放弃上传 | 调用 `cancelFileUpload(id, signal)`。未完成任务会清理会话和未登记对象，已完成任务返回现有状态 |
| 任务过期 | 重新选择文件并创建新任务。清理任务首次延迟 1 小时，此后每次执行结束 1 小时后再次运行，每轮最多处理 100 条 |
| 存储会话已丢失 | 查询分片时可能抛出 [MissingUploadSessionException](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/exception/MissingUploadSessionException.java)。清理旧任务后使用新的请求标识上传 |

当前后台上传队列将 `File` 和任务信息保存在页面内存中。暂停后可在当前页面继续。刷新页面后，浏览器需要重新取得原文件，业务页面若需跨刷新恢复，还要保存任务 ID 或原请求信息。

### 分片大小

[主应用配置](../../../../../whim-start/src/main/resources/application.yml) 使用以下分档。命中多个下限时选最大的一个。分片大小在创建任务时保存，调整规则只影响之后创建的新任务。

```yaml
file:
  storage:
    upload-part-size-rules:
      - min-file-size: 0B
        part-size: 8MB
      - min-file-size: 100MB
        part-size: 16MB
      - min-file-size: 1GB
        part-size: 32MB
      - min-file-size: 10GB
        part-size: 64MB
```

`FileStorageProperties.isUploadPartSizeRulesValid()` 在启动时校验分档配置。规则从 `0B` 开始，下限严格递增。每片大小为 `5MB` 至 `64MB`，最后一片允许更小，单个任务最多 10000 片。

默认整文件上限为 `200MB`，文件刚好达到 `100MB` 时就使用 `16MB` 分片。当前组件允许的整文件上限最高为 5 GiB，因此 `10GB` 这一档不会命中。

## 分片存储接口

### 选择存储实例

业务需要自己管理附件或分片任务时，可通过 `getStorage` 获取 [IFileStorage](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/IFileStorage.java)。主应用的本地实例名为 `local`。以下代码从 Spring 管理的服务借用实例，使用完毕后由容器统一关闭。

```java
IFileStorage storage = fileStorageService.getStorage("local", "local");
if (!(storage instanceof MultipartFileStorage multipart)) {
    throw new ServiceException("当前存储未提供分片上传");
}
```

| 内置实现 | 分片如何写入 | `supportsDirectUpload()` | 临时下载地址 |
| --- | --- | --- | --- |
| 本地 | 后端通过 `uploadPart` 写入临时目录 | `false` | 不支持 |
| MinIO | 使用带 SHA-256 校验头的分片签名地址 | `true` | 支持 |
| 阿里云 OSS | 使用带 `Content-MD5` 的分片签名地址 | `true` | 支持 |

**当前管理后台统一把分片发到应用后端。** 后端计算单片摘要。本地直接写入，云端由后端申请 5 分钟有效的分片地址，再携带签名头发起 PUT 请求。前端只接触系统任务 ID，存储端的 `uploadId` 和云端凭据留在服务端。

### 创建会话与发送分片

[MultipartFileStorage](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/MultipartFileStorage.java) 继承 `IFileStorage`。下面以独立管理的附件为例，使用服务端生成的对象键创建会话。`originalName`、`contentType` 来自已经校验的文件信息。

```java
FileUploadSecurity.validateMetadata(originalName, contentType);
String key = "attachments/" + StoragePath.generateFileName(originalName);
String taskId = IdUtils.uuid32();
String uploadId = multipart.initiateUpload(key, contentType, taskId);
```

保存平台、配置名、`key` 和返回的 `uploadId`，后续上传、查询和合并要使用同一组值。本地存储要求 `taskId` 为 32 位小写十六进制字符串并将它用作 `uploadId`。云存储返回自己的会话标识。

下面的 `content` 是一片经过大小校验的 `byte[]`，`partNumber` 从 1 开始。`contentMd5` 和 `contentSha256` 是这片数据对应摘要的 Base64 编码。实际计算与上传见 [addFileUploadPart](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java)。

```java
String contentMd5 = Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("MD5").digest(content));
String contentSha256 = Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(content));

if (multipart.supportsDirectUpload()) {
    PartUploadSignature signature = multipart.getPartUploadSignature(
            key, uploadId, partNumber, content.length,
            contentMd5, contentSha256, Duration.ofMinutes(5));
    // 签名地址已经编码，使用 URI 保留查询参数，原样发送签名要求的请求头。
    try (HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()) {
        RestClientUtils.createRestClient(client, Duration.ofMinutes(5))
                .put().uri(URI.create(signature.getUrl()))
                .headers(headers -> signature.getHeaders().forEach(headers::set))
                .body(content).retrieve().toBodilessEntity();
    }
} else {
    try (InputStream input = new ByteArrayInputStream(content)) {
        multipart.uploadPart(key, uploadId, partNumber, input, content.length,
                contentMd5, contentSha256);
    }
}
```

`HttpClient` 使用 `java.net.http.HttpClient`。`RestClientUtils` 来自 [whim-core](./whim-core.md#restclientutils-http-请求)。分片请求正文为原始字节，不能再包成表单或改变内容长度。

| MultipartFileStorage 上传方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `initiateUpload(String key, String contentType, String taskId)` | `String` | 创建存储会话，返回用于后续操作的 `uploadId` |
| `supportsDirectUpload()` | `boolean` | 判断是否通过签名地址上传分片 |
| `getPartUploadSignature(String key, String uploadId, int partNumber, long size, String contentMd5, String contentSha256, Duration expiration)` | `PartUploadSignature` | 按对象键、会话、片号、字节数、摘要和有效期生成单片 PUT 地址及请求头 |
| `uploadPart(String key, String uploadId, int partNumber, InputStream input, long size, String contentMd5, String contentSha256)` | `void` | 在 `supportsDirectUpload()` 返回 `false` 时写入分片，校验长度和摘要。内置的 MinIO 和 OSS 使用签名地址 |

[PartUploadSignature](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/model/PartUploadSignature.java) 只包含本次上传所需的信息。

| 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getUrl()` | `String` | 当前分片的签名地址 |
| `getHeaders()` | `Map<String, String>` | 发送该片时必须携带的请求头，按原值传递 |

### 查询、合并和终止

先查询存储端确认的分片。合并前检查总片数、连续编号和每片长度，避免遗漏中间分片。`fileSize` 和 `partSize` 是任务创建时保存的整文件字节数和单片字节数。

```java
List<StoragePart> parts = multipart.getUploadedParts(key, uploadId);
long count = Math.ceilDiv(fileSize, partSize);
if (parts.size() != count) {
    throw new ServiceException("文件分片尚未上传完整");
}
for (int index = 0; index < parts.size(); index++) {
    StoragePart part = parts.get(index);
    long expected = Math.min(partSize, fileSize - (long) index * partSize);
    if (part.getPartNumber() != index + 1 || part.getSize() != expected) {
        throw new ServiceException("文件分片序号或大小不一致");
    }
}
MetaData saved = multipart.completeUpload(key, uploadId, parts, fileSize, contentType);
```

| MultipartFileStorage 会话方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getUploadedParts(String key, String uploadId)` | `List<StoragePart>` | 获取已确认的分片，用于续传和合并 |
| `completeUpload(String key, String uploadId, List<StoragePart> parts, long size, String contentType)` | `MetaData` | 提交有序分片清单并检查合并后的文件内容，返回文件元数据 |
| `abortUpload(String key, String uploadId)` | `void` | 终止会话并清理分片。已生成的正式对象需按业务状态单独处理 |

| StoragePart 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getPartNumber()` | `int` | 分片序号，第一片为 1 |
| `getSize()` | `long` | 当前片的实际字节数 |
| `getEtag()` | `String` | 存储端返回的分片标识，合并时使用，不能作为整个文件的摘要 |
| `getContentSha256()` | `String` | 分片 SHA-256 摘要。本地和 MinIO 使用该字段，OSS 分片清单中该字段为 `null` |

[StoragePart](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/model/StoragePart.java) 由存储实现返回。中断后想继续传输，应保留会话。明确放弃时才调用 `multipart.abortUpload(key, uploadId)`。如果合并时响应丢失，重试前先检查对象是否已经生成，再核对内容和文件大小。仅在确认对象尚未登记且需要清理时删除它。

## 存储扩展

以腾讯云 COS 和七牛云 Kodo 为例。**当前内置平台只有 `local`、`minio` 和 `aliyunOss`。** 下文的 `tencentCos`、`qiniuKodo`、实现类名以及 YAML 配置项都是扩展示例，完成对应开发后才能使用。

| 希望在哪里使用 | 需要实现什么 | 如何接入 |
| --- | --- | --- |
| 业务服务直接调用 `FileStorageService` | `IFileStorage` 的普通文件操作 | [注册自定义 Bean](#注册自定义-bean)或[增加内置配置列表](#增加内置配置列表)，任选一种 |
| 业务自己管理分片任务 | 普通文件操作和 `MultipartFileStorage` | 选用上面任一注册方式，再[实现分片上传](#实现分片上传) |
| 在后台配置存储，供文件管理、头像等业务使用 | `MultipartFileStorage`，包含普通文件操作 | [接入后台文件管理](#接入后台文件管理)，配置由数据库提供，无需为每条记录注册 Bean |

### 对照云平台参数

在存储实现所在模块引入对应的 Java SDK。放入框架时，在[根 POM](../../../../../pom.xml) 管理版本，在 [whim-file 的 POM](../../../../../whim-framework/whim-file/pom.xml) 声明依赖。只接入一家时只引入对应的 SDK。

| 项目中的约定 | 腾讯云 COS | 七牛云 Kodo |
| --- | --- | --- |
| 平台编码和实现类 | `tencentCos`、`TencentCosFileStorageImpl` | `qiniuKodo`、`QiniuKodoFileStorageImpl` |
| SDK 依赖 | [`com.qcloud:cos_api`](https://cloud.tencent.com/document/product/436/31355) | [`com.qiniu:qiniu-java-sdk`](https://developer.qiniu.com/products/kodo/0-java) |
| `accessKey`、`secretKey` | `SecretId`、`SecretKey` | `AccessKey`、`SecretKey` |
| `bucket` | 带 APPID 后缀的桶名，如 `manuals-1250000000` | 空间名称 |
| `region` | 桶所在地域，如 `ap-guangzhou` | 空间所在区域，按该区域选择上传服务 |
| `url`，后台字段为 `endpoint` | 本例填桶的 HTTPS 访问地址，按桶名和地域核对主机 | 本例填空间绑定的 HTTPS 下载域名，上传请求另按区域发送 |
| `basePath` | 桶内前缀，如 `contracts` | 空间内前缀，如 `reports` |

COS 的[桶名和访问地址](https://cloud.tencent.com/document/product/436/7750)中已包含桶标识。用桶名和地域构建 SDK 请求时，避免再次把桶名拼到完整域名前。七牛云的[私有资源下载](https://developer.qiniu.com/products/kodo/development-guidelines/download-process/1-download-private)和[分片上传](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface/1-upload-part)使用不同的地址和凭证。这里约定两种实现都显式配置地域，便于校验。若还需要单独指定上传域名，应增加专用配置字段并同步后台表单。

### 实现普通文件操作

参考 [AliyunOssFileStorageImpl](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/impl/AliyunOssFileStorageImpl.java)，在 `com.whim.file.storage.impl` 下新增实现类，继承 [BaseFileStorage](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/BaseFileStorage.java)。基类已经实现 [IFileStorage](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/storage/IFileStorage.java)，提供平台名、配置名和 `createMetaData(String key, long size, String contentType)`。需要分片时，类声明再加 `implements MultipartFileStorage`。

两个实现的构造器都接收 `FileStorageProperties.CloudStorageProperties config` 和 `FileStorageProperties properties`。COS 的构造器先调用 `super("tencentCos", config.getName())`，七牛云使用 `super("qiniuKodo", config.getName())`。使用 `config` 创建对应客户端，读取 `properties` 中的连接、读取和请求超时。平台编码须以英文字母开头，其余字符只能是英文字母或数字。

| IFileStorage 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getPlatform()` | `String` | 返回固定的平台编码，同一平台的不同实例使用相同编码 |
| `getConfigName()` | `String` | 返回实例名，同一平台内唯一 |
| `upload(FileSource source, String key, String contentType)` | `MetaData` | 从 `source.getInputStream()` 写入，使用检测出的 `source.getContentType()` 和实际写入字节数构建元数据。`source.getSize()` 为 `-1` 时按未知长度处理 |
| `download(String key)` | `DownloadHandler` | 通过 `DownloadHandler.of(input)` 返回仍可读取的流。关闭流时一并释放云端响应 |
| `getFileMetaData(String key)` | `MetaData` | 查询远端对象大小和类型，通过 `createMetaData` 返回相对路径等信息。对象不存在时抛出异常 |
| `exists(String key)` | `boolean` | 仅在确认对象不存在时返回 `false`。鉴权失败、超时和服务故障要抛出异常 |
| `deleteFile(String key)` | `void` | 按键删除，重复删除已不存在的对象也视为成功 |
| `getFilePreSignedUrl(String key, Duration expiration)` | `String` | 可选。只有能强制按二进制附件下载时才签发临时地址，否则保留默认拒绝行为，使用流式下载 |
| `uploadFilePreSignedUrl(String key, String contentType, Duration expiration)` | `String` | 沿用默认拒绝行为，避免整文件直传绕过文件内容校验 |
| `close()` | `void` | 释放实现自己创建的客户端资源，支持重复关闭 |

以 `basePath=contracts`、`key=2026/a.pdf` 为例，云端收到的对象名是 `contracts/2026/a.pdf`，返回给业务的 `objectKey` 始终是 `2026/a.pdf`。普通上传、下载、查询、删除、签名和分片都按同一规则转换。

```java
String prefix = StoragePath.validatePrefix(config.getBasePath());
String objectName = StoragePath.prepend(prefix, StoragePath.validateKey(key));
```

上传时调用 `FileUploadSecurity.validateMetadata(key, contentType)`。普通上传和初始化分片时均要将云端下载响应设为 `application/octet-stream` 和 `attachment`。如果平台无法保证这些响应属性，请使用私有空间，由后端按[流式下载](#流式下载)设置响应头。业务所需的检测类型单独保存在文件元数据中。

### 注册自定义 Bean

只为一个业务模块接入新平台时，可以在该模块已有的 Spring 配置类中注册一个存储实例。[FileStorageAutoConfiguration](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/config/FileStorageAutoConfiguration.java) 通过 `ObjectProvider<IFileStorage>` 收集自定义 Bean，和内置实例一起校验平台编码与配置名。自定义 Bean 由 Spring 关闭。

以下示例假设已实现 `TencentCosFileStorageImpl`，并在启用 COS 的配置类中增加这两个方法。`attachments.cos` 是该业务自己定义的配置前缀。

```java
/**
 * 绑定合同附件的腾讯云存储配置。
 *
 * @return 合同附件存储参数
 */
@Bean
@Validated
@ConfigurationProperties("attachments.cos")
public FileStorageProperties.CloudStorageProperties contractCosProperties() {
    return new FileStorageProperties.CloudStorageProperties();
}

/**
 * 注册合同附件使用的腾讯云存储实例。
 *
 * @param config 合同附件存储参数
 * @param properties 文件上传限制和超时配置
 * @return 腾讯云存储实例
 */
@Bean(destroyMethod = "close")
public IFileStorage contractCosStorage(
        @Qualifier("contractCosProperties") FileStorageProperties.CloudStorageProperties config,
        FileStorageProperties properties) {
    return new TencentCosFileStorageImpl(config, properties);
}
```

```yaml
attachments:
  cos:
    name: contracts
    url: ${COS_BUCKET_URL}
    bucket: ${COS_BUCKET}
    region: ${COS_REGION}
    access-key: ${COS_SECRET_ID}
    secret-key: ${COS_SECRET_KEY}
    base-path: contracts
```

保留主应用原有的 `file.storage` 默认配置，合同业务可以单独选用 `tencentCos` 下的 `contracts`。要将其设为框架默认实例，将 `file.storage.default-storage` 和 `file.storage.default-config-name` 分别设为 `tencentCos`、`contracts`。

```java
MetaData contract = fileStorageService.upload(file, options -> options
        .platform("tencentCos")
        .platformConfigName("contracts")
        .storagePath("2026"));
fileStorageService.download(contract).writeToOutputStream(output);
```

### 增加内置配置列表

希望和 MinIO 一样，通过 YAML 配置同一平台下的多个实例时，可将平台内置到 `whim-file`。**同一个平台和配置名只能注册一次。** 已通过 Bean 注册的实例不要再加入列表。

在 [FileStorageProperties](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/config/properties/FileStorageProperties.java) 中参照 `aliyunOss` 增加需要的平台字段。`CloudStorageProperties` 已有名称、服务地址、密钥、桶、前缀和地域。按本例的约定，在各自的实现类构造器中另外校验地域和地址。

```java
@NotNull
private List<@Valid CloudStorageProperties> tencentCos = new ArrayList<>();

@NotNull
private List<@Valid CloudStorageProperties> qiniuKodo = new ArrayList<>();
```

在 `FileStorageAutoConfiguration.fileStorageService` 创建内置实例的 `try` 块内、`storages.addAll(ownedStorages)` 之前追加以下注册逻辑。加入 `ownedStorages` 的实例由框架负责关闭。

```java
properties.getTencentCos().forEach(config ->
        ownedStorages.add(new TencentCosFileStorageImpl(config, properties)));
properties.getQiniuKodo().forEach(config ->
        ownedStorages.add(new QiniuKodoFileStorageImpl(config, properties)));
```

下面同时配置两家云存储，默认使用腾讯云。只接入一家时，保留对应的字段、注册语句和 YAML 列表即可，并将默认平台和配置名指向该实例。

```yaml
file:
  storage:
    default-storage: tencentCos
    default-config-name: contracts
    tencent-cos:
      - name: contracts
        url: ${COS_BUCKET_URL}
        bucket: ${COS_BUCKET}
        region: ${COS_REGION}
        access-key: ${COS_SECRET_ID}
        secret-key: ${COS_SECRET_KEY}
        base-path: contracts
    qiniu-kodo:
      - name: finance
        url: ${KODO_DOWNLOAD_URL}
        bucket: ${KODO_BUCKET}
        region: ${KODO_REGION}
        access-key: ${KODO_ACCESS_KEY}
        secret-key: ${KODO_SECRET_KEY}
        base-path: reports
```

上传合同时可以使用默认实例，上传报表时显式选择七牛云。YAML 列表用 `qiniu-kodo`，Java 平台编码用 `qiniuKodo`，实例名为 `finance`。

```java
MetaData contract = fileStorageService.upload(contractFile);
MetaData report = fileStorageService.upload(reportFile, options -> options
        .platform("qiniuKodo")
        .platformConfigName("finance"));
```

后续增加同一平台的另一个桶，只需在对应列表中添加不同 `name` 的配置并重启应用。已有附件继续按上传时记录的 `platform`、`platformConfigName` 和 `objectKey` 读取。

### 实现分片上传

后台的 [SysFileServiceImpl.openStorage](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java) 返回 `MultipartFileStorage`。即使只打算在后台上传小文件，也要满足这个接口。可以复用[分片存储接口](#分片存储接口)里的调用代码，新增实现负责把每个方法转换为云平台的对应操作。

**先选择如何发送单片。** `supportsDirectUpload()` 默认返回 `true`，但默认的 `getPartUploadSignature` 和 `uploadPart` 都会抛出异常。下面两条路径任选一条。

| 发送方式 | 实现要求 | 在当前系统中的调用方式 |
| --- | --- | --- |
| 服务端调用厂商 SDK | 覆盖 `supportsDirectUpload()` 返回 `false`，实现 `uploadPart` | 后端把本片输入流、预期长度和摘要交给实现。适合需要 SDK 管理上传凭证的场景 |
| 后端发送签名 PUT 请求 | 保留 `true`，实现 `getPartUploadSignature` | 返回短期 URL 和必需的请求头。签名须限定会话、对象、片号、长度和校验值，正文直接发送该片字节 |

两家都可以从服务端上传方式开始。下表按 [COS 分块上传](https://cloud.tencent.com/document/product/436/65935)和 [Kodo 分片上传 v2](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface) 对照项目方法。

| 项目方法 | 腾讯云 COS | 七牛云 Kodo |
| --- | --- | --- |
| `initiateUpload` | 初始化分块上传，取回 `UploadId` | 使用上传凭证初始化任务，取回 `uploadId` |
| `uploadPart` | [Upload Part](https://cloud.tencent.com/document/product/436/7750) 发送指定编号的数据 | [分块上传数据](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface/1-upload-part) 使用上传域名和 `UpToken`，按接口要求对完整云端对象名做 URL 安全的 Base64 编码 |
| `getUploadedParts` | [List Parts](https://cloud.tencent.com/document/product/436/139755) 根据返回的分页游标继续查询 | [列举已上传分片](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface/4-listparts) 继续传入 `partNumberMarker`，返回 0 时结束 |
| `completeUpload` | [完成分块上传](https://cloud.tencent.com/document/product/436/7742)，按片号提交对应的 ETag | [完成文件上传](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface/3-complete-multipart-upload)，按顺序提交 `partNumber` 和 `etag` |
| `abortUpload` | 终止指定的分块会话 | 终止指定的上传任务 |

实现时注意以下行为，它们直接影响断点续传和合并结果。

- **恢复进度。** 保存云端返回的会话 ID。后台在不同请求中会重新创建存储实例，不能只在 Java 对象中缓存分片。查询要读完所有分页，按片号升序返回 `new StoragePart(partNumber, size, etag)`。有真实 SHA-256 值时可用四参数构造器。项目传入的分片摘要为 Base64，按厂商接口要求转换后再提交。
- **会话过期。** 查询确认会话已消失时抛出 `MissingUploadSessionException`。临时网络故障或无权限时保留原任务，抛出 `FileStorageException`。项目任务续期不会自动延长云端会话，七牛云的[会话到期时间](https://developer.qiniu.com/products/kodo/rs/multipartupload-interface/4-listparts)可以从 `expireAt` 读取。
- **合并校验。** 合并成功后调用 `FileUploadSecurity.getValidatedFileMetaData(this, key)`，核对实际文件大小与 `size` 一致后再返回。保留校验拒绝时的 `IllegalArgumentException`，后台据此清理并取消任务。重试时若对象已经存在，后台会重新校验并登记。
- **重复清理。** 后台在合并成功后也会调用 `abortUpload`。会话已经结束时应视为清理成功，不能删除刚合并的正式对象。取消或过期时，业务服务会另外调用 `deleteFile` 清理未登记对象。

### 接入后台文件管理

只要后台通过数据库创建实例，就要完成下面几处改动。**后台使用 `sys_file_storage.id` 作为实例配置名，页面上的名称只用于展示。** 即使框架里已注册同平台 Bean，后台仍按文件或任务中的 `storageId` 打开对应实例，并在本次操作结束时关闭。

| 修改位置 | 具体改动 |
| --- | --- |
| [Flyway 迁移目录](../../../../../whim-start/src/main/resources/db/migration/) | 新增更高版本的迁移。参照 [初始化脚本](../../../../../whim-start/src/main/resources/db/migration/V1__init.sql) 扩展 `sys_file_storage` 的 `chk_file_storage_platform` 约束，保留原平台，同时向 `sys_file_storage_platform` 字典增加所接入平台的编码和显示名。保留已执行的脚本 |
| [SysFileStorageAddDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/file/SysFileStorageAddDTO.java) | 扩展 `platform` 的 `@Pattern`，保留原值并加入 `tencentCos` 或 `qiniuKodo`。[SysFileStorageUpdateDTO](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/model/dto/file/SysFileStorageUpdateDTO.java) 继承此校验 |
| [SysFileServiceImpl](../../../../../whim-modules/whim-system/src/main/java/com/whim/system/service/impl/SysFileServiceImpl.java) 的 `validateStorage` | 校验对应平台的桶、地域、地址及前缀。继续使用 `encryptSecret` 和 `decryptSecret`。编辑时只有平台未变且已有密文，才能留空沿用原密钥 |
| `SysFileServiceImpl.openStorage` | 在现有 `switch` 中按平台创建分片存储实例。复用该方法已组装的 `cloud` 和 `storageProperties`，避免关闭其他请求共用的 Bean |
| [useStorageForm.ts](../../../../../whim-vue/src/views/system/file/hooks/useStorageForm.ts)、[form.vue](../../../../../whim-vue/src/views/system/file/form.vue)、[rule.ts](../../../../../whim-vue/src/views/system/file/hooks/rule.ts) | 平台选项来自字典。按平台显示服务地址、桶名和地域提示，补齐必填校验。切换平台时重新输入密钥 |
| 新增专用字段时 | 同步数据库列、实体、请求 DTO、响应 VO、[types.ts](../../../../../whim-vue/src/views/system/file/hooks/types.ts) 和 [api.ts](../../../../../whim-vue/src/views/system/file/hooks/api.ts) 中的 `storagePayload`。密钥只允许提交，不在查询结果中回显 |

例如，两家都接入时，`openStorage` 中创建云存储实例的分支可以写成下面这样。只接入一家时仅增加对应的 `case`。

```java
return switch (config.getPlatform()) {
    case "minio" -> new MinioFileStorageImpl(cloud, storageProperties);
    case "aliyunOss" -> new AliyunOssFileStorageImpl(cloud, storageProperties);
    case "tencentCos" -> new TencentCosFileStorageImpl(cloud, storageProperties);
    case "qiniuKodo" -> new QiniuKodoFileStorageImpl(cloud, storageProperties);
    default -> throw new ServiceException("不支持的存储类型");
};
```

### 切换平台与验证

在后台新增存储配置，填写桶、地域、服务地址和凭据，再设为默认。已有文件或未完成任务引用的配置不能直接改平台、目录、服务地址、桶或地域。切换默认实例不会搬迁历史文件，原配置和原桶需继续可用。

| 操作 | 应看到的结果 |
| --- | --- |
| 上传一个小文件，再下载、预览、删除 | 云端前缀只出现一次，下载内容一致，支持的图片能生成 PNG，删除后对象和文件记录均已清理 |
| 上传多片文件，中断后重新查询任务 | 已上传的片号仍可查到，仅补传缺失片。合并后只有一条文件记录，正式对象仍可下载 |
| 取消未完成任务，再次发起取消 | 临时分片和未登记对象已清理，重复取消不会影响已完成的文件 |
| 从原平台切换到新平台 | 新任务使用新实例，历史文件仍能下载，切换前创建的任务仍能在原实例继续上传 |

## 文件工具

### StoragePath 路径和文件名

[StoragePath](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/StoragePath.java) 负责生成文件名、校验对象键和处理存储根目录。以下示例生成形如 `manuals/2026/32位UUID.pdf` 的对象键。

```java
String folder = StoragePath.validatePrefix("manuals/2026");
String name = StoragePath.generateFileName("使用手册.pdf");
String key = StoragePath.validateKey(StoragePath.prepend(folder, name));
```

| StoragePath 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getFileExtension(String originalName)` | `String` | 取最后一段文件名中最后一个点之后的内容，不含点。名称为 `null` 或没有扩展名时返回空字符串 |
| `generateFileName(String originalName)` | `String` | 生成 32 位 UUID 文件名，保留 1 至 16 位字母数字扩展名，否则使用 `.bin` |
| `validateKey(String key)` | `String` | 校验并原样返回相对对象键，非法路径抛出 `FileStorageException` |
| `validatePrefix(String prefix)` | `String` | 校验相对目录前缀，传入 `null` 或空字符串时返回空字符串 |
| `prepend(String prefix, String key)` | `String` | 用 `/` 连接非空前缀与对象键，空前缀直接返回键。拼接前需单独校验 |
| `isDefaultLocalRoot(String basePath)` | `boolean` | 判断是否为内置目录 `/opt/data/file/` 或 `/opt/data/file` |
| `resolveLocalRoot(String basePath)` | `Path` | 将本地根目录解析为规范化的绝对路径。Linux 环境会拒绝 Windows 盘符或反斜杠路径 |

对象键最长 1024 个字符。使用 `/` 分隔目录，不能以 `/` 开头或结尾，不能出现反斜杠、控制字符、空白路径段、`.`、`..`、末尾的点或空格，以及 Windows 保留名和非法字符。本地存储还保留了根目录下的 `.multipart`，用于保存临时分片。

### FileUploadSecurity 文件类型校验

[FileUploadSecurity](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/FileUploadSecurity.java) 检查文件名、声明的媒体类型和实际文件头。普通上传已经执行这些检查。自定义上传入口可以在创建任务前调用 `validateMetadata`，在收到字节后再识别文件类型。

```java
FileUploadSecurity.validateMetadata(file.getOriginalFilename(), file.getContentType());
try (InputStream input = file.getInputStream()) {
    String detected = FileUploadSecurity.getContentType(input);
}
```

| FileUploadSecurity 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `validateMetadata(String fileName, String contentType)` | `void` | 逐段检查文件后缀，忽略大小写。校验非空媒体类型的格式并拒绝通配符、控制字符和浏览器主动内容 |
| `getContentType(byte[] prefix)` | `String` | 通过 Tika 检测文件头并校验结果。传入的字节数组不能超过 `DETECTION_BYTES`（64 KiB） |
| `getContentType(InputStream source)` | `String` | 从当前位置读取最多 64 KiB，返回检测到的媒体类型。该方法会消耗文件头，不回退也不关闭流 |
| `getValidatedFileMetaData(IFileStorage storage, String key)` | `MetaData` | 重新读取已存对象的文件头，将识别结果写入返回的 `MetaData.contentType` |

例如，`page.HTML.txt` 会因中间后缀被拒绝。HTML、SVG、XML、CSS 和脚本等内容也不能上传。要在识别后继续读取完整文件，可使用下文的 `FileSource.open`。

::: warning 校验已存对象时的删除行为
`getValidatedFileMetaData(storage, key)` 捕获到 `IllegalArgumentException` 时会尝试删除该对象并重新抛出异常。存储读取故障不会触发这项清理。仅读取已有文件的属性时使用 `getFileMetaData`。
:::

### ImageThumbnailGenerator 图片缩略图

[ImageThumbnailGenerator](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/ImageThumbnailGenerator.java) 根据原图生成 PNG 字节。下面将图片等比缩放到 320 × 320 像素以内。

```java
try (DownloadHandler download = fileStorageService.download(metadata)) {
    byte[] png = ImageThumbnailGenerator.generateThumbnail(download.getInputStream(), 320, 320);
    if (png.length > 0) {
        output.write(png);
    }
}
```

| ImageThumbnailGenerator 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `generateThumbnail(InputStream source, int width, int height)` | `byte[]` | 按 EXIF 方向处理图片，保持宽高比输出 PNG。方法结束时关闭传入的输入流 |

- 目标宽、高各为 1 至 2048 像素，超出范围会抛出 `FileStorageException`。
- 原图最大 20 MiB，单边不超过 16384 像素，总像素不超过 2400 万。空文件、超限图片、无法识别或解码失败的图片返回空数组。
- 同时最多生成两张图片。等待超过 10 秒仍无法开始时抛出 `FileStorageException`，调用方可稍后重试。

系统文件可以直接按文件 ID 请求图片。服务先检查记录中的 `contentType` 是否以 `image/` 开头、大小是否在 20 MiB 以内，再读取原图。两个 GET 接口都要求 `system:file:download` 权限，使用查询参数 `id`，可预览时返回 `image/png`，预览结果为空时返回 HTTP 204。

| ISysFileService 调用 | 接口 | 图片尺寸 |
| --- | --- | --- |
| `fileService.getFileThumbnail(id)` | `GET /system/file/thumbnail` | 最长边 96 像素 |
| `fileService.getFilePreview(id)` | `GET /system/file/preview` | 最长边 2048 像素 |
| `fileService.getFileImageByUploadSource(id, uploadSource, size)` | 业务服务内部调用 | 限定文件来源，最长边为 `size` 像素，未匹配时返回空数组 |

### FileSource 上传输入

[FileSource](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/model/FileSource.java) 在读取文件头后将其接回输入流，存储实现能从第一个字节开始读取。直接使用 `IFileStorage` 时，通过 `try` 管理文件源。这里的 `properties` 是注入的 `FileStorageProperties`。

```java
IFileStorage storage = fileStorageService.getStorage("local", "local");
try (FileSource source = FileSource.open(file, properties)) {
    String key = StoragePath.prepend("attachments", source.getFileName());
    MetaData saved = storage.upload(source, key, source.getContentType());
}
```

| FileSource 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `open(Object file, FileStorageProperties properties)` | `FileSource` | 打开[支持的输入类型](#支持的输入类型)，校验名称和内容，限制字节数与读取时间 |
| `getInputStream()` | `LimitedInputStream` | 取得从文件开头开始的受限输入流，重复调用返回同一条流 |
| `getSize()` | `long` | 打开时取得的字节数，未知时为 `-1` |
| `getFileName()` | `String` | 返回自动生成的存储文件名，保存原始名称时请从上传参数中获取 |
| `getContentType()` | `String` | 返回从文件头识别出的媒体类型 |
| `getConnection()` | `HttpURLConnection` | 远程 URI 对应的连接，其他输入返回 `null` |
| `close()` | `void` | 关闭输入流并断开远程连接 |

### LimitedInputStream 限制读取量和时间

[LimitedInputStream](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/LimitedInputStream.java) 给已有流设置最大字节数和截止时间。以下示例最多读取 2 MiB，时间预算为 30 秒。构造器第三个参数是基于 `System.nanoTime()` 的截止时刻。

```java
long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
try (LimitedInputStream bounded = new LimitedInputStream(input, 2L * 1024 * 1024, deadline)) {
    byte[] bytes = bounded.readAllBytes();
    long size = bounded.getBytesRead();
}
```

| LimitedInputStream 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getBytesRead()` | `long` | 返回已读取的字节数，包含跳过的部分 |
| `read()` | `int` | 读取一个字节，到达流末尾返回 `-1` |
| `read(byte[] buffer, int offset, int length)` | `int` | 读取到指定缓冲区，返回实际读取量，到达流末尾返回 `-1` |
| `skip(long count)` | `long` | 通过读取并丢弃数据向前跳过，返回实际跳过的字节数 |
| `markSupported()` | `boolean` | 固定返回 `false` |
| `mark(int readLimit)` | `void` | 不记录位置 |
| `reset()` | `void` | 抛出 `IOException`，不允许回退 |
| `close()` | `void` | 关闭底层输入流，重复调用只关闭一次 |

读取前后都会检查限制。超过字节上限抛出 `IOException`，达到截止时间抛出 `SocketTimeoutException`。若底层网络读取正在阻塞，仍需依靠连接本身的读取超时。

### 云存储客户端

以下类由云存储实现使用。业务层通过 `multipart.getUploadedParts(key, uploadId)` 查询分片，通过 `multipart.getPartUploadSignature(...)` 获取分片上传地址。

[MinioListPartsArguments](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/MinioListPartsArguments.java) 用于分页查询 MinIO 分片，构造时传入桶名、对象键、会话 ID 和上页游标。

| MinioListPartsArguments 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `uploadId()` | `String` | 返回上传会话 ID |
| `maxParts()` | `Integer` | 每页最多 1000 个分片 |
| `partNumberMarker()` | `Integer` | 返回上页最后一个分片的编号 |

[MinioStorageClient](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/MinioStorageClient.java) 负责将分片所需的请求头和查询参数一并签名。

| MinioStorageClient 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `getUploadPreSignedUrl(String bucket, String key, Map<String, String> headers, Map<String, String> parameters, Duration expiration)` | `String` | 为指定桶和对象生成限时 PUT 地址，调用方发送请求时需保留签名头和查询参数 |

[OssHttpClient](../../../../../whim-framework/whim-file/src/main/java/com/whim/file/support/OssHttpClient.java) 为 OSS SDK 发送 HTTP 请求。获取文件时由下载处理器负责关闭响应流。

| OssHttpClient 方法 | 返回类型 | 说明 |
| --- | --- | --- |
| `send(RequestMessage message, RequestContext context)` | `ResponseMessage` | 发送 SDK 请求，返回响应状态、响应头和正文 |
| `name()` | `String` | 返回客户端标识 `SpringRestClient` |
| `close()` | `void` | 取消在途请求并释放客户端连接资源 |
