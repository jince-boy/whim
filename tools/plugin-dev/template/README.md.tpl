# __PLUGIN_ID__

## IDEA 开发

在 Whim 源码仓库里创建的工程，请打开仓库根目录，以 JDK 25 或更高版本导入根 `pom.xml`，使用 `dev` 配置并重新加载 Maven 项目。

在仓库根目录执行以下命令。`sync` 可在克隆后或依赖安装中断后恢复工程。

```sh
node whim sync __DIRECTORY__
node whim check __DIRECTORY__
node whim build __DIRECTORY__
```

`build` 的输出在本插件 `target/` 下，包含 ZIP 和对应的 SHA-256。联调时优先复用本机后端，未启动时沿用宿主 dev 配置并执行 Flyway。需要覆盖配置时可编辑本插件的 `.whim/dev.env`。

```sh
node whim dev __DIRECTORY__
```

首次登录管理端需要本地安装 ZIP、确认风险并授权启用。需要 Java 热重载时，先停止原宿主，再由 `dev` 启动。需要断点时执行 `node whim dev __DIRECTORY__ --debug-own-code`，端口就绪后再用 Debug 运行「插件 JVM 调试」。契约变更需重新确认。

在根目录执行 `node whim uninstall __DIRECTORY__` 并确认，会永久删除本地工程和 Maven 登记。后台已安装版本须单独卸载。

使用 `node whim page __DIRECTORY__ <页面标识>` 添加空白页面与访问权限，在 `plugin.project.json` 中调整标题、目录和排序。

## 文件分工

- `src/main/plugin/whim-plugin.json` 管理名称、标识、入口和能力。
- `__PACKAGE__` 是 Java 根包。页面权限为 `plugin:__PLUGIN_ID__:view`。
- `plugin.project.json` 管理页面、导航目录和操作。每个页面声明独立入口权限，入口脚本按 `frontend/src/views/<页面标识>/index.vue` 自动收集组件。`registration.json` 和 `frontend/src/whim.generated.ts` 由工具生成。
- `frontend/src/views/home/index.vue` 是空白首页。可在 `src/main/plugin/` 下添加自己的 `logo.png`。
- 提交前端锁文件和生成文件，勿提交 `.whim/`、凭据或本机构建产物。
