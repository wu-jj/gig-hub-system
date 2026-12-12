import dayjs from 'dayjs'
import customParseFormat from 'dayjs/plugin/customParseFormat'

dayjs.extend(customParseFormat)

// 展示统一用空格分隔；解析必须同时兼容后端实际输出的两种形态。
// spring.jackson.date-format 只作用于 java.util.Date，JSR-310 的 LocalDateTime 走 JavaTimeModule
// 默认的 ISO-8601（T 分隔），所以后端返回的是 "yyyy-MM-ddTHH:mm:ss"；空格形态留给历史数据与手工输入。
const DATE_TIME_PATTERN = 'YYYY-MM-DD HH:mm:ss'
const DATE_PATTERN = 'YYYY-MM-DD'
const PARSE_PATTERNS = [
  DATE_TIME_PATTERN,
  'YYYY-MM-DDTHH:mm:ss',
  'YYYY-MM-DDTHH:mm:ss.SSS',
  DATE_PATTERN
]

export function parseDateTime(value) {
  if (!value) return null
  const parsed = dayjs(value, PARSE_PATTERNS, true)
  return parsed.isValid() ? parsed : null
}

export function formatDateTime(value, fallback = '-') {
  const parsed = parseDateTime(value)
  return parsed ? parsed.format(DATE_TIME_PATTERN) : fallback
}

export function formatDate(value, fallback = '-') {
  const parsed = parseDateTime(value)
  return parsed ? parsed.format(DATE_PATTERN) : fallback
}

// 把后端返回的 "yyyy-MM-dd HH:mm:ss" 转成 el-date-picker 需要的 Date 对象。
export function toPickerDate(value) {
  return parseDateTime(value)?.toDate() ?? null
}

// 提交给后端的 ISO-8601 本地时间，例如 2026-12-09T10:30:00；
// 后端按 LocalDateTime 解析，不接受带时区偏移的字符串。
export function toIsoDateTime(value, fallback = null) {
  if (!value) return fallback
  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format('YYYY-MM-DDTHH:mm:ss') : fallback
}

// el-date-picker 的 Date 转后端 LocalDate 所需的 yyyy-MM-dd。
export function toIsoDate(value, fallback = null) {
  if (!value) return fallback
  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format(DATE_PATTERN) : fallback
}

// 分钟数转中文时长；空值不按 0 展示，避免把"未采集"误读成"0 分钟"。
export function formatMinutes(minutes, fallback = '-') {
  if (minutes === null || minutes === undefined || minutes === '') return fallback
  const total = Number(minutes)
  if (Number.isNaN(total)) return fallback
  if (total < 60) return `${total} 分钟`
  const hours = Math.floor(total / 60)
  const rest = total % 60
  return rest === 0 ? `${hours} 小时` : `${hours} 小时 ${rest} 分钟`
}

export function formatFileSize(bytes, fallback = '-') {
  if (bytes === null || bytes === undefined) return fallback
  const size = Number(bytes)
  if (Number.isNaN(size)) return fallback
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

export function isImage(contentType) {
  return typeof contentType === 'string' && contentType.toLowerCase().startsWith('image/')
}

// 调试单分组日期：已首次派单按首次派单日，未派待准备按创建日。
export function debugGroupDate(order) {
  return order?.firstDispatchedAt || order?.createdTime || null
}

export function shortText(text, max = 40) {
  if (!text) return '-'
  return text.length > max ? `${text.slice(0, max)}…` : text
}

// 新单存储身份快照，老单可能仅保存姓名。展示时保留业务当时的称呼。
export function personName(snapshot, fallback = '-') {
  if (!snapshot) return fallback
  if (typeof snapshot === 'string' && !snapshot.trim().startsWith('{')) return snapshot
  try {
    const person = typeof snapshot === 'string' ? JSON.parse(snapshot) : snapshot
    return person.name || person.displayName || person.username || person.employeeNo || fallback
  } catch {
    return fallback
  }
}
