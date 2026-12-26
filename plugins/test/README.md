# test

## IDEA 开发

在 Whim 源码仓库里创建的工程，请打开仓库根目录，以 JDK 25 或更高版本导入根 `pom.xml`，使用 `dev` 配置并重新加载 Maven 项目。

在仓库根目录执行以下命令。`sync` 可在克隆后或依赖安装中断后恢复工程。

```sh
node whim sync test
node whim check test
node whim build test
```

`build` 的输出在本插件 `target/` 下，包含 ZIP 和对应的 SHA-256。联调前填写本插件 `.whim/dev.env` 中的独立开发库信息。启动时会执行 Flyway。

```sh
node whim dev test
```

IDEA 中可选「插件 · test · 开发」或「打包」。需要断点时，运行「插件 · test · 调试启动」，等端口就绪后再用 Debug 运行「插件 JVM 调试」。首次登录管理端需要本地安装 ZIP、确认风险并授权启用。

## 文件分工

- `src/main/plugin/whim-plugin.json` 管理名称、标识、入口和能力。
- `dev.whim.plugins.testplugin` 是 Java 根包。页面权限为 `plugin:test:view`。
- `plugin.project.json` 管理页面与操作。`registration.json` 和 `frontend/src/whim.generated.ts` 由工具生成。
- `frontend/src/views/home/index.vue` 是空白首页。可在 `src/main/plugin/` 下添加自己的 `logo.png`。
- 提交前端锁文件和生成文件，勿提交 `.whim/`、凭据或本机构建产物。
