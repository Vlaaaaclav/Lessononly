package ru.lessonwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Хранилище в SharedPreferences: текст расписания и список событий. */
object Store {
    private const val PREFS = "lessonwidget"
    private const val KEY_SCHEDULE = "schedule_text"
    private const val KEY_EVENTS = "events_json"
    private const val KEY_DAILY_SCHEDULES = "daily_schedules_json"
    private const val KEY_DAILY_SCHEDULE_RETENTION_DAYS = "daily_schedule_retention_days"
    private const val KEY_WIDGET_THEME = "widget_theme"
    private const val KEY_WIDGET_TEXT_SCALE = "widget_text_scale"
    private const val KEY_WIDGET_SHOW_LATER = "widget_show_later"
    private const val KEY_WIDGET_LATER_COUNT = "widget_later_count"
    private const val KEY_WIDGET_HIDE_FUTURE_COUNTDOWN = "widget_hide_future_countdown"
    private const val KEY_REMINDERS_ENABLED = "reminders_enabled"
    private const val KEY_REMINDER_MINUTES = "reminder_minutes"
    private const val KEY_LESSON_REMINDER_MINUTES = "lesson_reminder_minutes"
    private const val KEY_EVENT_REMINDER_MINUTES = "event_reminder_minutes"
    private const val KEY_REMINDER_SOUND = "reminder_sound"
    private const val KEY_REMINDER_VIBRATION = "reminder_vibration"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_UI_ACCENT = "ui_accent"
    private const val KEY_COMPACT_MODE = "compact_mode"
    private const val KEY_ANIMATIONS = "animations"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun scheduleText(context: Context): String =
        prefs(context).getString(KEY_SCHEDULE, null) ?: Schedule.DEFAULT_TEXT

