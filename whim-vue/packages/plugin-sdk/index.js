// 开发包仅提供编译入口；安装产物由 Whim 提供同一版本的运行接口。
const runtime = globalThis.__WHIM_NATIVE_V1__?.sdk
if (!runtime) throw new Error('Whim 原生插件只能在支持 SDK v1 的宿主中运行')
export const {
  DataTable, TableAction, useDataTable, SearchForm, useSearchForm, useFormDialog,
  AppIcon, createIcon, message, formatFileSize, request, RequestMethod, usePlugin,
} = runtime
