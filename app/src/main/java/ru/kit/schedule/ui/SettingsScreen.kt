package ru.kit.schedule.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ru.kit.schedule.BuildConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: UiState,
    onSaveUrl: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenGroupPicker: () -> Unit,
    onSelectSubgroup: (Int?) -> Unit,
    onSetInterval: (Int) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onClearStorage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var urlText by rememberSaveable { mutableStateOf(state.settings.url) }
    LaunchedEffect(state.settings.url) { urlText = state.settings.url }

    val trimmedUrl = urlText.trim()
    val urlValid = trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")
    val dirty = trimmedUrl != state.settings.url

    val groups = state.stored.groups
    val activeGroup = state.settings.group?.takeIf { groups.contains(it) }
    val subgroups = remember(state.stored, activeGroup) {
        if (activeGroup == null) {
            emptyList()
        } else {
            state.stored.lessons.asSequence()
                .filter { it.group == activeGroup }
                .mapNotNull { it.subgroup }
                .distinct()
                .sorted()
                .toList()
        }
    }
    val groupLessonCount = remember(state.stored, activeGroup) {
        state.stored.lessons.count { it.group == activeGroup }
    }
    val daysCount = remember(state.stored.lessons) {
        state.stored.lessons.map { it.date }.distinct().size
    }

    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Источник, группа и уведомления",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))

        SettingsCard(
            title = "Моя группа",
            subtitle = "Показываем занятия только для выбранной группы",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        activeGroup ?: "Не выбрана",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (activeGroup == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            activeGroup != null -> "$groupLessonCount " +
                                plural(groupLessonCount, "занятие", "занятия", "занятий")
                            groups.isEmpty() -> "Сначала загрузите расписание"
                            else -> "Выберите группу из списка"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = if (groups.isEmpty()) onRefresh else onOpenGroupPicker,
                    enabled = !state.refreshing,
                ) {
                    Text(if (groups.isEmpty()) "Загрузить" else if (activeGroup == null) "Выбрать" else "Изменить")
                }
            }

            if (subgroups.size >= 2) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Подгруппа",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.settings.subgroup == null,
                        onClick = { onSelectSubgroup(null) },
                        label = { Text("Все") },
                    )
                    subgroups.forEach { subgroup ->
                        FilterChip(
                            selected = state.settings.subgroup == subgroup,
                            onClick = { onSelectSubgroup(subgroup) },
                            label = { Text("$subgroup п/г") },
                        )
                    }
                }
            }
        }

        SettingsCard(
            title = "Источник данных",
            subtitle = "Прямая ссылка на XLSX или публичная ссылка Яндекс.Диска",
        ) {
            OutlinedTextField(
                value = urlText,
                onValueChange = { urlText = it },
                label = { Text("Ссылка на файл") },
                placeholder = { Text("https://disk.yandex.ru/i/…") },
                isError = urlText.isNotBlank() && !urlValid,
                supportingText = {
                    Text(
                        if (urlText.isNotBlank() && !urlValid) {
                            "Ссылка должна начинаться с http:// или https://"
                        } else {
                            "Файл скачивается и разбирается на устройстве"
                        },
                    )
                },
                minLines = 1,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onSaveUrl(trimmedUrl) },
                    enabled = urlValid && !state.refreshing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (dirty) "Сохранить и обновить" else "Обновить сейчас")
                    }
                }
                if (dirty) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { urlText = state.settings.url }) {
                        Text("Сбросить")
                    }
                }
            }
            if (state.settings.url != trimmedUrl && urlValid) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "При смене ссылки сохранённый архив начнётся заново.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SettingsCard(
            title = "Обновления",
            subtitle = "Проверка изменений и уведомления",
        ) {
            Text(
                "Интервал обновления",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            val presets = remember(state.settings.intervalMinutes) {
                (listOf(15, 30, 60, 120, 240) + state.settings.intervalMinutes).distinct().sorted()
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { minutes ->
                    FilterChip(
                        selected = state.settings.intervalMinutes == minutes,
                        onClick = { onSetInterval(minutes) },
                        label = { Text(intervalLabel(minutes)) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Android разрешает фоновую проверку не чаще, чем раз в 15 минут. " +
                    "Пока приложение открыто, обновление идёт с выбранным интервалом.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Уведомления", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Новые, изменённые и отменённые занятия",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.settings.notificationsEnabled,
                    onCheckedChange = onToggleNotifications,
                )
            }

            NotificationBlockedNotice(
                visible = state.settings.notificationsEnabled,
                context = context,
            )
        }

        SettingsCard(
            title = "Хранилище",
            subtitle = "Архив занятий на этом устройстве",
        ) {
            Row {
                Metric(
                    value = state.stored.lessons.size.toString(),
                    label = "занятий",
                    modifier = Modifier.weight(1f),
                )
                Metric(
                    value = daysCount.toString(),
                    label = "дней",
                    modifier = Modifier.weight(1f),
                )
                Metric(
                    value = groups.size.toString(),
                    label = "групп",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Последнее обновление: ${formatUpdatedAt(state.stored.fetchedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { confirmClear = true },
                enabled = state.stored.lessons.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Очистить сохранённые данные")
            }
        }

        SettingsCard(title = "О приложении") {
            Text(
                "Версия ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Парсинг XLSX выполняется на устройстве. Наружу уходит только запрос " +
                    "за самим файлом по вашей ссылке — без аналитики и аккаунтов.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Поддерживаются подгруппы «1пг/2пг», переносы, ссылки, " +
                    "несколько преподавателей и объединённые ячейки времени.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Сделано на Kotlin + Jetpack Compose",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Удалить сохранённые данные?") },
            text = {
                Text(
                    "Будут удалены все занятия (${state.stored.lessons.size}) и выбранная дата. " +
                        "При следующем обновлении расписание загрузится снова.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearStorage()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NotificationBlockedNotice(visible: Boolean, context: Context) {
    if (!visible) return

    var systemEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionMissing = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

    if (systemEnabled && !permissionMissing) return

    Spacer(Modifier.height(10.dp))
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Уведомления заблокированы в системе",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { openNotificationSettings(context) }) {
                Text("Открыть")
            }
        }
    }
}

private fun intervalLabel(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60} ч"
    else -> "$minutes мин"
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(
                    AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ),
            )
        }
    }
}