    fun saveScheduleText(context: Context, text: String) {
        prefs(context).edit().putString(KEY_SCHEDULE, text).apply()
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    fun dailySchedules(context: Context): List<DailySchedule> {
        val preferences = prefs(context)
        val raw = preferences.getString(KEY_DAILY_SCHEDULES, null) ?: return emptyList()
        val schedules = try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                runCatching { dailyScheduleFromJson(array.getJSONObject(index)) }.getOrNull()
            }
        } catch (_: Exception) {
            return emptyList()
        }
        val retained = retainDailySchedules(schedules, LocalDate.now(), dailyScheduleRetentionDays(context))
        if (retained.size != schedules.size) {
            preferences.edit().putString(KEY_DAILY_SCHEDULES, dailySchedulesToJson(retained).toString()).apply()
        }
        return retained
    }

    fun dailyScheduleRetentionDays(context: Context): Int =
        prefs(context).getInt(KEY_DAILY_SCHEDULE_RETENTION_DAYS, 30).coerceIn(0, 90)

    fun saveDailyScheduleRetentionDays(context: Context, days: Int) {
        prefs(context).edit()
            .putInt(KEY_DAILY_SCHEDULE_RETENTION_DAYS, days.coerceIn(0, 90))
            .apply()
    }

    fun saveDailySchedule(context: Context, schedule: DailySchedule) {
        saveDailySchedules(context, dailySchedules(context).filterNot { it.date == schedule.date } + schedule)
    }

    fun deleteDailySchedule(context: Context, date: LocalDate) {
        saveDailySchedules(context, dailySchedules(context).filterNot { it.date == date })
    }

    private fun saveDailySchedules(context: Context, schedules: List<DailySchedule>) {
        prefs(context).edit()
            .putString(KEY_DAILY_SCHEDULES, dailySchedulesToJson(schedules).toString())
            .apply()
        ReminderScheduler.scheduleNext(context)
        requestWidgetRefresh(context)
    }

    private fun dailySchedulesToJson(schedules: List<DailySchedule>) = JSONArray().apply {
        schedules.sortedBy { it.date }.forEach { schedule ->
            put(JSONObject().apply {
                put("date", schedule.date.toString())
                put("slots", JSONArray().apply {
                    schedule.slots.forEach { slot ->
                        put(JSONObject().apply {
                            put("number", slot.number)
                            put("start", slot.start.toString())
                            put("end", slot.end.toString())
                            if (slot.subject != null) put("subject", slot.subject)
                        })
                    }
                })
            })
        }
    }

    private fun dailyScheduleFromJson(json: JSONObject): DailySchedule =
        DailySchedule(
            date = LocalDate.parse(json.getString("date")),
            slots = (0 until json.getJSONArray("slots").length()).map { index ->
                val slot = json.getJSONArray("slots").getJSONObject(index)
                DailySlot(
                    number = slot.getInt("number"),
                    start = LocalTime.parse(slot.getString("start")),
                    end = LocalTime.parse(slot.getString("end")),
                    subject = if (slot.has("subject")) slot.getString("subject") else null,
                )
            },
        )

    fun events(context: Context): List<CustomEvent> {
        val raw = prefs(context).getString(KEY_EVENTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                runCatching { fromJson(array.getJSONObject(i)) }.getOrNull()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveEvents(context: Context, events: List<CustomEvent>) {
        val array = JSONArray()
        events.forEach { array.put(toJson(it)) }
        prefs(context).edit().putString(KEY_EVENTS, array.toString()).apply()
        ReminderScheduler.scheduleNext(context)
        requestWidgetRefresh(context)
    }

    /** Текущее расписание с событиями. Если сохранённый текст вдруг не разбирается — берётся исходное. */
    fun scheduleWeek(context: Context): Map<DayOfWeek, List<Lesson>> {
        var week = ScheduleParser.parse(scheduleText(context)).week
        if (week.isEmpty()) week = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        return week
    }

    fun planner(context: Context): Planner =
        Planner(scheduleWeek(context), events(context), dailySchedules(context))

    private fun toJson(e: CustomEvent) = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("start", e.start.toString())
        put("end", e.end.toString())
        if (e.date != null) put("date", e.date.toString())
        if (e.weekday != null) put("weekday", e.weekday.name)
    }

    private fun fromJson(o: JSONObject) = CustomEvent(
        id = o.getString("id"),
        title = o.getString("title"),
        start = LocalTime.parse(o.getString("start")),
        end = LocalTime.parse(o.getString("end")),
        date = if (o.has("date")) LocalDate.parse(o.getString("date")) else null,
        weekday = if (o.has("weekday")) DayOfWeek.valueOf(o.getString("weekday")) else null,
    )

    fun widgetStyle(context: Context): WidgetStyle {
        val preferences = prefs(context)
        val palette = WidgetStyle.palettes.getOrElse(
            preferences.getInt(KEY_WIDGET_THEME, 0),
        ) { WidgetStyle.palettes.first() }
        return palette.copy(
            textScale = preferences.getInt(KEY_WIDGET_TEXT_SCALE, 100) / 100f,
            showLater = preferences.getBoolean(KEY_WIDGET_SHOW_LATER, true),
            laterCount = preferences.getInt(KEY_WIDGET_LATER_COUNT, 2).coerceIn(1, 2),
            hideCountdownWhenNotToday = preferences.getBoolean(KEY_WIDGET_HIDE_FUTURE_COUNTDOWN, false),
        )
    }

    fun saveWidgetStyle(context: Context, style: WidgetStyle) {
        val preferences = prefs(context)
        val paletteIndex = WidgetStyle.palettes.indexOfFirst {
            it.backgroundStart == style.backgroundStart && it.backgroundEnd == style.backgroundEnd
        }.coerceAtLeast(0)
        preferences.edit()
            .putInt(KEY_WIDGET_THEME, paletteIndex)
            .putInt(KEY_WIDGET_TEXT_SCALE, (style.textScale * 100).toInt().coerceIn(80, 140))
            .putBoolean(KEY_WIDGET_SHOW_LATER, style.showLater)
            .putInt(KEY_WIDGET_LATER_COUNT, style.laterCount.coerceIn(1, 2))
            .putBoolean(KEY_WIDGET_HIDE_FUTURE_COUNTDOWN, style.hideCountdownWhenNotToday)
            .apply()
    }

    fun remindersEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMINDERS_ENABLED, false)

    fun reminderMinutes(context: Context): Int =
        prefs(context).getInt(KEY_REMINDER_MINUTES, 5)

    fun lessonReminderMinutes(context: Context): Int =
        prefs(context).getInt(KEY_LESSON_REMINDER_MINUTES, reminderMinutes(context))

    fun eventReminderMinutes(context: Context): Int =
        prefs(context).getInt(KEY_EVENT_REMINDER_MINUTES, reminderMinutes(context))

    fun reminderSoundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMINDER_SOUND, true)

    fun reminderVibrationEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMINDER_VIBRATION, true)

    fun saveReminderSettings(context: Context, enabled: Boolean, minutes: Int) {
        prefs(context).edit()
            .putBoolean(KEY_REMINDERS_ENABLED, enabled)
            .putInt(KEY_REMINDER_MINUTES, minutes.coerceIn(0, 60))
            .putInt(KEY_LESSON_REMINDER_MINUTES, minutes.coerceIn(0, 60))
            .putInt(KEY_EVENT_REMINDER_MINUTES, minutes.coerceIn(0, 60))
            .apply()
        ReminderScheduler.scheduleNext(context)
    }

    fun saveReminderSettings(
        context: Context,
        enabled: Boolean,
        lessonMinutes: Int,
        eventMinutes: Int,
        sound: Boolean,
        vibration: Boolean,
    ) {
        prefs(context).edit()
            .putBoolean(KEY_REMINDERS_ENABLED, enabled)
            .putInt(KEY_LESSON_REMINDER_MINUTES, lessonMinutes.coerceIn(0, 60))
            .putInt(KEY_EVENT_REMINDER_MINUTES, eventMinutes.coerceIn(0, 60))
            .putBoolean(KEY_REMINDER_SOUND, sound)
            .putBoolean(KEY_REMINDER_VIBRATION, vibration)
            .apply()
        ReminderScheduler.scheduleNext(context)
    }

    fun appAppearance(context: Context): AppAppearance {
        val preferences = prefs(context)
        return AppAppearance(
            darkMode = preferences.getBoolean(KEY_DARK_MODE, true),
            accentIndex = preferences.getInt(KEY_UI_ACCENT, 0).coerceIn(0, AppAppearance.accents.lastIndex),
            compact = preferences.getBoolean(KEY_COMPACT_MODE, false),
            animations = preferences.getBoolean(KEY_ANIMATIONS, true),
        )
    }

    fun saveAppAppearance(context: Context, appearance: AppAppearance) {
        prefs(context).edit()
            .putBoolean(KEY_DARK_MODE, appearance.darkMode)
            .putInt(KEY_UI_ACCENT, appearance.accentIndex.coerceIn(0, AppAppearance.accents.lastIndex))
            .putBoolean(KEY_COMPACT_MODE, appearance.compact)
            .putBoolean(KEY_ANIMATIONS, appearance.animations)
            .apply()
    }

    fun exportBackup(context: Context): String {
        val data = JSONObject()
        prefs(context).all.forEach { (key, value) ->
            when (value) {
                is String -> data.put(key, value)
                is Boolean -> data.put(key, value)
                is Int -> data.put(key, value)
                is Long -> data.put(key, value)
                is Float -> data.put(key, value.toDouble())
            }
        }
        return JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 1)
            .put("preferences", data)
            .toString(2)
    }

    fun importBackup(context: Context, raw: String) {
        val backup = JSONObject(raw)
        require(backup.getString("format") == "lessonwidget-backup") { "Файл не является резервной копией LessonWidget." }
        require(backup.getInt("version") == 1) { "Версия резервной копии не поддерживается." }
        val data = backup.getJSONObject("preferences")
        val schedule = data.optString(KEY_SCHEDULE, Schedule.DEFAULT_TEXT)
        val parsedSchedule = ScheduleParser.parse(schedule)
        require(parsedSchedule.errors.isEmpty() && parsedSchedule.lessonCount > 0) {
            "В резервной копии повреждено обычное расписание."
        }
        require(!SchoolCalendar.hasWeekendLessons(parsedSchedule.week)) {
            "В резервной копии есть уроки в субботу или воскресенье."
        }
        val importedEvents = data.optString(KEY_EVENTS, null)?.let { raw ->
            val array = JSONArray(raw)
            (0 until array.length()).map { fromJson(array.getJSONObject(it)) }
        }.orEmpty()
        val importedDailySchedules = data.optString(KEY_DAILY_SCHEDULES, null)?.let { raw ->
            val array = JSONArray(raw)
            (0 until array.length()).map { dailyScheduleFromJson(array.getJSONObject(it)) }
        }.orEmpty()
        val conflicts = ScheduleConflictValidator.findConflicts(
            parsedSchedule.week,
            importedEvents,
            importedDailySchedules,
        )
        require(conflicts.isEmpty()) {
            "В резервной копии есть пересечения:\n${ScheduleConflictValidator.describe(conflicts)}"
        }
        val editor = prefs(context).edit().clear()
        data.keys().forEach { key ->
            when (val value = data.get(key)) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is String -> editor.putString(key, value)
                JSONObject.NULL -> Unit
                else -> throw IllegalArgumentException("Неверное значение настройки: $key")
            }
        }
        editor.apply()
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }
}

