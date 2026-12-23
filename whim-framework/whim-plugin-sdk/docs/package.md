# 构建、安装与运行

## 开发方式

旧版声明式插件工程使用 Java 和 Vue 开发。根目录清单只写插件身份、权限申请和数据库范围。`npm run package` 先执行本地 Maven、Vue 构建，再将两端的声明合并到 `dist/whim-plugin.json`。仅构建自己信任的工程。SDK 的编译器只在开发机加载源码，安装、启用和调用插件的过程中都不执行 Maven、Node 或插件类。

简单的宿主表单也可以直接编写[单文件清单](legacy.md)。两种方式生成的安装包遵循相同的检查和授权流程。

## 发布包

1. 最终生成的 [v2 清单](../../whim-plugin-contract/src/main/resources/META-INF/whim/plugin-manifest-v2.schema.json) 声明 `manifestVersion: 2` 和 `supportedApiVersions: [4]`，仅一个工作区操作声明 `showInMenu: true`。普通表单使用 `action: "page"`，分组列表使用 `action: "plugin.storage"` 并提供 `view`。
2. 用 [CLI](../../../whim-vue/packages/plugin-sdk-legacy/README.md) 打包。ZIP 根目录只允许 UTF-8 清单 `whim-plugin.json` 和可选的 PNG 图片 `logo.png`。清单最多 256 KiB，图片最多 1 MiB，原始 ZIP 最多 64 MiB。不得包含类、依赖、动态库、脚本、页面或其他资源。
3. 上传后核对来源与 SHA-256。审批网络时逐个核对完整域名和路径。非官方包另需确认当前归档摘要。审批按安装记录保存，切换版本必须重新授权。
4. 给角色分配页面与按钮。工作区随请求返回版本摘要 `revision`，后台操作必须原样携带。撤销能力与调用共用安装行锁，撤权提交后新请求立即受限，之前已经传出的数据无法追回。

## 声明式执行

API 4 声明包在宿主内解析和校验表单字段，按已授权的固定操作调用服务，不装载插件脚本或 JAR。Java 模块的运行方式见[内置插件运行器](../../../docs/内置插件运行器.md)。

## 升级

先停止旧后端，更新前后端并关闭旧工作区。首次启动由 Flyway V15 停用旧插件并增加私有附件索引。历史 `pluginFiles` 目录请保留备份。新附件存储需配置为私有，禁止通过静态资源目录或公开存储桶直接访问。
