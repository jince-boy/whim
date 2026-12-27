# SnailJob 定时任务

Whim 将调度中心和业务应用放在同一个 Maven 工程里，分别打包成两个可执行 JAR。调度中心提供控制台、触发计划和执行记录，业务代码运行在 Whim 进程中。

| 模块 | 启动或使用方式 |
| --- | --- |
| [whim-snailjob-server](../whim-extend/whim-snailjob-server/) | 运行 `WhimSnailJobServerApplication`，用独立的 MySQL 库保存调度数据 |
| [whim-snailjob](../whim-framework/whim-snailjob/) | 由 `whim-start` 装配，在启用时注册客户端并上报任务日志 |
| [whim-system](../whim-modules/whim-system/src/main/java/com/whim/system/job/) | 业务模块提供执行器，当前包含只读的 JVM 堆内存采样 |

**日常开发可以只启动 Whim。** 默认关闭 SnailJob 客户端，不需要调度库或调度中心。现有 API 监控采样、过期上传清理、插件调度和开发热加载保留本地触发方式。

## 本地接入

### 1. 创建空库

在 Whim 本地使用的 MySQL 实例中创建独立空库，确保开发账号有建表、索引、迁移和读写权限。已有同名库时先确认用途。不要执行上游的全量 SQL，它包含删库操作。

```sql
CREATE DATABASE whim_snail_job CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

调度中心运行自己的 [Flyway 迁移](../whim-extend/whim-snailjob-server/src/main/resources/db/snailjob/)，首次启动自动创建表、管理员 `admin`、`dev` 与 `prod` 命名空间和各自的 `whim` 执行器组。不要将这个迁移放进业务库。已初始化过的其他 SnailJob 实例可以直接使用下文的客户端配置接入，无需再启动本仓库的服务端。

### 2. 启动调度中心

在 IDEA 中运行 **SnailJob 调度中心**，直接使用已经编译的类和配置文件。该运行配置已关闭启动前的自动构建。首次导入、清理构建目录或修改代码与配置后，请先自行编译。已构建过且没有改动时，直接运行即可。

如需单独编译调度中心及其依赖，在仓库根目录执行 `mvn -pl whim-extend/whim-snailjob-server -am compile`。调度中心有独立的 [开发配置](../whim-extend/whim-snailjob-server/src/main/resources/application-dev.yml)，本机 MySQL 连接与默认设置相同时无需填写环境变量。

看到启动成功提示后，打开日志中的[调度中心地址](http://127.0.0.1:8800/snail-job/)，使用账号 `admin` 和 `/opt/data/keys/snail-job/initial-admin.txt` 中的密码登录。Windows 从 H 盘启动时，文件位于 `H:\opt\data\keys\snail-job\initial-admin.txt`。**首次登录后请改密，并手动删除该文件。** 已初始化的库重启时不会重置密码，删除文件也不会生成新密码。

Whim 后端通过[业务库初始化脚本](../whim-start/src/main/resources/db/migration/V1__init.sql) 创建内嵌菜单。打开 **系统监控 → 任务调度中心**，即可在后台内容区的 iframe 中登录和使用 SnailJob。超级管理员默认可见，普通角色需单独授予该菜单。SnailJob 仍独立登录，改密或登录过期后若请求返回状态码 `5001`，请重新登录。

默认内嵌地址为 `http://127.0.0.1:8800/snail-job/`，指向浏览器所在电脑。远程部署时可使用 SSH 本地转发，或在 **系统管理 → 菜单管理 → 任务调度中心** 修改 **内嵌地址**，填写允许 Whim 嵌入的受保护 HTTPS 地址。菜单类型为 **iframe**，系统根据菜单 ID 自动生成站内路径 `/iframe/4700`，无需配置路由和页面组件。未部署调度中心时可停用该菜单。

切换到 `dev` 命名空间，查看 `whim` 执行器组的 Token，供下一步配置客户端使用。调度中心有独立的账号和权限体系，管理入口和 RPC 端口只允许可信网络访问。

使用 JAR 部署时，在仓库根目录执行 `mvn -pl whim-extend/whim-snailjob-server,whim-start -am package -DskipTests` 打包。已有最新 JAR 时直接执行下面的启动命令。直接运行 JAR 时不会自动读取 Compose 的 `.env`。

```powershell
java -jar whim-extend/whim-snailjob-server/target/whim-snailjob-server-1.0.0.jar
```

#### 调度中心配置

开发环境可用 `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MYSQL_SSL_MODE` 覆盖默认连接。调度专用变量优先，库名独立于业务库的 `MYSQL_DB`。生产环境使用 `prod` 配置，单独分配仅能访问调度库的账号，并从环境变量提供数据库凭据。

| 环境变量 | 配置说明 |
| --- | --- |
| `WHIM_SNAIL_DB_HOST` / `WHIM_SNAIL_DB_PORT` | 默认 `127.0.0.1` / `3306` |
| `WHIM_SNAIL_DB_NAME` / `WHIM_SNAIL_DB_SSL_MODE` | 默认 `whim_snail_job` / `REQUIRED` |
| `WHIM_SNAIL_DB_USER` / `WHIM_SNAIL_DB_PASSWORD` | 开发环境默认值与 Whim 一致，生产环境必填 |
| `WHIM_SNAIL_DEV_TOKEN` / `WHIM_SNAIL_PROD_TOKEN` | 可选。各自使用 24 至 64 位随机字母、数字、下划线或连字符。缺省时分别随机生成 |
| `WHIM_SNAIL_SERVER_TOKEN` | 多调度节点间的认证令牌。单节点可用随机默认值，多节点必须统一设置，与执行器组令牌分开 |

只有首次迁移会写入账号和执行器组。后续请在控制台维护密码和组令牌，更改环境变量不会覆盖库中已有值。

