package ru.kit.schedule.data

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import ru.kit.schedule.data.model.DiffEngine
import ru.kit.schedule.data.model.Lesson
import ru.kit.schedule.data.model.ParsedSchedule
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.TreeMap
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

class ScheduleParseException(message: String) : Exception(message)

/**
 * Лёгкий парсер XLSX без Apache POI: XLSX — это ZIP с XML.
 * Читаем только нужные части (sharedStrings, workbook, листы), поэтому
 * приложение остаётся компактным и не тянет тяжёлые зависимости.
 *
 * Поддерживается формат расписания КИТ: дата в заголовке листа,
 * группы вида «КИТ-ТС-26-1 — 30 СТУДЕНТОВ», шапка Время/Дисциплина/Вид/
 * Преподаватель/Ауд./Ссылки, маркеры подгрупп «1пг», «2 п/г» и т. п.
 */
object XlsxParser {

    private const val MAX_ENTRY_BYTES = 40L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 80L * 1024 * 1024

    private val MONTHS = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4,
        "мая" to 5, "июня" to 6, "июля" to 7, "августа" to 8,
        "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12,
    )

    private val DATE_RE = Regex("""(\d{1,2})\s*([а-яА-ЯёЁ]+)\s+(\d{4})""")
    private val NUMERIC_DATE_RE = Regex("""(\d{1,2})[.](\d{1,2})[.](\d{4})""")
    private val DASH_SPACE_RE = Regex("""-\s""")
    private val WHITESPACE_RE = Regex("""[ \t\r\n]+""")

    // Маркеры подгрупп: «1пг», «2 п/г», «1 пг.», «1 подгруппа».
    private val SUBGROUP_RE = Regex("""(?<!\d)([1-9])\s*(?:п\s*[/.]?\s*г|подгр(?:уппа)?\.?)""")
    private val SUBGROUP_AFTER_RE = Regex("""подгрупп\w*\s*([1-9])""")

    private val DEFAULT_HEADER = mapOf(
        "time" to 1,      // B
        "disc" to 2,      // C
        "type" to 3,      // D
        "teacher" to 4,   // E
        "room" to 5,      // F
        "link" to 6,      // G
    )

    fun parse(bytes: ByteArray): ParsedSchedule {
        val zip = try {
            readZip(bytes)
        } catch (e: ScheduleParseException) {
            throw e
        } catch (e: Exception) {
            throw ScheduleParseException("Не удалось открыть XLSX: ${e.message ?: "файл повреждён"}")
        }

        val sharedStrings = try {
            parseSharedStrings(zip["xl/sharedStrings.xml"])
        } catch (e: Exception) {
            throw ScheduleParseException("Не удалось прочитать строки файла")
        }

        val sheets = resolveSheets(zip)
        if (sheets.isEmpty()) {
            throw ScheduleParseException("В файле нет листов с расписанием")
        }

        val byDate = TreeMap<LocalDate, LinkedHashMap<String, MutableList<Lesson>>>()
        var foundDate = false

        for (sheet in sheets) {
            val xml = zip[sheet.path] ?: continue
            val sheetRels = zip[relsPath(sheet.path)]
                ?.let { runCatching { parseRelationships(it) }.getOrDefault(emptyMap()) }
                .orEmpty()
            val data = try {
                parseSheet(xml, sharedStrings, sheetRels)
            } catch (e: Exception) {
                throw ScheduleParseException("Не удалось прочитать лист «${sheet.name}»")
            }
            val date = findDate(data) ?: continue
            foundDate = true
            val groups = byDate.getOrPut(date) { LinkedHashMap() }
            extractRows(date, data, groups)
        }

        if (!foundDate) {
            throw ScheduleParseException("В файле не найдены даты занятий. Проверьте формат расписания.")
        }

        val allGroups = mutableListOf<String>()
        val allLessons = mutableListOf<Lesson>()
        for (groupMap in byDate.values) {
            for ((group, lessons) in groupMap) {
                allGroups += group
                allLessons += lessons
            }
        }

        return ParsedSchedule(
            dates = byDate.keys.map { it.toString() },
            groups = allGroups.distinct().sorted(),
            lessons = allLessons.distinct().sortedWith(DiffEngine.lessonComparator),
        )
    }

    // ---------------------------------------------------------------- ZIP / XML

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
            throw ScheduleParseException("Файл не похож на XLSX")
        }
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    if (entry.size > MAX_ENTRY_BYTES) throw ScheduleParseException("Слишком большой лист в файле")
                    val data = zis.readBytes()
                    total += data.size
                    if (total > MAX_TOTAL_BYTES) throw ScheduleParseException("Распакованный файл слишком большой")
                    entries[entry.name.replace('\\', '/')] = data
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    private fun parseXml(bytes: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        val parser = factory.newSAXParser()
        parser.parse(ByteArrayInputStream(bytes), handler)
    }

    private fun tag(qName: String?): String = qName?.substringAfter(':').orEmpty()

    private fun parseSharedStrings(xml: ByteArray?): List<String> {
        if (xml == null) return emptyList()
        val result = ArrayList<String>()
        parseXml(xml, object : DefaultHandler() {
            private var inSi = false
            private var inText = false
            private var phoneticDepth = 0
            private val buffer = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (tag(qName)) {
                    "si" -> {
                        inSi = true
                        buffer.setLength(0)
                    }
                    "rPh" -> if (inSi) phoneticDepth++
                    "t" -> if (inSi && phoneticDepth == 0) inText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inSi && inText) buffer.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (tag(qName)) {
                    "t" -> inText = false
                    "rPh" -> if (phoneticDepth > 0) phoneticDepth--
                    "si" -> {
                        inSi = false
                        result += buffer.toString()
                    }
                }
            }
        })
        return result
    }

    private data class SheetEntry(val name: String, val rid: String?)
    private data class SheetRef(val name: String, val path: String)

    private fun parseWorkbookSheets(xml: ByteArray): List<SheetEntry> {
        val result = mutableListOf<SheetEntry>()
        parseXml(xml, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                if (tag(qName) != "sheet" || attributes == null) return
                val name = attributes.getValue("name") ?: return
                val rid = attributes.getValue("r:id") ?: attributeEndingWith(attributes, "id")
                result += SheetEntry(name, rid)
            }
        })
        return result
    }

    private fun parseRelationships(xml: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        parseXml(xml, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                if (tag(qName) != "Relationship" || attributes == null) return
                val id = attributes.getValue("Id") ?: return
                val target = attributes.getValue("Target") ?: return
                result[id] = target
            }
        })
        return result
    }

    private fun attributeEndingWith(attributes: Attributes, suffix: String): String? {
        for (i in 0 until attributes.length) {
            if (attributes.getQName(i).substringAfter(':') == suffix) return attributes.getValue(i)
        }
        return null
    }

    private fun resolveSheets(zip: Map<String, ByteArray>): List<SheetRef> {
        val workbookRels = zip["xl/_rels/workbook.xml.rels"]
            ?.let { runCatching { parseRelationships(it) }.getOrDefault(emptyMap()) }
            .orEmpty()

        val result = mutableListOf<SheetRef>()
        val workbook = zip["xl/workbook.xml"]
        if (workbook != null) {
            parseWorkbookSheets(workbook).forEach { entry ->
                val target = entry.rid?.let { workbookRels[it] } ?: return@forEach
                val path = normalizeZipPath(target)
                if (zip.containsKey(path)) result += SheetRef(entry.name, path)
            }
        }

        if (result.isEmpty()) {
            val regex = Regex("""xl/worksheets/sheet(\d+)\.xml""")
            zip.keys
                .filter { regex.matches(it) }
                .sortedBy { regex.find(it)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE }
                .forEachIndexed { index, path -> result += SheetRef("Лист ${index + 1}", path) }
        }
        return result
    }

    private fun normalizeZipPath(target: String): String {
        val relative = target.replace('\\', '/')
            .removePrefix("/")
            .let { if (it.startsWith("xl/")) it else "xl/$it" }
        val parts = ArrayDeque<String>()
        for (part in relative.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(part)
            }
        }
        return parts.joinToString("/")
    }

    private fun relsPath(sheetPath: String): String {
        val dir = sheetPath.substringBeforeLast('/', missingDelimiterValue = "")
        val name = sheetPath.substringAfterLast('/')
        return if (dir.isEmpty()) "_rels/$name.rels" else "$dir/_rels/$name.rels"
    }

    // ---------------------------------------------------------------- sheets

    private data class RowData(
        val number: Int,
        val cells: List<Any?>,
        val refs: Map<Int, String>,
    )

    private data class SheetData(
        val rows: List<RowData>,
        val hyperlinks: Map<String, String>,
    )

    private fun parseSheet(xml: ByteArray, shared: List<String>, rels: Map<String, String>): SheetData {
        val rows = mutableListOf<RowData>()
        val hyperlinks = mutableMapOf<String, String>()

        parseXml(xml, object : DefaultHandler() {
            private var inRow = false
            private var rowNumber = 0
            private var lastRowNumber = 0
            private var cells = mutableListOf<Any?>()
            private var refs = mutableMapOf<Int, String>()
            private var inCell = false
            private var cellColumn = 0
            private var cellType: String? = null
            private var inValue = false
            private var inInlineText = false
            private var buffer = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (tag(qName)) {
                    "row" -> {
                        inRow = true
                        val parsed = attributes?.getValue("r")?.toIntOrNull()
                        rowNumber = parsed ?: (lastRowNumber + 1)
                        lastRowNumber = rowNumber
                        cells = mutableListOf()
                        refs = mutableMapOf()
                    }
                    "c" -> {
                        if (!inRow) return
                        inCell = true
                        cellType = attributes?.getValue("t")
                        val ref = attributes?.getValue("r")
                        cellColumn = columnIndex(ref) ?: cells.size
                        if (ref != null) refs[cellColumn] = ref
                        buffer = StringBuilder()
                        inValue = false
                        inInlineText = false
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell) inInlineText = true
                    "hyperlink" -> {
                        if (attributes == null) return
                        val ref = attributes.getValue("ref") ?: return
                        val rid = attributes.getValue("r:id") ?: attributeEndingWith(attributes, "id") ?: return
                        val target = rels[rid] ?: return
                        if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:")) {
                            hyperlinks[ref] = target
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inCell && (inValue || inInlineText)) buffer.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (tag(qName)) {
                    "c" -> {
                        if (!inCell) return
                        val raw = buffer.toString()
                        val value: Any? = when (cellType) {
                            "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) }
                            "inlineStr", "str" -> raw
                            "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                            "e" -> null
                            else -> raw.toDoubleOrNull() ?: raw.ifBlank { null }
                        }
                        if (cellColumn >= cells.size) {
                            repeat(cellColumn - cells.size + 1) { cells.add(null) }
                        }
                        cells[cellColumn] = value
                        inCell = false
                        inValue = false
                        inInlineText = false
                    }
                    "row" -> {
                        if (inRow) rows += RowData(rowNumber, cells.toList(), refs.toMap())
                        inRow = false
                    }
                }
            }
        })

        return SheetData(rows, hyperlinks)
    }

    private fun columnIndex(ref: String?): Int? {
        if (ref.isNullOrBlank()) return null
        var column = 0
        var hasLetters = false
        for (char in ref) {
            when {
                char in 'A'..'Z' -> {
                    column = column * 26 + (char - 'A' + 1)
                    hasLetters = true
                }
                char in 'a'..'z' -> {
                    column = column * 26 + (char - 'a' + 1)
                    hasLetters = true
                }
                char.isDigit() -> break
            }
        }
        return if (hasLetters && column > 0) column - 1 else null
    }

    // ---------------------------------------------------------------- schedule

    private fun extractRows(
        date: LocalDate,
        sheet: SheetData,
        groups: LinkedHashMap<String, MutableList<Lesson>>,
    ) {
        var currentGroup: String? = null
        var header: Map<String, Int> = DEFAULT_HEADER
        var timeCarry: String? = null
        val dateKey = date.toString()

        for (row in sheet.rows) {
            val firstText = cellText(row, 0)

            if (firstText != null && firstText.startsWith("Курс", ignoreCase = true)) {
                currentGroup = null
                header = DEFAULT_HEADER
                timeCarry = null
                continue
            }

            val groupName = extractGroupName(firstText)
            if (groupName != null) {
                currentGroup = groupName
                groups.getOrPut(groupName) { mutableListOf() }
                timeCarry = null
                continue
            }

            if (row.cells.indices.any { clean(cellText(row, it))?.equals("Время", ignoreCase = true) == true }) {
                val built = buildHeaderMap(row)
                header = if (built.containsKey("time") && built.containsKey("disc")) built else DEFAULT_HEADER + built
                timeCarry = null
                continue
            }

            val group = currentGroup ?: continue

            val rawTime = clean(cellText(row, header["time"]))
            if (rawTime != null) timeCarry = rawTime
            val time = rawTime ?: timeCarry

            val discipline = clean(cellText(row, header["disc"])) ?: continue
            val type = clean(cellText(row, header["type"]))
            val teacher = clean(cellText(row, header["teacher"]))
            val room = clean(cellText(row, header["room"]))

            val linkIndex = header["link"]
            val linkText = clean(cellText(row, linkIndex))
            val linkRef = linkIndex?.let { row.refs[it] }
            val link = linkRef?.let { sheet.hyperlinks[it] } ?: linkText

            val subgroup = detectSubgroup(discipline, type, teacher, room)

            groups.getOrPut(group) { mutableListOf() } += Lesson(
                date = dateKey,
                group = group,
                time = time,
                discipline = discipline,
                type = type,
                teacher = teacher,
                room = room,
                link = link,
                subgroup = subgroup,
            )
        }
    }

    private fun findDate(sheet: SheetData): LocalDate? {
        for (row in sheet.rows.take(5)) {
            val title = clean(cellText(row, 0)) ?: continue
            parseDate(title)?.let { return it }
        }
        return null
    }

    private fun parseDate(title: String): LocalDate? {
        DATE_RE.find(title)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return null
            val month = MONTHS[match.groupValues[2].lowercase()] ?: return null
            val year = match.groupValues[3].toIntOrNull() ?: return null
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
        NUMERIC_DATE_RE.find(title)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val year = match.groupValues[3].toIntOrNull() ?: return null
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
        return null
    }

    private fun extractGroupName(value: String?): String? {
        val text = clean(value) ?: return null
        if (!text.contains("студент", ignoreCase = true)) return null

        val name = when {
            text.contains(" - ") -> text.substringBefore(" - ")
            DASH_SPACE_RE.containsMatchIn(text) -> {
                val match = DASH_SPACE_RE.find(text) ?: return null
                text.substring(0, match.range.first)
            }
            else -> text.substringBefore(' ')
        }.trim().trim('-', ' ')

        if (name.length < 3) return null
        if (name.none { it.isLetter() } || name.none { it.isDigit() }) return null
        return name
    }

    private fun buildHeaderMap(row: RowData): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        for (index in row.cells.indices) {
            when (clean(cellText(row, index))?.lowercase() ?: continue) {
                "время" -> map["time"] = index
                "дисциплина" -> map["disc"] = index
                "вид" -> map["type"] = index
                "преподаватель" -> map["teacher"] = index
                "ауд.", "ауд", "аудитория" -> map["room"] = index
                "ссылки", "ссылка" -> map["link"] = index
            }
        }
        return map
    }

    private fun detectSubgroup(vararg fields: String?): Int? {
        for (field in fields) {
            val flat = field?.lowercase() ?: continue
            SUBGROUP_RE.find(flat)?.let { return it.groupValues[1].toIntOrNull() }
            SUBGROUP_AFTER_RE.find(flat)?.let { return it.groupValues[1].toIntOrNull() }
        }
        return null
    }

    private fun cellText(row: RowData, index: Int?): String? {
        if (index == null || index < 0 || index >= row.cells.size) return null
        return when (val value = row.cells[index]) {
            null -> null
            is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
            is String -> value
            else -> value.toString()
        }
    }

    private fun clean(value: String?): String? {
        if (value == null) return null
        val replaced = value
            .replace('\u00A0', ' ')
            .replace('\u200B', ' ')
            .replace('\u202F', ' ')
            .replace('\uFEFF', ' ')
        val compact = WHITESPACE_RE.replace(replaced, " ").trim()
        return compact.ifBlank { null }
    }
}
