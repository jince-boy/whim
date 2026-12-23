import dayjs from 'dayjs'

type DateRange = readonly [number, number] | null
const dateTimeFormat = 'YYYY-MM-DD HH:mm:ss'

/** 将日期时间选择器的本地时间范围转换为列表和导出的查询参数。 */
export function getDateRangeParams(range: DateRange) {
  return {
    startTime: range ? dayjs(range[0]).format(dateTimeFormat) : undefined,
    endTime: range ? dayjs(range[1]).format(dateTimeFormat) : undefined,
  }
}

/** 在已选筛选条件中展示与请求一致的起止时间。 */
export function formatDateRange(range: DateRange) {
  if (!range) return ''
  const { startTime, endTime } = getDateRangeParams(range)
  return `${startTime} 至 ${endTime}`
}
