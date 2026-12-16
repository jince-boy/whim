# Whim Java 插件 SDK

**0.3.0 · 平台 API 3 · JDK 25 · Spring Boot 4.1**

插件可以在独立工程里写实体、Mapper、Service 和 Vue 页面。Java 负责业务，MyBatis-Plus 展开最终语句，宿主核对权限、重建 SQL 并在当前 MySQL 库里执行。数据库账号只保存在宿主。

| 我要做的事 | 入口 |
| --- | --- |
| 创建 Java 入口、绑定 DTO 与操作 | [Java 开发](docs/java.md) |
| 申请表和字段、理解事务与过滤 | [数据库审核](docs/storage.md) |
| 了解包结构、版本、隔离进程、部署授权 | [构建和部署](docs/package.md) |
| 开发 Vue 页面、表格和表单 | [Vue SDK](../../whim-vue/packages/plugin-sdk/README.md) |
| 查看含发布、附件、公开下载的完整实现 | [软件包管理](../../plugins/app-package/README.md) |
| 查看组织服务和个人备忘 | [组织目录](../../plugins/examples/organization-directory/README.md) |

## 工程边界

`com.whim:whim-plugin-sdk:0.3.0` 是开发者依赖。根包提供入口、调用上下文、操作注册器和错误类型，`service` 定义宿主服务，`model.vo` 是可公开的投影，`manifest` 和 [JSON Schema](src/main/resources/META-INF/whim/plugin-manifest-v1.schema.json) 定义清单。

[执行进程](../../whim-modules/whim-plugin-worker/) 和 [数据库网关](../../whim-modules/whim-plugin/src/main/java/com/whim/plugin/database/) 都由平台部署。插件工程不要引用宿主业务模块。开发者可独立编译、检查类型、构建和打包。真实身份、数据权限和事务联调需要部署了同版本执行进程的开发宿主及隔离的开发数据库。
