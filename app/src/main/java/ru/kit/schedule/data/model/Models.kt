package ru.kit.schedule.data.model

import kotlinx.serialization.Serializable

/**
 * Одно занятие. Дата хранится в ISO-формате (2026-12-22) — так её удобно
 * сортировать и сериализовать, а к виду «22 декабря» она приводится в UI.
 */
@Serializable
data class Lesson(
    val date: String,
    val group: String,
    val time: String? = null,
    val discipline: String? = null,
    val type: String? = null,
    val teacher: String? = null,
    val room: String? = null,
    val link: String? = null,
    val subgroup: Int? = null,
) {
    /** Ключ, по которому занятие считается «тем же самым». */
    val key: String
        get() = listOf(date, group, subgroup ?: 0, time.orEmpty(), discipline.orEmpty()).joinToString("|")

    /** Ключ без времени — нужен, чтобы отличить перенос занятия от отмены+нового. */
    val identity: String
        get() = listOf(date, group, subgroup ?: 0, discipline.orEmpty()).joinToString("|")

    /** Какие поля изменились в рамках одного и того же занятия. */
    fun contentDiff(other: Lesson): List<String> = buildList {
        if (time != other.time) add("время")
        if (type != other.type) add("вид")
        if (teacher != other.teacher) add("преподаватель")
        if (room != other.room) add("аудитория")
        if (link != other.link) add("ссылка")
    }
}

@Serializable
data class StoredSchedule(
    val version: Int = 1,
    val sourceUrl: String = "",
    val fetchedAt: Long = 0L,
    val groups: List<String> = emptyList(),
    val lessons: List<Lesson> = emptyList(),
)

data class ParsedSchedule(
    val dates: List<String>,
    val groups: List<String>,
    val lessons: List<Lesson>,
)

fun List<Lesson>.dates(): List<String> = asSequence().map { it.date }.distinct().sorted().toList()

fun List<Lesson>.groups(): List<String> = asSequence().map { it.group }.distinct().sorted().toList()
