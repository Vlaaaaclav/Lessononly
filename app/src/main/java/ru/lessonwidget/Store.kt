package ru.lessonwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Хранилище расписания в Room и настроек в Preferences DataStore. */
object Store {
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

    fun scheduleText(context: Context): String =
        DatabaseStore.scheduleText(context)

    fun saveScheduleText(context: Context, text: String) {
        saveUndoSnapshot(context)
        DatabaseStore.saveScheduleText(context, text)
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    fun dailySchedules(context: Context): List<DailySchedule> {
        val schedules = DatabaseStore.dailySchedules(context)
        val retained = retainDailySchedules(schedules, LocalDate.now(), dailyScheduleRetentionDays(context))
        if (retained.size != schedules.size) {
            DatabaseStore.saveDailySchedules(context, retained)
        }
        return retained
    }

    fun dailyScheduleRetentionDays(context: Context): Int =
        AppSettings.int(context, KEY_DAILY_SCHEDULE_RETENTION_DAYS, 30).coerceIn(0, 90)

    fun saveDailyScheduleRetentionDays(context: Context, days: Int) {
        AppSettings.put(context, KEY_DAILY_SCHEDULE_RETENTION_DAYS, days.coerceIn(0, 90))
    }

    fun saveDailySchedule(context: Context, schedule: DailySchedule) {
        saveUndoSnapshot(context)
        saveDailySchedules(context, dailySchedules(context).filterNot { it.date == schedule.date } + schedule)
    }

    fun deleteDailySchedule(context: Context, date: LocalDate) {
        saveUndoSnapshot(context)
        saveDailySchedules(context, dailySchedules(context).filterNot { it.date == date })
    }

    private fun saveDailySchedules(context: Context, schedules: List<DailySchedule>) {
        DatabaseStore.saveDailySchedules(context, schedules)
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

    fun events(context: Context): List<CustomEvent> = DatabaseStore.events(context)

    fun saveEvents(context: Context, events: List<CustomEvent>) {
        saveUndoSnapshot(context)
        DatabaseStore.saveEvents(context, events)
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
        put("repeatFrequency", e.repeatFrequency.name)
        put("repeatWeekdays", JSONArray(e.repeatWeekdays.sortedBy { it.value }.map { it.name }))
        e.repeatFrom?.let { put("repeatFrom", it.toString()) }
        e.repeatUntil?.let { put("repeatUntil", it.toString()) }
        put("excludedDates", JSONArray(e.excludedDates.sorted().map(LocalDate::toString)))
    }

    private fun fromJson(o: JSONObject) = CustomEvent(
        id = o.getString("id"),
        title = o.getString("title"),
        start = LocalTime.parse(o.getString("start")),
        end = LocalTime.parse(o.getString("end")),
        date = if (o.has("date")) LocalDate.parse(o.getString("date")) else null,
        weekday = if (o.has("weekday")) DayOfWeek.valueOf(o.getString("weekday")) else null,
        repeatFrequency = if (o.has("repeatFrequency")) {
            EventRepeatFrequency.valueOf(o.getString("repeatFrequency"))
        } else if (o.has("weekday")) {
            EventRepeatFrequency.WEEKLY
        } else {
            EventRepeatFrequency.ONCE
        },
        repeatWeekdays = o.optJSONArray("repeatWeekdays")?.let { array ->
            (0 until array.length()).map { DayOfWeek.valueOf(array.getString(it)) }.toSet()
        }.orEmpty(),
        repeatFrom = o.optString("repeatFrom").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
            ?: if (o.has("weekday")) null else o.optString("date").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
        repeatUntil = o.optString("repeatUntil").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
        excludedDates = o.optJSONArray("excludedDates")?.let { array ->
            (0 until array.length()).map { LocalDate.parse(array.getString(it)) }.toSet()
        }.orEmpty(),
    )

    fun widgetStyle(context: Context): WidgetStyle {
        val palette = WidgetStyle.palettes.getOrElse(
            AppSettings.int(context, KEY_WIDGET_THEME, 0),
        ) { WidgetStyle.palettes.first() }
        return palette.copy(
            textScale = AppSettings.int(context, KEY_WIDGET_TEXT_SCALE, 100) / 100f,
            showLater = AppSettings.boolean(context, KEY_WIDGET_SHOW_LATER, true),
            laterCount = AppSettings.int(context, KEY_WIDGET_LATER_COUNT, 2).coerceIn(1, 2),
            hideCountdownWhenNotToday = AppSettings.boolean(context, KEY_WIDGET_HIDE_FUTURE_COUNTDOWN, false),
        )
    }

    fun saveWidgetStyle(context: Context, style: WidgetStyle) {
        val paletteIndex = WidgetStyle.palettes.indexOfFirst {
            it.backgroundStart == style.backgroundStart && it.backgroundEnd == style.backgroundEnd
        }.coerceAtLeast(0)
        AppSettings.putAll(
            context,
            mapOf(
                KEY_WIDGET_THEME to paletteIndex,
                KEY_WIDGET_TEXT_SCALE to (style.textScale * 100).toInt().coerceIn(80, 140),
                KEY_WIDGET_SHOW_LATER to style.showLater,
                KEY_WIDGET_LATER_COUNT to style.laterCount.coerceIn(1, 2),
                KEY_WIDGET_HIDE_FUTURE_COUNTDOWN to style.hideCountdownWhenNotToday,
            ),
        )
    }

    fun remindersEnabled(context: Context): Boolean =
        AppSettings.boolean(context, KEY_REMINDERS_ENABLED, false)

    fun reminderMinutes(context: Context): Int =
        AppSettings.int(context, KEY_REMINDER_MINUTES, 5)

    fun lessonReminderMinutes(context: Context): Int =
        AppSettings.int(context, KEY_LESSON_REMINDER_MINUTES, reminderMinutes(context))

    fun eventReminderMinutes(context: Context): Int =
        AppSettings.int(context, KEY_EVENT_REMINDER_MINUTES, reminderMinutes(context))

    fun reminderSoundEnabled(context: Context): Boolean =
        AppSettings.boolean(context, KEY_REMINDER_SOUND, true)

    fun reminderVibrationEnabled(context: Context): Boolean =
        AppSettings.boolean(context, KEY_REMINDER_VIBRATION, true)

    fun saveReminderSettings(context: Context, enabled: Boolean, minutes: Int) {
        AppSettings.putAll(
            context,
            mapOf(
                KEY_REMINDERS_ENABLED to enabled,
                KEY_REMINDER_MINUTES to minutes.coerceIn(0, 60),
                KEY_LESSON_REMINDER_MINUTES to minutes.coerceIn(0, 60),
                KEY_EVENT_REMINDER_MINUTES to minutes.coerceIn(0, 60),
            ),
        )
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
        AppSettings.putAll(
            context,
            mapOf(
                KEY_REMINDERS_ENABLED to enabled,
                KEY_LESSON_REMINDER_MINUTES to lessonMinutes.coerceIn(0, 60),
                KEY_EVENT_REMINDER_MINUTES to eventMinutes.coerceIn(0, 60),
                KEY_REMINDER_SOUND to sound,
                KEY_REMINDER_VIBRATION to vibration,
            ),
        )
        ReminderScheduler.scheduleNext(context)
    }

    fun appAppearance(context: Context): AppAppearance {
        return AppAppearance(
            darkMode = AppSettings.boolean(context, KEY_DARK_MODE, true),
            accentIndex = AppSettings.int(context, KEY_UI_ACCENT, 0).coerceIn(0, AppAppearance.accents.lastIndex),
            compact = AppSettings.boolean(context, KEY_COMPACT_MODE, false),
            animations = AppSettings.boolean(context, KEY_ANIMATIONS, true),
        )
    }

    fun saveAppAppearance(context: Context, appearance: AppAppearance) {
        AppSettings.putAll(
            context,
            mapOf(
                KEY_DARK_MODE to appearance.darkMode,
                KEY_UI_ACCENT to appearance.accentIndex.coerceIn(0, AppAppearance.accents.lastIndex),
                KEY_COMPACT_MODE to appearance.compact,
                KEY_ANIMATIONS to appearance.animations,
            ),
        )
    }

    fun exportBackup(context: Context): String {
        val data = AppSettings.export(context)
            .put(KEY_SCHEDULE, scheduleText(context))
            .put(KEY_EVENTS, JSONArray().apply { events(context).forEach { put(toJson(it)) } }.toString())
            .put(KEY_DAILY_SCHEDULES, dailySchedulesToJson(dailySchedules(context)).toString())
        return JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 2)
            .put("preferences", data)
            .toString(2)
    }

    data class BackupPreview(
        val lessonCount: Int,
        val eventCount: Int,
        val dailyScheduleCount: Int,
    ) {
        fun summary(): String = "Недельных уроков: $lessonCount\n" +
            "Событий: $eventCount\n" +
            "Разовых расписаний: $dailyScheduleCount"
    }

    private data class ParsedBackup(
        val preferences: JSONObject,
        val schedule: String,
        val events: List<CustomEvent>,
        val dailySchedules: List<DailySchedule>,
        val preview: BackupPreview,
    )

    fun previewBackup(raw: String): BackupPreview = parseBackup(raw).preview

    fun importBackup(context: Context, raw: String) {
        val backupData = parseBackup(raw)
        saveUndoSnapshot(context)
        val settings = JSONObject(backupData.preferences.toString()).apply {
            remove(KEY_SCHEDULE)
            remove(KEY_EVENTS)
            remove(KEY_DAILY_SCHEDULES)
        }
        DatabaseStore.replaceAll(
            context,
            backupData.schedule,
            backupData.events,
            backupData.dailySchedules,
        )
        AppSettings.import(context, settings)
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    private fun parseBackup(raw: String): ParsedBackup {
        val backup = JSONObject(raw)
        require(backup.getString("format") == "lessonwidget-backup") { "Файл не является резервной копией LessonWidget." }
        require(backup.getInt("version") in 1..2) { "Версия резервной копии не поддерживается." }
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
        require(importedEvents.map { it.id }.distinct().size == importedEvents.size) {
            "В резервной копии повторяются идентификаторы событий."
        }
        val invalidEvent = importedEvents.firstOrNull { it.validationError() != null }
        require(invalidEvent == null) {
            "В резервной копии некорректное событие «${invalidEvent?.title}»: ${invalidEvent?.validationError()}"
        }
        val importedDailySchedules = data.optString(KEY_DAILY_SCHEDULES, null)?.let { raw ->
            val array = JSONArray(raw)
            (0 until array.length()).map { dailyScheduleFromJson(array.getJSONObject(it)) }
        }.orEmpty()
        require(importedDailySchedules.map { it.date }.distinct().size == importedDailySchedules.size) {
            "В резервной копии несколько раз указано разовое расписание на одну дату."
        }
        val invalidDailySchedule = importedDailySchedules.firstOrNull { it.validationError() != null }
        require(invalidDailySchedule == null) {
            "В резервной копии некорректное разовое расписание: ${invalidDailySchedule?.validationError()}"
        }
        val conflicts = ScheduleConflictValidator.findConflicts(
            parsedSchedule.week,
            importedEvents,
            importedDailySchedules,
        )
        require(conflicts.isEmpty()) {
            "В резервной копии есть пересечения:\n${ScheduleConflictValidator.describe(conflicts)}"
        }
        val settings = JSONObject(data.toString()).apply {
            remove(KEY_SCHEDULE)
            remove(KEY_EVENTS)
            remove(KEY_DAILY_SCHEDULES)
        }
        AppSettings.validateImport(settings)
        return ParsedBackup(
            preferences = data,
            schedule = schedule,
            events = importedEvents,
            dailySchedules = importedDailySchedules,
            preview = BackupPreview(
                parsedSchedule.lessonCount,
                importedEvents.size,
                importedDailySchedules.size,
            ),
        )
    }

    fun undoLastChange(context: Context): Boolean {
        val snapshot = DatabaseStore.history(context) ?: return false
        val parsed = parseSnapshot(snapshot)
        DatabaseStore.replaceAll(context, parsed.first, parsed.second, parsed.third)
        DatabaseStore.clearHistory(context)
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
        return true
    }

    private fun saveUndoSnapshot(context: Context) {
        val snapshot = JSONObject()
            .put(KEY_SCHEDULE, scheduleText(context))
            .put(KEY_EVENTS, JSONArray().apply { events(context).forEach { put(toJson(it)) } })
            .put(KEY_DAILY_SCHEDULES, dailySchedulesToJson(dailySchedules(context)))
        DatabaseStore.saveHistory(context, snapshot.toString())
    }

    private fun parseSnapshot(raw: String): Triple<String, List<CustomEvent>, List<DailySchedule>> {
        val snapshot = JSONObject(raw)
        val eventArray = snapshot.getJSONArray(KEY_EVENTS)
        val scheduleArray = snapshot.getJSONArray(KEY_DAILY_SCHEDULES)
        return Triple(
            snapshot.getString(KEY_SCHEDULE),
            (0 until eventArray.length()).map { fromJson(eventArray.getJSONObject(it)) },
            (0 until scheduleArray.length()).map { dailyScheduleFromJson(scheduleArray.getJSONObject(it)) },
        )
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