### 3. 启用 Whim 客户端

保留 Whim 原有的 MySQL、Redis 等配置，在运行 `WhimApplication` 的本地环境或第二个终端设置以下变量。

| 环境变量 | 配置说明 |
| --- | --- |
| `WHIM_SNAIL_ENABLED` | 设为 `true` 开启，默认 `false` |
| `WHIM_SNAIL_TOKEN` | 填写所选命名空间中 `whim` 组的 Token。开发和生产使用不同的值 |
| `WHIM_SNAIL_NAMESPACE` | 默认跟随 `spring.profiles.active`。启用多个 Spring Profile 时请明确指定单个空间的唯一标识 |
| `WHIM_SNAIL_GROUP` | 默认 `whim` |
| `WHIM_SNAIL_SERVER_HOST` / `WHIM_SNAIL_SERVER_PORT` | Whim 连接调度中心的 RPC 地址，默认 `127.0.0.1:17888` |
| `WHIM_SNAIL_WEB_PORT` | 调度中心 OpenAPI 的 HTTP 端口，默认 `8800` |
| `WHIM_SNAIL_CLIENT_HOST` / `WHIM_SNAIL_CLIENT_PORT` | 调度中心反向连接 Whim 的地址。默认自动选择网卡，端口 `17889`。两个进程都在本机时可明确填 `127.0.0.1` |

```powershell
java -jar whim-start/target/whim-start-1.0.0.jar
```

开发环境默认使用 `dev`。启动后，在对应执行器组检查在线节点。若客户端在线但触发超时，请从调度中心所在网络检查客户端上报的地址和回调端口。多实例应各自上报可独立访问的地址，同机多进程要使用不同的回调端口。

### 4. 创建第一个计划

在控制台的定时任务管理中新建任务，选择 `whim` 组，设置如下。

| 字段 | 值 |
| --- | --- |
| 任务名称 | Whim 堆内存采样 |
| 执行器类型 / 执行器名称 | Java / `whimJvmHeapUsage` |
| 任务类型 | 集群，每次只选一个节点 |
| 触发方式 | 固定时间，间隔 60 秒 |
| 阻塞策略 / 最大重试次数 | 丢弃 / 0 |
| 超时时间 / 方法参数 | 30 秒 / 留空 |

保存后手动执行一次，在批次详情中查看任务结果和远程日志。执行器返回已用堆内存字节数，并通过 `SnailJobLog.REMOTE` 报告已用量和已提交量。需要周期执行时启用计划，联调结束可停用。仅注册执行器不会自动创建或启用业务计划。

新增任务放在对应业务模块中，参考 [JvmHeapUsageJob](../whim-modules/whim-system/src/main/java/com/whim/system/job/JvmHeapUsageJob.java)。执行器名称在组内保持唯一。迁移已有本地任务前先处理触发入口互斥和业务幂等，避免两套调度同时执行。

## Docker Compose 部署

根目录 [compose.yaml](../compose.yaml) 默认只启动后端。启用调度时先按[部署指南](部署指南.md)准备后端、外部网络 `my-network`、MySQL 和 Redis，创建独立调度库。在服务器的私有 `.env` 文件中补齐 [.env.example](../.env.example) 的调度配置。

- 设置 `WHIM_SNAIL_ENABLED=true`，配置调度库连接和 `WHIM_SNAIL_TOKEN`。可用 `openssl rand -hex 24` 生成生产组令牌。首次初始化时，调度中心在宿主机 `/opt/data/keys/snail-job/initial-admin.txt` 自动生成管理员密码。
- Compose 将 `WHIM_SNAIL_TOKEN` 同时提供给调度中心的生产组初始化和后端客户端。使用已有调度库时以库中生产组的实际令牌为准。
- 容器间通过 `snail-job:17888` 和 `whim-api:17889` 双向通信，不向宿主机公开 RPC 端口。控制台只映射到宿主机 `127.0.0.1:8800`。远程管理可通过 SSH 端口转发访问。

从源码部署时在仓库根目录执行以下命令。

```shell
docker compose --profile snail-job config --quiet
docker compose --profile snail-job build snail-job backend
docker compose --profile snail-job up -d --wait snail-job
docker compose --profile snail-job up -d --wait backend
docker compose --profile snail-job ps
```

采用镜像离线部署时，在构建机额外执行下列命令，随业务镜像一起导出、传输。在部署机执行 `docker load -i whim-snailjob-server.tar`，跳过上面的 build 步骤。

```shell
docker build -t whim-snailjob-server:local -f whim-extend/whim-snailjob-server/Dockerfile .
docker save -o whim-snailjob-server.tar whim-snailjob-server:local
```

停用调度前，在控制台暂停相关计划，等待运行中的任务结束。将 `WHIM_SNAIL_ENABLED` 改回 `false`，重新创建后端容器，再用 `docker compose --profile snail-job stop snail-job` 停止调度中心。保留独立调度库和凭据。

## 版本与升级

版本由 [根 POM](../pom.xml) 的 `snail-job.version` 统一管理。当前基于 [SnailJob 2.0.2](https://github.com/aizuda/snail-job/releases/tag/vsj2.0.2)，服务端独立对齐 MyBatis-Plus 3.5.17。升级前备份调度库，对照上游数据库变更新增高版本 Flyway 脚本，验证空库和已有库两条路径。不要直接执行上游带有删库操作的全量初始化文件。

[官方快速开始](https://snailjob.opensnail.com/docs/quickstart/quick_start.html) · [集群任务](https://snailjob.opensnail.com/docs/guide/job/task_type/cluster.html) · [客户端配置](https://snailjob.opensnail.com/docs/guide/client/java/client.html)
