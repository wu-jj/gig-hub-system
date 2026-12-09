package com.scxd.gig.app.core.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * 时间解析与格式化。
 *
 * 后端没有自定义 LocalDateTime 序列化器，JSR-310 时间按 JavaTimeModule 默认的 ISO-8601 输出（T 分隔），
 * 但历史数据与手工输入可能是空格分隔，这里两种都收。
 * 请求方向必须用 ISO：后端 LocalDateTime.parse 不接受空格分隔，也不接受带时区偏移的字符串。
 */
object TimeUtil {

    private val DISPLAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val DISPLAY_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    private val ISO_LOCAL: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    private val SPACE_LOCAL: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    /** 解析后端返回的时间文本；无法解析时返回 null，界面按"未采集"展示而不是报错。 */
    fun parse(text: String?): LocalDateTime? {
        if (text.isNullOrBlank()) return null
        val value = text.trim()
        return try {
            LocalDateTime.parse(value)
        } catch (ignored: DateTimeParseException) {
            try {
                LocalDateTime.parse(value, SPACE_LOCAL)
            } catch (ignored2: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(value).toLocalDateTime()
                } catch (ignored3: DateTimeParseException) {
                    try {
                        LocalDate.parse(value).atStartOfDay()
                    } catch (ignored4: DateTimeParseException) {
                        null
                    }
                }
            }
        }
    }

    /** 展示用完整时间。 */
    fun display(text: String?, fallback: String = "-"): String =
        parse(text)?.format(DISPLAY) ?: fallback

    /** 列表用的短时间。 */
    fun displayShort(text: String?, fallback: String = "-"): String =
        parse(text)?.format(DISPLAY_SHORT) ?: fallback

    /** 只取日期。 */
    fun displayDate(text: String?, fallback: String = "-"): String =
        parse(text)?.format(DATE) ?: fallback

    /** 当前设备时间，ISO-8601 本地时间，用作 shotAt。 */
    fun nowIso(): String = LocalDateTime.now().format(ISO_LOCAL)

    /** 当前日期，用作 LocalDate 筛选条件。 */
    fun today(): String = LocalDate.now().format(DATE)

    /** 相对今天偏移若干天的日期。 */
    fun dayOffset(days: Long): String = LocalDate.now().plusDays(days).format(DATE)

    /**
     * 分钟数转中文时长。
     * 空值不按 0 展示，避免把"未采集"误读成"0 分钟"。
     */
    fun minutesText(minutes: Long?, fallback: String = "-"): String {
        if (minutes == null) return fallback
        if (minutes < 60) return "$minutes 分钟"
        val hours = minutes / 60
        val rest = minutes % 60
        return if (rest == 0L) "$hours 小时" else "$hours 小时 $rest 分钟"
    }

    /** 文件大小展示。 */
    fun fileSizeText(bytes: Long?, fallback: String = "-"): String {
        if (bytes == null) return fallback
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        }
    }
}