data class AppAppearance(
    val darkMode: Boolean = true,
    val accentIndex: Int = 0,
    val compact: Boolean = false,
    val animations: Boolean = true,
) {
    companion object {
        val accents = listOf(
            0xFF8EAFFF.toInt(),
            0xFFFF8FAB.toInt(),
            0xFF73D7B3.toInt(),
            0xFFFFC078.toInt(),
            0xFFC3A6FF.toInt(),
        )
        val accentNames = listOf("Лазурный", "Розовый", "Мятный", "Янтарный", "Лавандовый")
    }
}

data class WidgetStyle(
    val backgroundStart: Int = 0xFF263B73.toInt(),
    val backgroundEnd: Int = 0xFF14213D.toInt(),
    val textScale: Float = 1.0f,
    val showLater: Boolean = true,
    val laterCount: Int = 2,
    val hideCountdownWhenNotToday: Boolean = false,
) {
    fun gradient(): Pair<Int, Int> {
        return backgroundStart to backgroundEnd
    }

    fun textColor(): Int {
        return 0xFFFFFFFF.toInt()
    }

    fun dimTextColor(): Int {
        return 0xFFB7C3D9.toInt()
    }

    companion object {
        val palettes = listOf(
            WidgetStyle(),
            WidgetStyle(0xFF523A8C.toInt(), 0xFF241846.toInt()),
            WidgetStyle(0xFF26735E.toInt(), 0xFF123D3D.toInt()),
            WidgetStyle(0xFFAD5A3A.toInt(), 0xFF572E4A.toInt()),
        )

        val paletteNames = listOf("Океан", "Аметист", "Лес", "Закат")
    }
}
