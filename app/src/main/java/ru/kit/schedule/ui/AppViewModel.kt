package ru.kit.schedule.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.kit.schedule.data.AppGraph
import ru.kit.schedule.data.RefreshResult
import ru.kit.schedule.data.Settings
import ru.kit.schedule.data.model.Lesson
import ru.kit.schedule.data.model.StoredSchedule
import ru.kit.schedule.work.BackgroundScheduler
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import javax.net.ssl.SSLException

data class UiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val stored: StoredSchedule = StoredSchedule(),
    val settings: Settings = Settings(),
    val selectedDate: String? = null,
    val error: String? = null,
    val snackbar: String? = null,
    val requestGroupPicker: Boolean = false,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val graph = AppGraph.get(application)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var autoRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = graph.settings.settings.first()
            val stored = graph.repository.load()
            val activeGroup = settings.group?.takeIf { stored.groups.contains(it) }
            _state.value = UiState(
                loading = false,
                stored = stored,
                settings = settings.copy(group = activeGroup),
                selectedDate = defaultDate(stored, activeGroup, settings.subgroup),
                requestGroupPicker = activeGroup == null && stored.groups.isNotEmpty(),
            )
            if (stored.lessons.isEmpty()) refresh(silent = true)
        }

        viewModelScope.launch {
            graph.settings.settings.collect { updated ->
                _state.update { current ->
                    val filtersChanged = current.settings.group != updated.group ||
                        current.settings.subgroup != updated.subgroup
                    val date = when {
                        filtersChanged -> defaultDate(current.stored, updated.group, updated.subgroup)
                        current.selectedDate != null &&
                            hasLessons(current.stored, updated.group, updated.subgroup, current.selectedDate) ->
                            current.selectedDate
                        else -> defaultDate(current.stored, updated.group, updated.subgroup)
                    }
                    current.copy(settings = updated, selectedDate = date)
                }
            }
        }
    }

    fun refresh(silent: Boolean = false) {
        val current = _state.value
        if (current.refreshing) return
        val url = current.settings.url.trim()
        if (url.isEmpty()) {
            _state.update { it.copy(error = "Укажите ссылку на XLSX-файл в настройках") }
            return
        }
        viewModelScope.launch { doRefresh(url, silent) }
    }

    fun saveUrlAndRefresh(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty() || _state.value.refreshing) return
        viewModelScope.launch {
            graph.settings.setUrl(url)
            _state.update { it.copy(settings = it.settings.copy(url = url)) }
            doRefresh(url, silent = false)
        }
    }

    private suspend fun doRefresh(url: String, silent: Boolean) {
        _state.update { it.copy(refreshing = true, error = null) }
        try {
            val settings = _state.value.settings
            val result = graph.repository.refresh(url, settings.group, settings.subgroup)

            val before = _state.value
            val groupStillExists = before.settings.group == null ||
                result.stored.groups.contains(before.settings.group)
            val group = if (groupStillExists) before.settings.group else null
            val subgroup = if (groupStillExists) before.settings.subgroup else null

            if (!groupStillExists) {
                graph.settings.setGroup(null)
                graph.settings.setSubgroup(null)
            }

            val date = when {
                before.selectedDate != null && hasLessons(result.stored, group, subgroup, before.selectedDate) ->
                    before.selectedDate
                else -> defaultDate(result.stored, group, subgroup)
            }

            _state.update { current ->
                current.copy(
                    refreshing = false,
                    stored = result.stored,
                    settings = current.settings.copy(group = group, subgroup = subgroup),
                    selectedDate = date,
                    requestGroupPicker = current.requestGroupPicker ||
                        (group == null && result.stored.groups.isNotEmpty()),
                    error = null,
                    snackbar = when {
                        !silent -> refreshMessage(result)
                        result.diff.total > 0 -> "Расписание обновилось: ${result.diff.total} измен."
                        else -> current.snackbar
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    refreshing = false,
                    error = e.friendlyMessage(),
                )
            }
        }
    }

    fun selectGroup(group: String) {
        val current = _state.value
        val date = defaultDate(current.stored, group, null)
        _state.update {
            it.copy(
                settings = it.settings.copy(group = group, subgroup = null),
                selectedDate = date,
                requestGroupPicker = false,
            )
        }
        viewModelScope.launch {
            graph.settings.setGroup(group)
            graph.settings.setSubgroup(null)
        }
    }

    fun selectSubgroup(subgroup: Int?) {
        val current = _state.value
        val date = when {
            current.selectedDate != null && hasLessons(current.stored, current.settings.group, subgroup, current.selectedDate) ->
                current.selectedDate
            else -> defaultDate(current.stored, current.settings.group, subgroup)
        }
        _state.update {
            it.copy(
                settings = it.settings.copy(subgroup = subgroup),
                selectedDate = date,
            )
        }
        viewModelScope.launch { graph.settings.setSubgroup(subgroup) }
    }

    fun selectDate(date: String) {
        _state.update { it.copy(selectedDate = date) }
    }

    fun setInterval(minutes: Int) {
        val clamped = minutes.coerceIn(15, 720)
        _state.update { it.copy(settings = it.settings.copy(intervalMinutes = clamped)) }
        viewModelScope.launch {
            graph.settings.setInterval(clamped)
            BackgroundScheduler.reschedule(getApplication<Application>(), clamped)
        }
    }

    fun setNotifications(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(notificationsEnabled = enabled)) }
        viewModelScope.launch { graph.settings.setNotifications(enabled) }
    }

    fun clearStorage() {
        viewModelScope.launch {
            graph.repository.clear()
            _state.update {
                it.copy(
                    stored = StoredSchedule(),
                    selectedDate = null,
                    error = null,
                    snackbar = "Сохранённые данные удалены",
                    requestGroupPicker = false,
                )
            }
        }
    }

    fun consumeSnackbar() {
        _state.update { it.copy(snackbar = null) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun consumeGroupPickerRequest() {
        _state.update { it.copy(requestGroupPicker = false) }
    }

    fun startAutoRefresh() {
        if (autoRefreshJob?.isActive == true) return
        autoRefreshJob = viewModelScope.launch {
            refreshIfStale()
            graph.settings.settings
                .map { it.intervalMinutes }
                .distinctUntilChanged()
                .collectLatest { minutes ->
                    while (isActive) {
                        delay(minutes.coerceAtLeast(1) * 60_000L)
                        refresh(silent = true)
                    }
                }
        }
    }

    fun stopAutoRefresh() {
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }

    private suspend fun refreshIfStale() {
        val current = _state.value
        if (current.loading || current.refreshing || current.settings.url.isBlank()) return
        val age = System.currentTimeMillis() - current.stored.fetchedAt
        val intervalMs = current.settings.intervalMinutes * 60_000L
        if (current.stored.fetchedAt == 0L) {
            if (current.stored.lessons.isEmpty()) refresh(silent = true)
        } else if (age >= intervalMs) {
            refresh(silent = true)
        }
    }

    private fun refreshMessage(result: RefreshResult): String {
        if (result.firstImport) {
            return "Загружено ${result.parsedCount} ${plural(result.parsedCount, "занятие", "занятия", "занятий")}"
        }
        if (result.diff.isEmpty) return "Обновлено — изменений нет"
        return buildList {
            if (result.diff.added.isNotEmpty()) add("новых: ${result.diff.added.size}")
            if (result.diff.changed.isNotEmpty()) add("изменено: ${result.diff.changed.size}")
            if (result.diff.removed.isNotEmpty()) add("отменено: ${result.diff.removed.size}")
        }.joinToString(" · ")
            .replaceFirstChar { it.titlecase() }
    }

    private fun defaultDate(stored: StoredSchedule, group: String?, subgroup: Int?): String? {
        val dates = filteredLessons(stored, group, subgroup)
            .asSequence()
            .map { it.date }
            .distinct()
            .sorted()
            .toList()
        if (dates.isEmpty()) return null
        val today = LocalDate.now().toString()
        return dates.firstOrNull { it >= today } ?: dates.last()
    }

    private fun hasLessons(stored: StoredSchedule, group: String?, subgroup: Int?, date: String): Boolean =
        filteredLessons(stored, group, subgroup).any { it.date == date }

    private fun filteredLessons(stored: StoredSchedule, group: String?, subgroup: Int?): List<Lesson> =
        stored.lessons.filter { lesson ->
            (group == null || lesson.group == group) &&
                (subgroup == null || lesson.subgroup == null || lesson.subgroup == subgroup)
        }

    private fun Throwable.friendlyMessage(): String = when (this) {
        is UnknownHostException -> "Нет подключения к интернету"
        is SocketTimeoutException -> "Сервер не ответил вовремя"
        is ConnectException -> "Не удалось подключиться к серверу"
        is SSLException -> "Ошибка защищённого соединения"
        is IOException -> message?.takeIf { it.isNotBlank() } ?: "Ошибка сети"
        else -> message?.takeIf { it.isNotBlank() } ?: "Неизвестная ошибка"
    }
}
