package ru.kit.schedule.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.kit.schedule.data.AppGraph

/**
 * Фоновая синхронизация. Уведомление отправляется только если группа
 * уже выбрана — иначе не понятно, чьи изменения показывать.
 */
class RefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val graph = AppGraph.get(applicationContext)
        val settings = graph.settings.settings.first()
        if (settings.url.isBlank()) return Result.success()

        return try {
            val result = graph.repository.refresh(settings.url, settings.group, settings.subgroup)
            if (settings.notificationsEnabled && !result.firstImport && settings.group != null) {
                graph.notifier.notify(result.diff, settings.group)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось обновить расписание: ${e.message}")
            // Следующая попытка — через интервал. Периодическую работу
            // не «ломаем», чтобы она не остановилась навсегда.
            Result.success()
        }
    }

    private companion object {
        const val TAG = "RefreshWorker"
    }
}
