# Whim

Whim 是一个前后端分离的管理后台开发框架，基于 Java 25、Spring Boot 4.1、Vue 3 和 TypeScript。框架提供账号登录、组织管理、角色授权、数据权限和操作审计，业务模块可以直接复用这些能力。

[本地启动](#本地启动) · [项目结构](#项目结构) · [部署指南](docs/部署指南.md) · [项目文档](#项目文档)

## 核心功能

- **组织与权限**　用部门和岗位记录任职关系，用角色分配菜单和操作权限。同一用户执行不同操作时，可以访问不同范围的数据。
- **登录与安全**　支持行为验证码、手机验证器两步验证、登录失败限制、IP 封禁和请求加密。
- **后台管理**　提供系统配置、数据字典、通知公告、文件管理和个性化首页。
- **审计与监控**　可查询登录日志、操作日志和安全事件，查看在线用户、接口、服务器、数据库及缓存的运行情况。
- **业务开发**　提供统一的接口响应、参数校验、分页查询、Excel 导入导出和 SSE 消息推送。需要独立交付的功能可以打包为插件。

## 项目结构

| 目录 | 职责 |
| --- | --- |
| [`whim-framework/`](whim-framework/) | 公共组件和 Spring Boot 自动配置，集成 Sa-Token、MyBatis-Plus、Redis 等 |
| [`whim-extend/`](whim-extend/) | 独立部署的扩展服务，包含可选的 [SnailJob 调度中心](docs/SnailJob定时任务.md) |
| [`whim-modules/`](whim-modules/) | 业务实现，包含系统管理和插件管理，按业务领域组织服务、实体和数据访问代码 |
| [`whim-start/`](whim-start/) | Spring Boot 应用入口、控制器、环境配置和 Flyway 数据库迁移 |
| [`whim-vue/`](whim-vue/) | 管理端，使用 Vue 3、TypeScript、Vite、Pinia 和 Naive UI |
| [`docs/`](docs/) | 部署、系统管理和开发参考文档 |
| [`whim-docs/`](whim-docs/) | VitePress 文档站，按主题组织和引用仓库中的文档 |

开发新业务时，在 `whim-modules` 下按领域添加服务和数据模型，在 [`whim-start` 的控制器目录](whim-start/src/main/java/com/whim/controller/) 暴露接口，在 [`whim-vue/src/views/`](whim-vue/src/views/) 实现页面。

## 本地启动

准备 JDK 25、Maven 3.9+、Node.js 26 和 [项目指定版本的 pnpm](whim-vue/package.json)，并启动 MySQL 和 Redis。使用 Docker Compose 部署请直接阅读[部署指南](docs/部署指南.md)。

### 1. 启动后端

在 MySQL 中创建空的开发库，默认库名为 `whim`。[后端开发配置](whim-start/src/main/resources/application-dev.yml) 和 [SnailJob 开发配置](whim-extend/whim-snailjob-server/src/main/resources/application-dev.yml) 各自提供默认连接，可通过相同的 MySQL 环境变量覆盖，默认要求 TLS。启用调度中心时另建空库 `whim_snail_job`，按 [SnailJob 启动说明](docs/SnailJob定时任务.md) 登录控制台。

| 服务 | 环境变量 |
| --- | --- |
| MySQL | `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DB`、`MYSQL_USER`、`MYSQL_PASSWORD` |
| Redis | `REDIS_HOST`、`REDIS_PORT`、`REDIS_DB` |

在仓库根目录执行以下命令。JAR 文件名中的版本号取自[根 POM](pom.xml) 的 `revision`。

```sh
mvn -pl whim-start -am clean package
java -jar whim-start/target/whim-start-1.0.0.jar
```

后端默认使用 `dev` 环境，监听 `8089` 端口。首次启动时 Flyway 通过 [V1__init.sql](whim-start/src/main/resources/db/migration/V1__init.sql) 建表并初始化数据。使用原 V1～V41 的环境请先备份并切换到空业务库，详见[部署指南](docs/部署指南.md#72-mysql-数据库)。使用 IDE 时，也可以导入根 `pom.xml`，运行 [`WhimApplication`](whim-start/src/main/java/com/whim/WhimApplication.java)。

### 2. 启动管理端

如果还没有 `whim-vue/.env`，将 [`whim-vue/.env.example`](whim-vue/.env.example) 复制为该文件。在仓库根目录另开一个终端执行以下命令。

```sh
cd whim-vue
pnpm install
pnpm dev
```

按示例配置访问 [http://localhost:3000](http://localhost:3000)。开发服务器会将 `/api` 请求转发到本机后端。

### 3. 首次登录

空库初始化后使用管理员账号 `admin` 登录。开发和生产环境都在首次初始化时生成随机密码，启动日志会显示文件路径。Windows 从 H 盘启动时，`/opt/data/` 对应 `H:\opt\data\`。

| 服务 | 初始密码文件 | 首次改密后 |
| --- | --- | --- |
| Whim | `/opt/data/keys/whim/initial-admin-1.txt` | 系统自动删除临时密码文件，请用新密码重新登录 |
| SnailJob | `/opt/data/keys/snail-job/initial-admin.txt` | 请手动删除该文件 |

已完成初始化的账号沿用现有密码。升级时仍未改密的账号，请将原有的临时密码文件移到新目录，重启不会补发密码。

## 项目文档

| 主题 | 文档 |
| --- | --- |
| 部署与运维 | [Docker Compose 部署](docs/部署指南.md) · [安全防护与部署参数](docs/安全防护改造计划.md) |
| 系统管理 | [组织与岗位](docs/组织管理说明.md) · [用户与角色](docs/用户管理说明.md) |
| 开发参考 | [请求加密](docs/请求加密说明.md) · [SSE 推送](docs/SSE推送说明.md) · [行为验证码](whim-framework/whim-captcha/README.md) · [Excel 导入导出](whim-framework/whim-excel/README.md) |
| 插件扩展 | [插件文档索引](docs/插件系统开发规划.md#插件文档) · [开发与联调](tools/plugin-dev/README.md) · [安装、授权与升级](docs/插件在线管理.md) |

在 `whim-docs/` 目录执行 `pnpm install` 和 `pnpm docs:dev`，可在本地浏览文档站。
