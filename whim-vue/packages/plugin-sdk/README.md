# @whim/plugin-sdk

**0.3.0 · Vue 3 · Vite 8 · 原生平台 API 3**

独立 Vue 项目使用宿主已有的 Vue、Naive UI、Vue Router、登录态、主题和请求加密。实际运行需进入可信的 Whim 工作区。可在本地独立做类型检查和生产构建。

## 创建页面

安装本包并满足 package.json 的 peerDependencies。在 `vite.config.ts` 中使用以下配置。

```ts
import { createWhimPluginConfig } from '@whim/plugin-sdk/vite'

export default createWhimPluginConfig({ entry: 'src/index.ts' })
```

`src/index.ts` 默认导出一个 Vue 组件。以查询部门为例，以下组件在用户点击时调用清单中的 `page` 操作。

```vue
<script setup lang="ts">
import { ref } from 'vue'
import { NButton } from 'naive-ui'
import { usePlugin } from '@whim/plugin-sdk'

interface Department {
  id: string
  name: string
  children: Department[]
}

const plugin = usePlugin<{ page: { input: void; output: Department[] } }>()
const departments = ref<Department[]>([])

async function loadDepartments() {
  const result = await plugin.invoke('page')
  if (result.code === 200) departments.value = result.data
}
</script>

<template>
  <div>
    <NButton @click="loadDepartments">读取部门</NButton>
    <p v-for="item in departments" :key="item.id">{{ item.name }}</p>
  </div>
</template>
```

## 导出目录

| 入口 | 用途 |
| --- | --- |
| `usePlugin<Operations>()` | 在 setup 内获取本页上下文。泛型将操作码关联到 `input` 和 `output`，无参数时用 void。也可用 `usePlugin().invoke<ResultType>(code, input)`。 |
| `plugin.pluginId / version / revision` | 当前插件标识、版本和安装包摘要。 |
| `plugin.hasOperation / hasCapability / hasPermission` | 判断当前角色的插件操作、安装授权和系统权限。服务端仍逐次校验。 |
| `plugin.invoke(code, input, { signal })` | 自动绑定插件标识并复用宿主请求拦截器，返回 `ApiResponse<T>`。页面卸载或切换版本时取消在途请求，取消不保证撤销服务端已执行的写入。 |
| `plugin.invoke(code, input, { file, signal })` | 通过已授权的附件操作上传单个文件。SDK 负责组装 JSON 命令和二进制分段。 |
| `plugin.getPublicUrl('query' 或 'download', code, params)` | 获得公开分发授权后生成包含部署前缀、插件标识和操作码的 URL，实际可见性由宿主按公开操作和发布状态过滤。 |
| `DataTable / TableAction / useDataTable` | 表格与行操作。用 `@register` 绑定。可使用 `table.searchModel`、`search()`、`resetSearch()`、`reload()` 和选中项方法。 |
| `SearchForm / useSearchForm` | 独立查询表单，支持草稿、提交值、查询和重置。表格内查询直接使用 `search` 配置与 `#search` 插槽。 |
| `useFormDialog()` | 提供 `openFormDialog`、`openConfirmDialog` 和 `openDeleteDialog`。表单通过 `defineExpose({ formRef, formModel })` 暴露校验实例与编辑草稿。 |
| `AppIcon / createIcon / message / formatFileSize` | 宿主图标、消息和文件大小格式化。 |
| `request / RequestMethod` | 直接调用允许访问的宿主 HTTP 接口，遵循宿主的请求配置与身份权限。 |
| `TablePage<Row> / TablePageQuery` | 通用分页及查询参数，主键可能为字符串，请勿强制转换为 Number。 |

## 构建约束

先运行项目的 `vue-tsc --noEmit`，再执行 `vite build`。生成的 `dist/page.js` 放进 ZIP 的 `ui/page.js`。Vue 单文件组件使用 `<style scoped>`，生成的 CSS 内联到入口并随页面激活和停用挂载、释放。其他资源须内联，禁止全局重置、外部脚本和独立分包。入口总计不超过 256 KiB。

仅加载审核过的包。页面脚本与宿主同源，SDK 的权限判断用于交互展示。工作区重新激活时按安装摘要更新组件。

## 打包

安装 SDK 后，工程可以通过 npm 脚本执行 `whim-plugin ..`。参数是包含 `whim-plugin.json`、`backend` 和 `frontend` 的插件根目录。CLI 将已编译的 Java 类和 Vue 页面放入同一个 ZIP，并输出 SHA-256。缺少清单声明的入口或 Mapper 时停止。传入 `--source` 可单独生成源码归档，源码归档不能用于安装。
