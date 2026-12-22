# Whim 旧版声明式插件 SDK 0.4.0

> 本页描述当前管理后台的声明式插件。使用独立 Java 业务 JAR 时，参阅 [Whim 内置插件运行器](../../../docs/内置插件运行器.md) 和 [分阶段开发规划](../../../docs/插件系统开发规划.md)。

平台 API 4 使用[声明式清单](../../whim-plugin-contract/src/main/resources/META-INF/whim/plugin-manifest-v2.schema.json)。宿主提供操作、渲染表单、检查权限和访问资源。安装包只包含根目录的 `whim-plugin.json`，无自定义程序入口。

## 独立插件工程

参考[软件包管理的 Java 与 Vue 源码](../../../plugins/app-package/README.md)。开发机上，Java 入口实现 [WhimPlugin](../legacy/src/main/java/com/whim/plugin/sdk/WhimPlugin.java)，通过 [PluginOperationRegistry](../legacy/src/main/java/com/whim/plugin/sdk/PluginOperationRegistry.java) 将 DTO、Service 和 Mapper 组合为固定操作。Vue 单文件组件定义列表和表单。构建时检查两端的操作绑定并生成完整声明。安装时不加载开发工程及其依赖。

- [打包、授权和部署](package.md)
- [宿主能力和操作参数](java.md)
- [数据库审批与事务](storage.md)
- [打包命令](../../../whim-vue/packages/plugin-sdk-legacy/README.md)

## 安装授权

上传仅保存归档。每个版本独立审批，官方核验只说明来源匹配。管理员可以拒绝可选能力，缺少必需能力时无法启用。系统角色还需获得页面和按钮对应的操作权限。管理员、插件作者或浏览器均不能新增未由宿主实现的动作。

已安装的 API 1 至 3 版本保留在列表中供核对和卸载。V15 停用其活动版本和菜单并清空运行授权。旧包、业务表和历史附件不会自动迁移。旧版 Java 接口、Vue 入口、脚本和 Mapper 不属于 API 4 运行协议。

## 单文件清单结构

下例展示两个私有附件动作和一个独立审批的外部地址。`example.com` 仅为文档占位域名。正式使用时必须指向实际提供 JSON 的固定 HTTPS 路径。

```json
{
  "manifestVersion": 2,
  "pluginId": "privateLibrary",
  "name": "个人附件",
  "version": "1.0.0",
  "supportedApiVersions": [
    4
  ],
  "operations": {
    "workspace": {
      "title": "打开页面",
      "action": "page",
      "showInMenu": true
    },
    "upload": {
      "title": "上传附件",
      "action": "files.upload"
    },
    "download": {
      "title": "下载附件",
      "action": "files.download"
    },
    "status": {
      "title": "读取状态",
      "action": "network.get.status"
    }
  },
  "capabilities": {
    "files.upload": {
      "required": true,
      "reason": "保存当前账号提交的附件"
    },
    "files.download": {
      "required": false,
      "reason": "读取当前账号在此版本上传的附件"
    },
    "network.get.status": {
      "required": false,
      "reason": "读取公开的服务状态",
      "url": "https://example.com/status"
    }
  }
}
```

表单字段由宿主渲染。页面只显示获准的操作，操作的结果按文本展示。外部地址、操作标题、数据和返回文本都不能作为页面脚本执行。
