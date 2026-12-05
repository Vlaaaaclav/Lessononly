package ru.lessonwidget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val LEGACY_PREFERENCES = "lessonwidget"
private val SETTINGS_KEYS = setOf(
    "daily_schedule_retention_days",
    "widget_theme",
    "widget_text_scale",
    "widget_show_later",
    "widget_later_count",
    "widget_hide_future_countdown",
    "reminders_enabled",
    "reminder_minutes",
    "lesson_reminder_minutes",
    "event_reminder_minutes",
    "reminder_sound",
    "reminder_vibration",
    "dark_mode",
    "theme_mode",
    "ui_accent",
    "compact_mode",
    "animations",
    "navigation_style",
    "update_auto_check",
    "update_last_check",
    "update_available_version",
    "update_dismissed_version",
)
private val INTEGER_SETTING_KEYS = setOf(
    "daily_schedule_retention_days",
    "widget_theme",
    "widget_text_scale",
    "widget_later_count",
    "reminder_minutes",
    "lesson_reminder_minutes",
    "event_reminder_minutes",
    "ui_accent",
    "theme_mode",
    "navigation_style",
)
private val BOOLEAN_SETTING_KEYS = setOf(
    "widget_show_later",
    "widget_hide_future_countdown",
    "reminders_enabled",
    "reminder_sound",
    "reminder_vibration",
    "dark_mode",
    "compact_mode",
    "animations",
    "update_auto_check",
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(
                context = context,
                sharedPreferencesName = LEGACY_PREFERENCES,
                keysToMigrate = SETTINGS_KEYS,
            ),
        )
    },
)

object AppSettings {
    @Volatile
    private var cachedSettings: Preferences? = null

    private fun settings(context: Context): Preferences {
        cachedSettings?.let { return it }
        return synchronized(this) {
            cachedSettings ?: runBlocking {
                withContext(Dispatchers.IO) {
                    context.applicationContext.settingsDataStore.data.first()
                }
            }.also { cachedSettings = it }
        }
    }

    private fun update(context: Context, action: suspend (MutablePreferences) -> Unit) = runBlocking {
        withContext(Dispatchers.IO) {
            cachedSettings = context.applicationContext.settingsDataStore.edit(action)
        }
    }

    fun int(context: Context, name: String, default: Int): Int =
        settings(context)[intPreferencesKey(name)] ?: default

    fun boolean(context: Context, name: String, default: Boolean): Boolean =
        settings(context)[booleanPreferencesKey(name)] ?: default

    fun string(context: Context, name: String, default: String): String =
        settings(context)[stringPreferencesKey(name)] ?: default

    fun put(context: Context, name: String, value: Int) =
        update(context) { it[intPreferencesKey(name)] = value }

    fun put(context: Context, name: String, value: Boolean) =
        update(context) { it[booleanPreferencesKey(name)] = value }

    fun put(context: Context, name: String, value: String) =
        update(context) { it[stringPreferencesKey(name)] = value }

    fun remove(context: Context, name: String) =
        update(context) { it.remove(stringPreferencesKey(name)) }

    fun putAll(context: Context, values: Map<String, Any>) = update(context) { preferences ->
        values.forEach { (name, value) ->
            when (value) {
                is Int -> preferences[intPreferencesKey(name)] = value
                is Boolean -> preferences[booleanPreferencesKey(name)] = value
                else -> throw IllegalArgumentException("Неподдерживаемый тип настройки: $name")
            }
        }
    }

    fun export(context: Context): JSONObject {
        val data = JSONObject()
        settings(context).asMap().forEach { (key, value) ->
            when (value) {
                is Int, is Boolean, is String, is Long, is Float, is Double -> data.put(key.name, value)
                else -> throw IllegalStateException("Неподдерживаемый тип настройки: ${key.name}")
            }
        }
        return data
    }

    fun validateImport(data: JSONObject) {
        data.keys().forEach { name ->
            val value = data.get(name)
            when {
                value === JSONObject.NULL -> Unit
                name in INTEGER_SETTING_KEYS -> {
                    val number = value as? Number
                        ?: throw IllegalArgumentException("Для настройки $name требуется целое число.")
                    val longValue = number.toLong()
                    require(number.toDouble() == longValue.toDouble() &&
                        longValue in Int.MIN_VALUE..Int.MAX_VALUE
                    ) { "Для настройки $name требуется целое число в допустимом диапазоне." }
                }
                name in BOOLEAN_SETTING_KEYS && value !is Boolean ->
                    throw IllegalArgumentException("Для настройки $name требуется логическое значение.")
                value is Boolean || value is Number || value is String -> Unit
                else -> throw IllegalArgumentException("Неверное значение настройки: $name")
            }
        }
    }

    fun import(context: Context, data: JSONObject) {
        validateImport(data)
        update(context) { preferences ->
            preferences.clear()
            data.keys().forEach { name ->
                when (val value = data.get(name)) {
                    JSONObject.NULL -> Unit
                    is Number -> if (name in INTEGER_SETTING_KEYS) {
                        preferences[intPreferencesKey(name)] = value.toInt()
                    } else {
                        when (value) {
                            is Int -> preferences[intPreferencesKey(name)] = value
                            is Long -> preferences[androidx.datastore.preferences.core.longPreferencesKey(name)] = value
                            else -> preferences[androidx.datastore.preferences.core.floatPreferencesKey(name)] =
                                value.toFloat()
                        }
                    }
                    is Boolean -> preferences[booleanPreferencesKey(name)] = value
                    is String -> preferences[stringPreferencesKey(name)] = value
                    else -> throw IllegalArgumentException("Неверное значение настройки: $name")
                }
            }
        }
    }
}
