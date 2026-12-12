package com.scxd.gig.app.ui.message

import com.scxd.gig.app.data.model.MessageQueryBody
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class MessageFilters(
    val type: String? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null
) {
    fun toQuery(unreadOnly: Boolean) = MessageQueryBody(
        type = type,
        read = false.takeIf { unreadOnly },
        createdFrom = from?.atStartOfDay()?.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
        createdTo = to?.atTime(23, 59, 59)?.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
    )

    companion object {
        fun parse(type: String?, fromText: String, toText: String): Result<MessageFilters> = runCatching {
            val from = parseDate(fromText, "开始日期")
            val to = parseDate(toText, "结束日期")
            require(from == null || to == null || from <= to) { "结束日期不能早于开始日期" }
            MessageFilters(type, from, to)
        }

        private fun parseDate(input: String, label: String): LocalDate? {
            val text = input.trim()
            if (text.isEmpty()) return null
            val invalidDate = "${label}须为有效日期（YYYY-MM-DD）"
            require(text.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) { invalidDate }
            return try {
                LocalDate.parse(text).also { require(it.year in 1000..9999) { invalidDate } }
            } catch (_: DateTimeParseException) {
                throw IllegalArgumentException(invalidDate)
            }
        }
    }
}
