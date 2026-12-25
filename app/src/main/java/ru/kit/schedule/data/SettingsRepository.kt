package ru.kit.schedule.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Ссылка из примера — приложение сразу готово к работе. */
const val DEFAULT_URL = "https://disk.360.yandex.ru/i/bfF89K1c0tsG3g"

data class Settings(
    val url: String = DEFAULT_URL,
    val group: String? = null,
    val subgroup: Int? = null,
    val intervalMinutes: Int = 30,
    val notificationsEnabled: Boolean = false,
)

private val Context.appSettingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val url = stringPreferencesKey("url")
        val group = stringPreferencesKey("group")
        val subgroup = intPreferencesKey("subgroup")
        val interval = intPreferencesKey("interval")
        val notifications = booleanPreferencesKey("notifications")
    }

    val settings: Flow<Settings> = context.appSettingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            Settings(
                url = preferences[Keys.url] ?: DEFAULT_URL,
                group = preferences[Keys.group]?.takeIf { it.isNotBlank() },
                subgroup = preferences[Keys.subgroup]?.takeIf { it > 0 },
                intervalMinutes = (preferences[Keys.interval] ?: 30).coerceIn(15, 720),
                notificationsEnabled = preferences[Keys.notifications] ?: false,
            )
        }

    suspend fun setUrl(url: String) {
        context.appSettingsDataStore.edit { it[Keys.url] = url.trim() }
    }

    suspend fun setGroup(group: String?) {
        context.appSettingsDataStore.edit { preferences ->
            if (group.isNullOrBlank()) preferences.remove(Keys.group) else preferences[Keys.group] = group.trim()
        }
    }

    suspend fun setSubgroup(subgroup: Int?) {
        context.appSettingsDataStore.edit { preferences ->
            if (subgroup == null) preferences.remove(Keys.subgroup) else preferences[Keys.subgroup] = subgroup
        }
    }

    suspend fun setInterval(minutes: Int) {
        context.appSettingsDataStore.edit { it[Keys.interval] = minutes.coerceIn(15, 720) }
    }

    suspend fun setNotifications(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.notifications] = enabled }
    }
}
