package ru.kit.schedule.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FetchException(message: String) : Exception(message)

/**
 * Скачивает XLSX по прямой ссылке или по публичной ссылке Яндекс.Диска.
 * Для Я.Диска сначала запрашивается временный href через официальный API.
 */
class ScheduleFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun download(rawUrl: String): ByteArray = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw FetchException("Ссылка должна начинаться с http:// или https://")
        }

        val directUrl = if (isYandexPublicLink(url)) resolveYandexDisk(url) else url
        val request = try {
            Request.Builder()
                .url(directUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build()
        } catch (e: Exception) {
            throw FetchException("Некорректная ссылка на файл")
        }

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw FetchException(httpError(response.code))
            val body = response.body ?: throw FetchException("Сервер вернул пустой ответ")

            val source = body.source()
            val buffer = Buffer()
            var total = 0L
            while (true) {
                val read = source.read(buffer, 16 * 1024)
                if (read == -1L) break
                total += read
                if (total > MAX_BYTES) {
                    throw FetchException("Файл больше 20 МБ — это не похоже на расписание")
                }
            }
            val bytes = buffer.readByteArray()
            if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
                throw FetchException("По ссылке не XLSX-файл. Проверьте ссылку.")
            }
            bytes
        }
    }

    private fun isYandexPublicLink(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host in setOf(
            "disk.yandex.ru",
            "disk.yandex.com",
            "disk.yandex.kz",
            "disk.yandex.by",
            "disk.yandex.uz",
            "disk.360.yandex.ru",
            "yadi.sk",
        )
    }

    private fun resolveYandexDisk(publicUrl: String): String {
        val apiUrl = "https://cloud-api.yandex.net/v1/disk/public/resources/download"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("public_key", publicUrl)
            .build()
        val request = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw FetchException(
                    when (response.code) {
                        404 -> "Файл не найден. Проверьте публичную ссылку"
                        else -> httpError(response.code)
                    },
                )
            }
            val payload = response.body?.string().orEmpty()
            val href = runCatching { JSONObject(payload).optString("href") }.getOrNull()
            if (href.isNullOrBlank()) {
                throw FetchException("Яндекс.Диск не вернул ссылку на файл")
            }
            return href
        }
    }

    private fun httpError(code: Int): String = when (code) {
        401, 403 -> "Доступ к файлу закрыт (HTTP $code)"
        404 -> "Файл не найден (HTTP 404)"
        429 -> "Слишком много запросов. Попробуйте позже"
        in 500..599 -> "Сервер временно недоступен (HTTP $code)"
        else -> "Ошибка загрузки (HTTP $code)"
    }

    private companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) ScheduleApp/1.0"
    }
}
