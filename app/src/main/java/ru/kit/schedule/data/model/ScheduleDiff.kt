package ru.kit.schedule.data.model

data class LessonChange(
    val before: Lesson,
    val after: Lesson,
    val fields: List<String>,
)

data class ScheduleDiff(
    val added: List<Lesson> = emptyList(),
    val changed: List<LessonChange> = emptyList(),
    val removed: List<Lesson> = emptyList(),
) {
    val isEmpty: Boolean get() = added.isEmpty() && changed.isEmpty() && removed.isEmpty()
    val total: Int get() = added.size + changed.size + removed.size
}

/**
 * Сравнение старого и нового снимков расписания.
 *
 * Сравниваются только даты, которые есть в новом файле: архив может хранить
 * более старые дни, и они не должны считаться «удалёнными».
 */
object DiffEngine {

    val lessonComparator: Comparator<Lesson> = compareBy(
        { it.date },
        { it.group },
        { timeStartMinutes(it.time) ?: Int.MAX_VALUE },
        { it.time.orEmpty() },
        { it.discipline.orEmpty() },
    )

    fun compute(
        old: List<Lesson>,
        fresh: List<Lesson>,
        scopeDates: Set<String>,
        group: String?,
        subgroup: Int?,
    ): ScheduleDiff {
        fun matches(lesson: Lesson): Boolean =
            (group == null || lesson.group == group) &&
                (subgroup == null || lesson.subgroup == null || lesson.subgroup == subgroup)

        val oldFiltered = old.filter { it.date in scopeDates && matches(it) }
        val newFiltered = fresh.filter { it.date in scopeDates && matches(it) }

        val oldByKey = LinkedHashMap<String, MutableList<Lesson>>()
        oldFiltered.forEach { oldByKey.getOrPut(it.key) { mutableListOf() }.add(it) }

        val added = mutableListOf<Lesson>()
        val changed = mutableListOf<LessonChange>()
        val unmatchedNew = mutableListOf<Lesson>()

        for (newLesson in newFiltered) {
            val bucket = oldByKey[newLesson.key]
            if (bucket.isNullOrEmpty()) {
                unmatchedNew += newLesson
                continue
            }
            val oldLesson = bucket.removeAt(0)
            val fields = oldLesson.contentDiff(newLesson)
            if (fields.isNotEmpty()) changed += LessonChange(oldLesson, newLesson, fields)
        }

        val remainingOld = oldByKey.values.flatten().toMutableList()
        val removed = mutableListOf<Lesson>()

        // Второй проход: если занятие перенесли по времени, это «изменение»,
        // а не удаление + новое занятие.
        for (newLesson in unmatchedNew) {
            val index = remainingOld.indexOfFirst { it.identity == newLesson.identity }
            if (index >= 0) {
                val before = remainingOld.removeAt(index)
                val fields = before.contentDiff(newLesson).ifEmpty { listOf("время") }
                changed += LessonChange(before, newLesson, fields)
            } else {
                added += newLesson
            }
        }
        removed += remainingOld

        return ScheduleDiff(
            added = added.sortedWith(lessonComparator),
            changed = changed.sortedWith(
                compareBy({ it.after.date }, { timeStartMinutes(it.after.time) ?: Int.MAX_VALUE }),
            ),
            removed = removed.sortedWith(lessonComparator),
        )
    }
}
