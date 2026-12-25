package ru.kit.schedule.data

import android.content.Context
import ru.kit.schedule.notify.ScheduleNotifier

/**
 * Ручной DI-контейнер без Hilt: для приложения такого размера это проще
 * и быстрее собирается.
 */
class AppGraph private constructor(context: Context) {

    val settings = SettingsRepository(context)
    private val storage = ScheduleStorage(context)
    private val fetcher = ScheduleFetcher()

    val repository = ScheduleRepository(storage, fetcher)
    val notifier = ScheduleNotifier(context)

    companion object {
        @Volatile
        private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) {
                instance ?: AppGraph(context.applicationContext).also { instance = it }
            }
    }
}
