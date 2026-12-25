package ru.kit.schedule.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val WEEKDAYS_SHORT = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
private val WEEKDAYS_FULL = listOf(
    "понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье",
)
private val MONTHS_SHORT = listOf(
    "янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек",
)
private val MONTHS_GENITIVE = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val SHORT_FORMAT = DateTimeFormatter.ofPattern("dd.MM, HH:mm")

fun String.toLocalDateOrNull(): LocalDate? = runCatching { LocalDate.parse(this) }.getOrNull()

fun LocalDate.weekdayShortRu(): String = WEEKDAYS_SHORT[dayOfWeek.value - 1]

fun LocalDate.weekdayFullRu(): String = WEEKDAYS_FULL[dayOfWeek.value - 1]
    .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

fun LocalDate.monthShortRu(): String = MONTHS_SHORT[monthValue - 1]

fun LocalDate.monthGenitiveRu(): String = MONTHS_GENITIVE[monthValue - 1]

fun LocalDate.humanDateRu(): String = "$dayOfMonth ${monthGenitiveRu()}"

fun formatUpdatedAt(timestamp: Long): String {
    if (timestamp <= 0L) return "ещё не обновлялось"
    val moment = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
    return if (moment.toLocalDate() == LocalDate.now()) {
        "сегодня, ${moment.format(TIME_FORMAT)}"
    } else {
        moment.format(SHORT_FORMAT)
    }
}

fun plural(count: Int, one: String, few: String, many: String): String {
    val mod100 = count % 100
    val mod10 = count % 10
    return when {
        mod100 in 11..14 -> many
        mod10 == 1 -> one
        mod10 in 2..4 -> few
        else -> many
    }
}
