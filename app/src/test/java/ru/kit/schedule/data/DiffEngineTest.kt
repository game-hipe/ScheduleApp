package ru.kit.schedule.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.kit.schedule.data.model.DiffEngine
import ru.kit.schedule.data.model.Lesson

class DiffEngineTest {

    private fun lesson(
        date: String = "2026-12-22",
        time: String = "08:00-09:35",
        teacher: String = "Иванов И.И.",
        room: String = "301",
        discipline: String = "Математика",
    ) = Lesson(
        date = date,
        group = "КИТ-ТС-26-1",
        time = time,
        discipline = discipline,
        type = "лек.",
        teacher = teacher,
        room = room,
    )

    @Test
    fun `teacher and room changes are one change`() {
        val diff = DiffEngine.compute(
            old = listOf(lesson()),
            fresh = listOf(lesson(teacher = "Петров П.П.", room = "305")),
            scopeDates = setOf("2026-12-22"),
            group = "КИТ-ТС-26-1",
            subgroup = null,
        )
        assertEquals(1, diff.changed.size)
        assertEquals(listOf("преподаватель", "аудитория"), diff.changed[0].fields)
        assertTrue(diff.added.isEmpty())
        assertTrue(diff.removed.isEmpty())
    }

    @Test
    fun `moved lesson is a change not remove and add`() {
        val diff = DiffEngine.compute(
            old = listOf(lesson(time = "08:00-09:35")),
            fresh = listOf(lesson(time = "10:00-11:35")),
            scopeDates = setOf("2026-12-22"),
            group = "КИТ-ТС-26-1",
            subgroup = null,
        )
        assertEquals(1, diff.changed.size)
        assertEquals(listOf("время"), diff.changed[0].fields)
        assertTrue(diff.added.isEmpty())
        assertTrue(diff.removed.isEmpty())
    }

    @Test
    fun `lessons outside fresh dates are kept out of diff`() {
        val old = listOf(
            lesson(date = "2026-12-20", discipline = "Старая пара"),
            lesson(date = "2026-12-22"),
        )
        val fresh = listOf(lesson(date = "2026-12-22"))
        val diff = DiffEngine.compute(
            old = old,
            fresh = fresh,
            scopeDates = setOf("2026-12-22"),
            group = "КИТ-ТС-26-1",
            subgroup = null,
        )
        assertTrue(diff.isEmpty)
    }

    @Test
    fun `cancelled lesson is removed`() {
        val old = listOf(lesson(), lesson(discipline = "Физика"))
        val diff = DiffEngine.compute(
            old = old,
            fresh = listOf(lesson()),
            scopeDates = setOf("2026-12-22"),
            group = "КИТ-ТС-26-1",
            subgroup = null,
        )
        assertEquals(1, diff.removed.size)
        assertEquals("Физика", diff.removed[0].discipline)
    }
}
