import { h, type VNode } from 'vue'
import { NTag, type TagProps } from 'naive-ui'

/** 基于当前快照读取字典，宿主和插件分别提供有权访问的数据。 */
export function createDictionaryReader<T extends { label: string; value: string }>(
  getDictOptions: (type: string) => T[],
) {
  function getDictNumberOptions(type: string) {
    return getDictOptions(type)
      .map((item) => ({ label: item.label, value: Number(item.value) }))
      .filter((item) => Number.isFinite(item.value))
  }

  function getDictData(type: string, value: string | number) {
    return (
      getDictOptions(type).find((item) => item.value === String(value)) ?? {
        label: String(value),
        listClass: 'default' as const,
      }
    )
  }

  return { getDictOptions, getDictNumberOptions, getDictData }
}

/** 使用字典项的文案和样式渲染表格标签，默认继承所在表格的尺寸。 */
export function renderDictionaryTag(
  item: { label: string; listClass: TagProps['type'] },
  size?: TagProps['size'],
): VNode {
  return h(NTag, { bordered: false, type: item.listClass, size }, () => item.label)
}
