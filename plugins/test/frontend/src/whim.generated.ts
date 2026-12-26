// 由 Whim CLI 自动生成，请修改 Java 控制器或 plugin.project.json 后运行 sync。
import { request, RequestMethod, type PluginRequestOptions } from '@whim/plugin-sdk'

export const api = {
  view<T = void>(options: Pick<PluginRequestOptions, 'signal'> = {}) {
    return request<T>('/view', RequestMethod.GET, options)
  },
}

