import { readFile, stat, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'

const [, , input, output, owner, department] = process.argv
if (!input || !output || !owner) {
  throw new Error('用法：node migration/import-releases.mjs releases.json import.sql 创建人ID [部门ID]')
}
if ((await stat(input)).size > 64 * 1024 * 1024) throw new Error('历史导出超过 64 MiB')
const records = JSON.parse(await readFile(input, 'utf8'))
if (!Array.isArray(records) || !records.length || records.length > 100000) throw new Error('请提供完整的历史版本数组')
const platforms = new Map(['HARMONY', 'IOS', 'ANDROID', 'WINDOWS'].map(name => [name, 0]))
const ids = new Set()
const versions = new Set()
const attachments = new Set()

/** 大整数标识按十进制原样写入，禁止经过不精确的浮点转换。 */
function identifier(value) {
  if ((typeof value !== 'string' && !Number.isSafeInteger(value)) || !/^[1-9]\d{0,18}$/.test(String(value))
    || BigInt(value) > 9223372036854775807n) throw new Error('历史主键无效，大整数请使用字符串')
  return String(value)
}

/** 文本统一编码为十六进制字面量，不把历史字符串解释成 SQL。 */
function literal(value, max) {
  if (value === null) return 'NULL'
  if (typeof value !== 'string' || !value.trim() || value.length > max) throw new Error('历史字段为空或超长')
  return "CONVERT(X'" + Buffer.from(value).toString('hex') + "' USING utf8mb4)"
}

/** 校验旧版允许的安装方式，避免导入失效的附件键或不可分发的链接。 */
function validateDelivery(row) {
  if (row.fileKey !== null) {
    if (typeof row.fileKey !== 'string' || !/^[a-f0-9]{32}$/.test(row.fileKey)
      || !row.fileName || row.downloadUrl !== null || attachments.has(row.fileKey)) {
      throw new Error('历史附件信息无效或重复')
    }
    attachments.add(row.fileKey)
    return
  }
  const url = URL.parse(row.downloadUrl)
  if (!url || !['http:', 'https:'].includes(url.protocol) || url.username || url.password || row.fileName !== null) {
    throw new Error('历史版本缺少有效的交付方式')
  }
}

const sql = ['-- 仅在 API 3 新表为空、插件已停用且已备份时执行。发生错误请回滚。', 'START TRANSACTION;']
for (const row of records) {
  const id = identifier(row.id)
  const deleted = String(row.deleted) === '0' ? '0' : identifier(row.deleted)
  const businessKey = [row.platform, row.versionCode, deleted].join('/')
  if (!platforms.has(row.platform) || ids.has(id) || versions.has(businessKey) || (deleted !== '0' && deleted !== id)
    || ![0, 1, 2].includes(row.status) || !row.versionName || !row.releaseNotes
    || ![row.versionCode, row.minimumVersionCode, row.revision].every(n => Number.isInteger(n) && n >= 0 && n <= 2147483647)
    || row.minimumVersionCode < 1 || row.minimumVersionCode > row.versionCode
    || (row.status === 0) !== (row.publishTime === null)
    || (row.publishTime !== null && !/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(row.publishTime))) {
    throw new Error('历史版本无效或重复，记录 ID 为 ' + id)
  }
  ids.add(id)
  versions.add(businessKey)
  validateDelivery(row)
  // 已删除的历史发布也要计入平台上限。
  if (row.publishTime !== null) platforms.set(row.platform, Math.max(platforms.get(row.platform), row.versionCode))
  const values = [id, literal(row.platform, 16), literal(row.versionName, 40), row.versionCode,
    row.minimumVersionCode, literal(row.releaseNotes, 2000), literal(row.fileKey, 32), literal(row.fileName, 255),
    literal(row.downloadUrl, 2048), row.status, row.revision, literal(row.publishTime, 19), deleted,
    identifier(owner), department ? identifier(department) : 'NULL', 'CURRENT_TIMESTAMP']
  sql.push('INSERT INTO plugin_app_package_release (id,platform,version_name,version_code,minimum_version_code,'
    + 'release_notes,file_key,file_name,download_url,status,revision,publish_time,deleted,create_by,dept_id,create_time)'
    + ' VALUES (' + values.join(',') + ');')
}
for (const [platform, code] of platforms) {
  if (code) sql.push('UPDATE plugin_app_package_platform SET last_code=' + code
    + ' WHERE platform=' + literal(platform, 16) + ' AND deleted=0 AND last_code<' + code + ';')
}
sql.push('COMMIT;')
await writeFile(resolve(output), sql.join('\n') + '\n', { flag: 'wx', mode: 0o600 })
console.info('已生成待审核的迁移脚本，版本数', ids.size, '，附件数', attachments.size)
