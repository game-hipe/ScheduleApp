package ru.kit.schedule

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.kit.schedule.data.AppGraph
import ru.kit.schedule.notify.ScheduleNotifier
import ru.kit.schedule.work.BackgroundScheduler

class ScheduleApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        ScheduleNotifier.createChannel(this)

        val graph = AppGraph.get(this)
        appScope.launch {
            runCatching {
                val settings = graph.settings.settings.first()
                BackgroundScheduler.ensureScheduled(this@ScheduleApplication, settings.intervalMinutes)
            }
        }
    }
}
