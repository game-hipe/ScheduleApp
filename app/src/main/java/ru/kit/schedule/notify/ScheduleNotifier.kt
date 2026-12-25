package ru.kit.schedule.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.kit.schedule.MainActivity
import ru.kit.schedule.R
import ru.kit.schedule.data.model.ScheduleDiff
import ru.kit.schedule.data.model.parseTimeRange
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ScheduleNotifier(private val context: Context) {

    fun notify(diff: ScheduleDiff, group: String?) {
        if (diff.isEmpty) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        createChannel(context)

        val title = when {
            diff.added.isNotEmpty() && diff.changed.isEmpty() && diff.removed.isEmpty() ->
                "Новые занятия: ${diff.added.size}"
            diff.added.isEmpty() && diff.changed.isNotEmpty() ->
                "Изменения в расписании: ${diff.changed.size}"
            else -> "Расписание обновлено"
        }

        val lines = buildList {
            diff.added.take(3).forEach { lesson ->
                val time = parseTimeRange(lesson.time)?.start
                add("Новое · ${shortDate(lesson.date)}${time?.let { ", $it" }.orEmpty()} — ${lesson.discipline.orEmpty()}")
            }
            diff.changed.take(3).forEach { change ->
                val time = parseTimeRange(change.after.time)?.start
                add(
                    "Изменено · ${shortDate(change.after.date)}${time?.let { ", $it" }.orEmpty()} — " +
                        "${change.after.discipline.orEmpty()} (${change.fields.joinToString(", ")})",
                )
            }
            diff.removed.take(2).forEach { lesson ->
                add("Отменено · ${shortDate(lesson.date)} — ${lesson.discipline.orEmpty()}")
            }
            val shown = minOf(3, diff.added.size) + minOf(3, diff.changed.size) + minOf(2, diff.removed.size)
            if (diff.total > shown) add("И ещё ${diff.total - shown}")
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF4F46E5.toInt())
            .setContentTitle(title)
            .setContentText(lines.firstOrNull().orEmpty())
            .setSubText(group?.let { "Группа $it" } ?: "Расписание")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun shortDate(isoDate: String): String =
        runCatching { LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("dd.MM")) }
            .getOrDefault(isoDate)

    companion object {
        const val CHANNEL_ID = "schedule_updates"
        private const val NOTIFICATION_ID = 1001

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Обновления расписания",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Новые, изменённые и отменённые занятия"
                enableLights(true)
            }
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }
}
