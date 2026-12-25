package ru.kit.schedule.data

import android.content.Context
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.kit.schedule.data.model.StoredSchedule
import java.io.File

/**
 * Простое и предсказуемое хранилище: один JSON-файл во внутренней памяти
 * приложения. Никаких сетевых запросов и внешних БД.
 */
class ScheduleStorage(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val file: File get() = File(context.filesDir, "schedule.json")
    private val tmpFile: File get() = File(context.filesDir, "schedule.json.tmp")

    fun read(): StoredSchedule {
        if (!file.exists()) return StoredSchedule()
        return runCatching {
            json.decodeFromString<StoredSchedule>(file.readText(Charsets.UTF_8))
        }.getOrElse { StoredSchedule() }
    }

    fun write(data: StoredSchedule) {
        tmpFile.writeText(json.encodeToString(data), Charsets.UTF_8)
        if (!tmpFile.renameTo(file)) {
            file.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    fun clear() {
        file.delete()
        tmpFile.delete()
    }

    fun sizeBytes(): Long = if (file.exists()) file.length() else 0L
}
