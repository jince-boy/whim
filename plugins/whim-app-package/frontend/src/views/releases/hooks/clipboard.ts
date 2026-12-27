import { message } from '@whim/plugin-sdk'

/** 宿主弹窗与插件页面共用 SDK 消息接口，复制失败时保留可手动选择的文本。 */
export async function copyText(value: string) {
  try {
    await navigator.clipboard.writeText(value)
    message.success('已复制')
  } catch {
    message.warning('浏览器未允许复制，请选中文本手动复制')
  }
}
