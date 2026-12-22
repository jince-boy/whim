# 构建、安装与运行

## 开发方式

[独立工程](../../../plugins/app-package/README.md)使用 Java 和 Vue 开发。根目录清单只写插件身份、权限申请和数据库范围。`npm run package` 先执行本地 Maven、Vue 构建，再将两端的声明合并到 `dist/whim-plugin.json`。仅构建自己信任的工程。SDK 的编译器只在开发机加载源码，安装、启用和调用插件的过程中都不执行 Maven、Node 或插件类。

简单的宿主表单也可以直接编写[单文件清单](legacy.md)。两种方式生成的安装包遵循相同的检查和授权流程。

## 发布包

1. 最终生成的 [v2 清单](../../whim-plugin-contract/src/main/resources/META-INF/whim/plugin-manifest-v2.schema.json) 声明 `manifestVersion: 2` 和 `supportedApiVersions: [4]`，仅一个工作区操作声明 `showInMenu: true`。普通表单使用 `action: "page"`，分组列表使用 `action: "plugin.storage"` 并提供 `view`。
2. 用 [CLI](../../../whim-vue/packages/plugin-sdk-legacy/README.md) 打包。ZIP 根目录仅允许 `whim-plugin.json` 一个 UTF-8 普通文件。清单最多 256 KiB，原始 ZIP 最多 64 MiB。不得包含类、依赖、动态库、脚本、页面或其他资源。
3. 上传后核对来源与 SHA-256。审批网络时逐个核对完整域名和路径。非官方包另需确认当前归档摘要。审批按安装记录保存，切换版本必须重新授权。
4. 给角色分配页面与按钮。工作区随请求返回版本摘要 `revision`，后台操作必须原样携带。撤销能力与调用共用安装行锁，撤权提交后新请求立即受限，之前已经传出的数据无法追回。

## 内置运行器

JDK 25 下在仓库根目录运行 `mvn clean package -DskipTests`。运行器嵌入宿主，开发环境首次运行和更新运行器后需要重新打包。无需部署独立服务或 Docker。宿主最多维护 4 个进程，空闲 5 分钟后回收。子进程只解释表单数据，不接收操作者凭据、存储连接和用户文件，不支持回调。

- Windows 由宿主使用 JNA 创建 AppContainer 和作业对象。宿主可能出现 JDK 的原生访问警告。解释进程以 `--illegal-native-access=deny` 启动。
- Linux 需要 Landlock ABI 3 及以上、seccomp 和 `libseccomp.so.2`。仅内置运行器模块 `com.whim.plugin.worker` 获得配置系统隔离所需的原生权限。
- 缺少隔离条件时拒绝启用。插件清单无法设置 JVM 参数、文件路径、环境变量、CPU、内存或进程权限。

## 升级

先停止旧后端，更新前后端并关闭旧工作区。首次启动由 Flyway V15 停用旧插件并增加私有附件索引。历史 `pluginFiles` 目录请保留备份。新附件存储需配置为私有，禁止通过静态资源目录或公开存储桶直接访问。
