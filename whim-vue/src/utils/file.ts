/** 文件列表、上传进度和插件包统一按字节格式化，兼容后端 Long 的字符串表示。 */
export function formatFileSize(size: string | number) {
  const bytes = Number(size)
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

/** 用户管理和个人资料在裁剪头像前使用相同的文件校验规则。 */
export function getAvatarFileError(file: File): string | undefined {
  if (!['image/jpeg', 'image/png', 'image/gif'].includes(file.type)) {
    return '头像仅支持JPG、PNG或GIF图片'
  }
  if (!file.size || file.size > 5 * 1024 * 1024) return '头像图片不能为空且不能超过5MB'
}
