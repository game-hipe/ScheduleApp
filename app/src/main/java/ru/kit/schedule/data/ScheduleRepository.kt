package ru.kit.schedule.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.kit.schedule.data.model.DiffEngine
import ru.kit.schedule.data.model.ParsedSchedule
import ru.kit.schedule.data.model.ScheduleDiff
import ru.kit.schedule.data.model.StoredSchedule
import ru.kit.schedule.data.model.Lesson

data class RefreshResult(
    val stored: StoredSchedule,
    val diff: ScheduleDiff,
    val firstImport: Boolean,
    val parsedCount: Int,
)

class ScheduleRepository(
    private val storage: ScheduleStorage,
    private val fetcher: ScheduleFetcher,
) {
    private val refreshMutex = Mutex()

    suspend fun load(): StoredSchedule = withContext(Dispatchers.IO) { storage.read() }

    suspend fun clear() = withContext(Dispatchers.IO) { storage.clear() }

    /**
     * Скачивает и парсит файл, сравнивает с архивом и сохраняет результат.
     *
     * Свежие даты заменяются целиком, а даты, которых нет в новом файле,
     * остаются в архиве. Так «хранятся все уроки», но отмены внутри
     * актуального файла всё равно подхватываются.
     */
    suspend fun refresh(url: String, group: String?, subgroup: Int?): RefreshResult =
        refreshMutex.withLock {
            withContext(Dispatchers.IO) {
                val bytes = fetcher.download(url)
                val parsed = XlsxParser.parse(bytes)
                val current = storage.read()

                val sameSource = current.sourceUrl == url
                val oldLessons = if (sameSource) current.lessons else emptyList()
                val oldGroups = if (sameSource) current.groups else emptyList()

                val diff = if (sameSource) {
                    DiffEngine.compute(
                        old = oldLessons,
                        fresh = parsed.lessons,
                        scopeDates = parsed.dates.toSet(),
                        group = group,
                        subgroup = subgroup,
                    )
                } else {
                    ScheduleDiff()
                }

                val merged = merge(oldLessons, parsed)
                val groups = (merged.map { it.group } + oldGroups + parsed.groups)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()

                val stored = StoredSchedule(
                    sourceUrl = url,
                    fetchedAt = System.currentTimeMillis(),
                    groups = groups,
                    lessons = merged,
                )
                storage.write(stored)

                RefreshResult(
                    stored = stored,
                    diff = diff,
                    firstImport = !sameSource || oldLessons.isEmpty(),
                    parsedCount = parsed.lessons.size,
                )
            }
        }

    private fun merge(oldLessons: List<Lesson>, parsed: ParsedSchedule): List<Lesson> {
        val freshDates = parsed.dates.toSet()
        val kept = oldLessons.filter { it.date !in freshDates }
        return (kept + parsed.lessons)
            .distinct()
            .sortedWith(DiffEngine.lessonComparator)
    }
}
