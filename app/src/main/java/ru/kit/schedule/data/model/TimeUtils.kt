package ru.kit.schedule.data.model

/** Время начала и окончания пары в формате HH:mm. */
data class TimeRange(val start: String, val end: String?)

private val RANGE_RE = Regex("""(\d{1,2})[:.](\d{2})\s*[-–—]\s*(\d{1,2})[:.](\d{2})""")
private val POINT_RE = Regex("""(\d{1,2})[:.](\d{2})""")

fun parseTimeRange(raw: String?): TimeRange? {
    if (raw.isNullOrBlank()) return null
    RANGE_RE.find(raw)?.let { match ->
        return TimeRange(
            start = clock(match.groupValues[1], match.groupValues[2]),
            end = clock(match.groupValues[3], match.groupValues[4]),
        )
    }
    POINT_RE.find(raw)?.let { match ->
        return TimeRange(clock(match.groupValues[1], match.groupValues[2]), null)
    }
    return null
}

fun timeStartMinutes(raw: String?): Int? = parseTimeRange(raw)?.start?.let { value ->
    val parts = value.split(':')
    parts.getOrNull(0)?.toIntOrNull()?.let { hours -> hours * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0) }
}

private fun clock(hours: String, minutes: String): String {
    val h = hours.toIntOrNull() ?: 0
    val m = minutes.toIntOrNull() ?: 0
    return "%02d:%02d".format(h, m)
}
