import type { ApiResponse } from '@whim/plugin-sdk'
export { api } from '../../../whim.generated'

/** 统一识别业务错误，调用方保留未保存的表单。 */
export async function result<T>(response: Promise<ApiResponse<T>>) {
  const { code, data, message } = await response
  if (code !== 200) throw new Error(message || '操作失败')
  return data
}
