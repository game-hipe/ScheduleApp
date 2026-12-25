package ru.kit.schedule.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.kit.schedule.data.model.DiffEngine
import ru.kit.schedule.data.model.Lesson
import ru.kit.schedule.data.model.parseTimeRange
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: UiState,
    onRefresh: () -> Unit,
    onSelectDate: (String) -> Unit,
    onOpenGroupPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSubgroup: (Int?) -> Unit,
    onEnableNotifications: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stored = state.stored
    val groups = stored.groups
    val group = state.settings.group?.takeIf { groups.contains(it) }
    val subgroup = state.settings.subgroup

    val filtered = remember(stored, group, subgroup) {
        if (group == null) {
            emptyList()
        } else {
            stored.lessons.filter { lesson ->
                lesson.group == group &&
                    (subgroup == null || lesson.subgroup == null || lesson.subgroup == subgroup)
            }
        }
    }
    val dates = remember(filtered) { filtered.map { it.date }.distinct().sorted() }
    val subgroups = remember(stored, group) {
        if (group == null) {
            emptyList()
        } else {
            stored.lessons.asSequence()
                .filter { it.group == group }
                .mapNotNull { it.subgroup }
                .distinct()
                .sorted()
                .toList()
        }
    }
    val selectedDate = state.selectedDate?.takeIf { it in dates }
        ?: dates.firstOrNull { it >= LocalDate.now().toString() }
        ?: dates.lastOrNull()
    val dayLessons = remember(filtered, selectedDate) {
        if (selectedDate == null) emptyList()
        else filtered.filter { it.date == selectedDate }.sortedWith(DiffEngine.lessonComparator)
    }
    val counts = remember(filtered, dates) {
        dates.associateWith { date -> filtered.count { it.date == date } }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScheduleHeader(
            group = group,
            fetchedAt = stored.fetchedAt,
            intervalMinutes = state.settings.intervalMinutes,
            refreshing = state.refreshing,
            onRefresh = onRefresh,
            onGroupClick = {
                if (groups.isEmpty()) onOpenSettings() else onOpenGroupPicker()
            },
        )

        state.error?.let { message ->
            ErrorBanner(message = message, onDismiss = onDismissError)
        }

        Column(Modifier.weight(1f)) {
            when {
                state.loading ||
                    (state.refreshing && stored.lessons.isEmpty() && state.error == null) -> {
                    LoadingView()
                }

                group == null -> {
                    if (groups.isEmpty()) {
                        EmptyState(
                            title = "Расписание в вашем телефоне",
                            message = "Проверьте ссылку на XLSX-файл и нажмите «Обновить». " +
                                "Файл скачается и разберётся прямо на устройстве — без серверов и аккаунтов.",
                            primaryLabel = "Обновить",
                            onPrimary = onRefresh,
                            secondaryLabel = "Настройки",
                            onSecondary = onOpenSettings,
                            busy = state.refreshing,
                        )
                    } else {
                        EmptyState(
                            title = "Какая у вас группа?",
                            message = "В расписании ${groups.size} ${plural(groups.size, "группа", "группы", "групп")}. " +
                                "Выберите свою — покажем только её занятия.",
                            primaryLabel = "Выбрать группу",
                            onPrimary = onOpenGroupPicker,
                            secondaryLabel = "Обновить",
                            onSecondary = onRefresh,
                            busy = state.refreshing,
                        )
                    }
                }

                dates.isEmpty() -> {
                    val hasSubgroupChoice = subgroup != null && subgroups.isNotEmpty()
                    EmptyState(
                        title = if (hasSubgroupChoice) {
                            "Нет занятий для $subgroup п/г"
                        } else {
                            "Для этой группы занятий нет"
                        },
                        message = if (hasSubgroupChoice) {
                            "В файле нет пар для выбранной подгруппы. Можно посмотреть всё расписание группы."
                        } else {
                            "В загруженном файле нет пар для группы $group. " +
                                "Попробуйте обновить данные или выбрать другую группу."
                        },
                        primaryLabel = if (hasSubgroupChoice) "Показать все подгруппы" else "Обновить",
                        onPrimary = if (hasSubgroupChoice) {
                            { onSelectSubgroup(null) }
                        } else {
                            onRefresh
                        },
                        secondaryLabel = if (hasSubgroupChoice) "Обновить" else "Сменить группу",
                        onSecondary = if (hasSubgroupChoice) onRefresh else onOpenGroupPicker,
                        busy = state.refreshing && !hasSubgroupChoice,
                    )
                }

                selectedDate != null -> {
                    ScheduleContent(
                        dates = dates,
                        selectedDate = selectedDate,
                        subgroups = subgroups,
                        selectedSubgroup = subgroup,
                        dayLessons = dayLessons,
                        counts = counts,
                        refreshing = state.refreshing,
                        notificationsEnabled = state.settings.notificationsEnabled,
                        onRefresh = onRefresh,
                        onSelectDate = onSelectDate,
                        onSelectSubgroup = onSelectSubgroup,
                        onEnableNotifications = onEnableNotifications,
                    )
                }

                else -> LoadingView()
            }
        }
    }
}

