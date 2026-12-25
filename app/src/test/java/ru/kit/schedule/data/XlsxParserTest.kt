package ru.kit.schedule.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XlsxParserTest {

    private val parsed by lazy {
        val bytes = javaClass.getResourceAsStream("/sample_schedule.xlsx")!!.readBytes()
        XlsxParser.parse(bytes)
    }

    @Test
    fun `dates are parsed in order`() {
        assertEquals(listOf("2026-12-22", "2026-12-23"), parsed.dates)
    }

    @Test
    fun `group typo variants are normalized`() {
        assertEquals(
            listOf("КИТ-ВР-26", "КИТ-СИСА-26-1", "КИТ-СИСА-26-2", "КИТ-ТС-26-1"),
            parsed.groups,
        )
    }

    @Test
    fun `all lessons are extracted`() {
        assertEquals(10, parsed.lessons.size)
        assertTrue(parsed.lessons.none { it.discipline.isNullOrBlank() })
    }

    @Test
    fun `numeric room hyperlink and subgroup are parsed`() {
        val math = parsed.lessons.first { it.discipline == "Математика" }
        assertEquals("2026-12-22", math.date)
        assertEquals("КИТ-ТС-26-1", math.group)
        assertEquals("08:00-09:35", math.time)
        assertEquals("301", math.room)
        assertEquals("https://example.com/math", math.link)
        assertNull(math.subgroup)

        val english = parsed.lessons.filter { it.discipline.orEmpty().startsWith("Иностранный") }
        assertEquals(2, english.size)
        assertEquals(setOf(1, 2), english.mapNotNull { it.subgroup }.toSet())
        assertTrue(english.all { it.time == "09:50-11:25" })
        assertEquals("https://example.com/english", english.first { it.subgroup == 1 }.link)
    }

    @Test
    fun `type only rows are ignored`() {
        assertTrue(parsed.lessons.none { it.time == "12:00-12:45" })
    }

    @Test
    fun `date without space and session row are supported`() {
        val session = parsed.lessons.firstOrNull {
            it.date == "2026-12-23" && it.discipline == "Сессия"
        }
        assertNotNull(session)
        assertEquals("КИТ-СИСА-26-2", session!!.group)
    }

    @Test
    fun `missing header block still uses known columns`() {
        val consult = parsed.lessons.first { it.discipline.orEmpty().startsWith("Консультация") }
        assertEquals("КИТ-ВР-26", consult.group)
        assertEquals("11:00-11:45", consult.time)
        assertEquals("с/зал", consult.room)
        assertEquals("конс.", consult.type)
    }

    @Test
    fun `nbsp and extra spaces are cleaned`() {
        assertEquals("Консультация к экзамену", parsed.lessons.first {
            it.discipline.orEmpty().startsWith("Консультация")
        }.discipline)
    }
}