@Composable
private fun ScheduleHeader(
    group: String?,
    fetchedAt: Long,
    intervalMinutes: Int,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onGroupClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "РАСПИСАНИЕ",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onRefresh,
                enabled = !refreshing,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Обновить",
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onGroupClick)
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = group ?: "Выберите группу",
                style = MaterialTheme.typography.headlineSmall,
                color = if (group == null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = "Сменить группу",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = buildString {
                append(if (fetchedAt > 0L) "Обновлено ${formatUpdatedAt(fetchedAt)}" else "Данные ещё не загружены")
                append(" · интервал $intervalMinutes мин")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Не удалось обновить", style = MaterialTheme.typography.titleSmall)
                Text(message, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Скрыть", modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun LoadingView() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                "Загружаем расписание…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleContent(
    dates: List<String>,
    selectedDate: String,
    subgroups: List<Int>,
    selectedSubgroup: Int?,
    dayLessons: List<Lesson>,
    counts: Map<String, Int>,
    refreshing: Boolean,
    notificationsEnabled: Boolean,
    onRefresh: () -> Unit,
    onSelectDate: (String) -> Unit,
    onSelectSubgroup: (Int?) -> Unit,
    onEnableNotifications: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        DaySelector(
            dates = dates,
            selectedDate = selectedDate,
            counts = counts,
            onSelectDate = onSelectDate,
        )

        if (subgroups.size >= 2) {
            SubgroupRow(
                subgroups = subgroups,
                selectedSubgroup = selectedSubgroup,
                onSelectSubgroup = onSelectSubgroup,
            )
        }

        DateHeader(selectedDate = selectedDate, lessonCount = dayLessons.size)

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (dayLessons.isNotEmpty() && !notificationsEnabled) {
                    item {
                        NotificationsNudge(onEnable = onEnableNotifications)
                    }
                }
                if (dayLessons.isEmpty()) {
                    item { EmptyDayCard(refreshing = refreshing, onRefresh = onRefresh) }
                } else {
                    items(dayLessons) { lesson ->
                        LessonCard(lesson)
                    }
                }
            }
        }
    }
}

@Composable
private fun DaySelector(
    dates: List<String>,
    selectedDate: String,
    counts: Map<String, Int>,
    onSelectDate: (String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(dates, key = { it }) { date ->
            DayChip(
                date = date,
                selected = date == selectedDate,
                lessonCount = counts[date] ?: 0,
                onClick = { onSelectDate(date) },
            )
        }
    }
}

@Composable
private fun DayChip(
    date: String,
    selected: Boolean,
    lessonCount: Int,
    onClick: () -> Unit,
) {
    val local = date.toLocalDateOrNull() ?: return
    val today = local == LocalDate.now()
    val colors = MaterialTheme.colorScheme
    val contentColor = when {
        selected -> colors.onPrimary
        today -> colors.primary
        else -> colors.onSurface
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.primary else colors.surface,
        contentColor = contentColor,
        border = BorderStroke(
            1.dp,
            when {
                selected -> colors.primary
                today -> colors.primary.copy(alpha = 0.55f)
                else -> colors.outline.copy(alpha = 0.35f)
            },
        ),
        modifier = Modifier.width(62.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                local.weekdayShortRu(),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.75f),
            )
            Text(
                local.dayOfMonth.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            Text(
                local.monthShortRu(),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(
                        if (lessonCount > 0) {
                            if (selected) colors.onPrimary else colors.primary
                        } else {
                            Color.Transparent
                        },
                    ),
            )
        }
    }
}

@Composable
private fun SubgroupRow(
    subgroups: List<Int>,
    selectedSubgroup: Int?,
    onSelectSubgroup: (Int?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Подгруппа",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilterChip(
            selected = selectedSubgroup == null,
            onClick = { onSelectSubgroup(null) },
            label = { Text("Все") },
        )
        subgroups.forEach { subgroup ->
            FilterChip(
                selected = selectedSubgroup == subgroup,
                onClick = { onSelectSubgroup(subgroup) },
                label = { Text("$subgroup п/г") },
            )
        }
    }
}

@Composable
private fun DateHeader(selectedDate: String, lessonCount: Int) {
    val local = selectedDate.toLocalDateOrNull() ?: return
    val isToday = local == LocalDate.now()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    local.weekdayFullRu(),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isToday) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            "Сегодня",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Text(
                "${local.humanDateRu()} · $lessonCount ${plural(lessonCount, "занятие", "занятия", "занятий")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonCard(lesson: Lesson) {
    val accent = lessonAccent(lesson.type)
    val time = parseTimeRange(lesson.time)
    val colors = MaterialTheme.colorScheme

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.45f)))),
            )

            Column(
                modifier = Modifier
                    .width(78.dp)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                Text(
                    time?.start ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                time?.end?.let { end ->
                    Text(
                        "до $end",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (time == null && lesson.time != null) {
                    Text(
                        lesson.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
            ) {
                Text(
                    lesson.discipline ?: "Занятие",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                if (lesson.type != null || lesson.room != null || lesson.subgroup != null) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        lesson.type?.let { InfoChip(it, accent) }
                        lesson.room?.let { InfoChip("ауд. $it", colors.onSurfaceVariant) }
                        lesson.subgroup?.let { InfoChip("$it п/г", colors.secondary) }
                    }
                }

                lesson.teacher?.let { teacher ->
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            teacher,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                lesson.link?.takeIf { it.isNotBlank() }?.let { link ->
                    val uriHandler = LocalUriHandler.current
                    TextButton(
                        onClick = { runCatching { uriHandler.openUri(link) } },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 32.dp),
                    ) {
                        Text("Открыть ссылку ↗", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDayCard(refreshing: Boolean, onRefresh: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text("На этот день занятий нет", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Самое время выдохнуть. Или проверьте обновления.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onRefresh, enabled = !refreshing) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Обновить")
            }
        }
    }
}
