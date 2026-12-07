package ru.lessonwidget

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

data class AppNotification(
    val id: String,
    val title: String,
    val start: String,
    val end: String,
    val isEvent: Boolean,
    val timestampMillis: Long,
)

/** Хранилище расписания в Room и настроек в Preferences DataStore. */
object Store {
    private const val KEY_SCHEDULE = "schedule_text"
    private const val KEY_LOCAL_SCHEDULE_PLAN = "local_schedule_plan_json"
    private const val KEY_EVENTS = "events_json"
    private const val KEY_DAILY_SCHEDULES = "daily_schedules_json"
    private const val KEY_SELECTED_CLASS_ID = "selected_class_id"
    private const val KEY_DAILY_SCHEDULE_RETENTION_DAYS = "daily_schedule_retention_days"
    private const val KEY_WIDGET_THEME = "widget_theme"
    private const val KEY_WIDGET_BACKGROUND_PREFIX = "widget_background_"
    private const val KEY_WIDGET_CLASS_PREFIX = "widget_class_"
    private const val KEY_WIDGET_NAME_PREFIX = "widget_name_"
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
    private const val KEY_NOTIFICATION_HISTORY = "notification_history"
    private const val KEY_PRESERVED_BACKUP_FIELDS = "lessonly_preserved_backup_fields"
    private const val KEY_FILE_CREATED_AT = "lessonly_backup_created_at"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_UI_ACCENT = "ui_accent"
    private const val KEY_COMPACT_MODE = "compact_mode"
    private const val KEY_ANIMATIONS = "animations"
    private const val KEY_NAVIGATION_STYLE = "navigation_style"
    private const val MAX_NOTIFICATION_HISTORY = 100

    fun selectedClassId(context: Context): String {
        val saved = AppSettings.string(context, KEY_SELECTED_CLASS_ID, SchoolClasses.LEGACY_CLASS_ID)
        return ClassScheduleRepository.classes(context).firstOrNull { it.id == saved }?.id
            ?: SchoolClasses.LEGACY_CLASS_ID
    }

    fun selectClass(context: Context, classId: String) {
        require(ClassScheduleRepository.classes(context).any { it.id == classId }) {
            "Выбранный класс не найден."
        }
        if (selectedClassId(context) == classId) return
        AppSettings.put(context, KEY_SELECTED_CLASS_ID, classId)
        ReminderScheduler.scheduleNext(context)
        requestWidgetRefresh(context)
    }

    fun schoolClasses(context: Context): List<SchoolClass> =
        ClassScheduleRepository.classes(context)

    fun scheduleText(context: Context, classId: String = selectedClassId(context)): String =
        ClassScheduleRepository.schedule(context, classId).plan.toLegacyText()

    fun saveScheduleText(context: Context, text: String, classId: String = selectedClassId(context)) {
        val parsed = ScheduleParser.parse(text)
        require(parsed.errors.isEmpty() && parsed.lessonCount > 0) {
            parsed.errors.firstOrNull() ?: "Добавь хотя бы один урок."
        }
        val current = ClassScheduleRepository.schedule(context, classId)
        val existingByDay = DayOfWeek.entries.associateWith(current.plan::weekLessons)
        val weekWithIds = parsed.week.mapValues { (day, lessons) ->
            val existing = existingByDay[day].orEmpty()
            val usedIds = mutableSetOf<String>()
            lessons.mapIndexed { index, lesson ->
                val match = existing.firstOrNull {
                    it.id !in usedIds &&
                        it.subject == lesson.subject &&
                        it.lessonNumber == lesson.lessonNumber
                } ?: existing.getOrNull(index)?.takeIf { it.id !in usedIds }
                val id = match?.id?.takeIf(String::isNotBlank) ?: UUID.randomUUID().toString()
                usedIds += id
                lesson.copy(id = id)
            }
        }
        val plan = LocalSchedulePlan.fromWeek(weekWithIds, classId)
        require(plan.validationError() == null) {
            plan.validationError() ?: "Проверь номера уроков."
        }
        saveUndoSnapshot(context, classId)
        ClassScheduleRepository.save(
            context,
            current.copy(plan = plan),
        )
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    fun localSchedulePlan(context: Context, classId: String = selectedClassId(context)): LocalSchedulePlan =
        ClassScheduleRepository.schedule(context, classId).plan

    fun saveLocalSchedulePlan(
        context: Context,
        plan: LocalSchedulePlan,
        classId: String = selectedClassId(context),
    ) {
        val normalizedPlan = ClassScheduleRepository.run {
            plan.withStableDetails(classId)
        }
        require(normalizedPlan.validationError() == null) {
            normalizedPlan.validationError() ?: "Проверь расписание."
        }
        saveUndoSnapshot(context, classId)
        val current = ClassScheduleRepository.schedule(context, classId)
        ClassScheduleRepository.save(
            context,
            current.copy(plan = normalizedPlan),
        )
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    fun dailySchedules(context: Context, classId: String = selectedClassId(context)): List<DailySchedule> {
        val schedules = ClassScheduleRepository.schedule(context, classId).dailySchedules
        val retained = retainDailySchedules(schedules, LocalDate.now(), dailyScheduleRetentionDays(context))
        if (retained.size != schedules.size) {
            val current = ClassScheduleRepository.schedule(context, classId)
            ClassScheduleRepository.save(context, current.copy(dailySchedules = retained))
        }
        return retained
    }

    fun dailyScheduleRetentionDays(context: Context): Int =
        AppSettings.int(context, KEY_DAILY_SCHEDULE_RETENTION_DAYS, 30).coerceIn(0, 90)

    fun saveDailyScheduleRetentionDays(context: Context, days: Int) {
        AppSettings.put(context, KEY_DAILY_SCHEDULE_RETENTION_DAYS, days.coerceIn(0, 90))
    }

    fun saveDailySchedule(
        context: Context,
        schedule: DailySchedule,
        classId: String = selectedClassId(context),
    ) {
        saveUndoSnapshot(context, classId)
        saveDailySchedules(context, dailySchedules(context, classId).filterNot { it.date == schedule.date } + schedule, classId)
    }

    fun deleteDailySchedule(context: Context, date: LocalDate, classId: String = selectedClassId(context)) {
        saveUndoSnapshot(context, classId)
        saveDailySchedules(context, dailySchedules(context, classId).filterNot { it.date == date }, classId)
    }

    private fun saveDailySchedules(context: Context, schedules: List<DailySchedule>, classId: String) {
        val current = ClassScheduleRepository.schedule(context, classId)
        ClassScheduleRepository.save(context, current.copy(dailySchedules = schedules))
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
                            slot.room?.let { put("room", it) }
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
                    room = slot.optString("room").takeIf(String::isNotBlank),
                )
            },
        )

    fun events(context: Context, classId: String = selectedClassId(context)): List<CustomEvent> =
        ClassScheduleRepository.schedule(context, classId).events

    fun saveEvents(context: Context, events: List<CustomEvent>, classId: String = selectedClassId(context)) {
        saveUndoSnapshot(context, classId)
        val current = ClassScheduleRepository.schedule(context, classId)
        ClassScheduleRepository.save(context, current.copy(events = events.toList()))
        ReminderScheduler.scheduleNext(context)
        requestWidgetRefresh(context)
    }

    fun syncNetSchoolSchedule(
        context: Context,
        lessons: List<NetSchoolLesson>,
        profileId: Int,
        startDate: LocalDate,
        endDate: LocalDate,
        syncedAtMillis: Long,
        classId: String = selectedClassId(context),
    ): NetSchoolScheduleSync.Result {
        val current = ClassScheduleRepository.schedule(context, classId)
        val result = NetSchoolScheduleSync.merge(
            existing = current.events,
            incoming = lessons,
            profileId = profileId,
            startDate = startDate,
            endDate = endDate,
            syncedAtMillis = syncedAtMillis,
        )
        ClassScheduleRepository.save(context, current.copy(events = result.events))
        ReminderScheduler.scheduleNext(context)
        requestWidgetRefresh(context)
        AppSettings.put(context, "netschool_last_sync_$profileId", syncedAtMillis.toString())
        return result
    }

    fun netSchoolLastSyncMillis(context: Context, profileId: Int): Long? =
        AppSettings.string(context, "netschool_last_sync_$profileId", "")
            .toLongOrNull()

    /** Текущее расписание с событиями. Если сохранённый текст вдруг не разбирается — берётся исходное. */
    fun scheduleWeek(context: Context, classId: String = selectedClassId(context)): Map<DayOfWeek, List<Lesson>> {
        val plan = localSchedulePlan(context, classId)
        if (plan.schedules.isNotEmpty()) {
            return DayOfWeek.entries.associateWith(plan::weekLessons)
        }
        var week = ScheduleParser.parse(scheduleText(context, classId)).week
        if (week.isEmpty()) week = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        return week
    }

    fun planner(context: Context, classId: String = selectedClassId(context)): Planner {
        val data = ClassScheduleRepository.schedule(context, classId)
        return Planner(
            scheduleWeek(context, classId),
            data.events,
            dailySchedules(context, classId),
            data.plan,
        )
    }

    fun copyWeeklySchedule(context: Context, sourceClassId: String, targetClassId: String) {
        require(sourceClassId != targetClassId) { "Выбери другой класс для копирования." }
        val source = ClassScheduleRepository.schedule(context, sourceClassId)
        val target = ClassScheduleRepository.schedule(context, targetClassId)
        saveUndoSnapshot(context, targetClassId)
        val copiedPlan = source.plan.independentCopyForClass(targetClassId)
        ClassScheduleRepository.save(context, target.copy(plan = copiedPlan))
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    fun roomConflicts(
        context: Context,
        candidate: ClassScheduleData? = null,
    ): List<ClassroomConflict> {
        val schedules = ClassScheduleRepository.schedules(context).toMutableList()
        if (candidate != null) {
            val index = schedules.indexOfFirst { it.schoolClass.id == candidate.schoolClass.id }
            if (index >= 0) schedules[index] = candidate else schedules += candidate
        }
        return ClassScheduleConflictValidator.findRoomConflicts(schedules)
    }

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
        put("source", e.source.name)
        e.externalId?.let { put("externalId", it) }
        e.profileId?.let { put("profileId", it) }
        e.syncedAtMillis?.let { put("syncedAtMillis", it) }
        put("teacherNames", JSONArray(e.teacherNames))
        put("lessonTheme", e.lessonTheme)
        e.subjectId?.let { put("subjectId", it) }
        put("assignmentIds", JSONArray(e.assignmentIds))
        e.lessonNumber?.let { put("lessonNumber", it) }
        put("userModified", e.userModified)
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
        source = o.optString("source", "MANUAL").let {
            EventSource.entries.firstOrNull { source -> source.name == it } ?: EventSource.MANUAL
        },
        externalId = o.optString("externalId").takeIf(String::isNotBlank),
        profileId = o.optInt("profileId").takeIf { it > 0 },
        syncedAtMillis = o.optLong("syncedAtMillis").takeIf { it > 0 },
        teacherNames = o.optJSONArray("teacherNames")?.let { array ->
            (0 until array.length()).map { array.getString(it) }
        }.orEmpty(),
        lessonTheme = o.optString("lessonTheme"),
        subjectId = o.optInt("subjectId").takeIf { it > 0 },
        assignmentIds = o.optJSONArray("assignmentIds")?.let { array ->
            (0 until array.length()).map { array.optInt(it) }.filter { it > 0 }
        }.orEmpty(),
        lessonNumber = o.optInt("lessonNumber").takeIf { it > 0 },
        userModified = o.optBoolean("userModified", false),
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

    fun widgetBackground(context: Context, appWidgetId: Int): WidgetBackground =
        try {
            val raw = AppSettings.string(
                context,
                "$KEY_WIDGET_BACKGROUND_PREFIX$appWidgetId",
                "",
            )
            if (raw.isBlank()) {
                WidgetBackground()
            } else {
                val json = JSONObject(raw)
                WidgetBackground(
                    type = WidgetBackgroundType.valueOf(json.optString("type", "DEFAULT")),
                    colorStart = json.optInt("colorStart", 0xFF111827.toInt()),
                    colorEnd = json.optInt("colorEnd", 0xFF0B101B.toInt()),
                    direction = GradientDirection.valueOf(json.optString("direction", "DIAGONAL")),
                    alpha = json.optInt("alpha", 255).coerceIn(0, 255),
                    imageFileName = json.optString("imageFileName")
                        .takeIf { it.isNotBlank() && '/' !in it && '\\' !in it },
                )
            }
        } catch (error: JSONException) {
            Log.w("WidgetBackground", "Stored widget background is invalid; using the default.", error)
            WidgetBackground()
        } catch (error: IllegalArgumentException) {
            Log.w("WidgetBackground", "Stored widget background type is invalid; using the default.", error)
            WidgetBackground()
        }

    fun saveWidgetBackground(context: Context, appWidgetId: Int, background: WidgetBackground) {
        require(appWidgetId >= 0) { "Invalid app widget ID." }
        require(background.type != WidgetBackgroundType.IMAGE || !background.imageFileName.isNullOrBlank()) {
            "Choose an image before saving this background."
        }
        val previous = widgetBackground(context, appWidgetId)
        val imageFileName = background.imageFileName.takeIf {
            background.type == WidgetBackgroundType.IMAGE
        }
        val json = JSONObject()
            .put("type", background.type.name)
            .put("colorStart", background.colorStart)
            .put("colorEnd", background.colorEnd)
            .put("direction", background.direction.name)
            .put("alpha", background.alpha.coerceIn(0, 255))
            .put("imageFileName", imageFileName)
        AppSettings.put(context, "$KEY_WIDGET_BACKGROUND_PREFIX$appWidgetId", json.toString())
        if (previous.imageFileName != null && previous.imageFileName != imageFileName) {
            java.io.File(context.filesDir, "widget-backgrounds/${previous.imageFileName}").delete()
        }
        requestWidgetRefresh(context, appWidgetId)
    }

    fun deleteWidgetBackground(context: Context, appWidgetId: Int) {
        val previous = widgetBackground(context, appWidgetId)
        AppSettings.remove(context, "$KEY_WIDGET_BACKGROUND_PREFIX$appWidgetId")
        AppSettings.remove(context, "$KEY_WIDGET_CLASS_PREFIX$appWidgetId")
        AppSettings.remove(context, "$KEY_WIDGET_NAME_PREFIX$appWidgetId")
        previous.imageFileName?.let {
            java.io.File(context.filesDir, "widget-backgrounds/$it").delete()
        }
        java.io.File(context.filesDir, "widget-backgrounds/widget_$appWidgetId.jpg").delete()
    }

    fun widgetClassId(context: Context, appWidgetId: Int): String {
        val saved = AppSettings.string(context, "$KEY_WIDGET_CLASS_PREFIX$appWidgetId", "")
        return Store.schoolClasses(context).firstOrNull { it.id == saved }?.id
            ?: selectedClassId(context)
    }

    fun saveWidgetClassId(context: Context, appWidgetId: Int, classId: String) {
        require(appWidgetId >= 0) { "Invalid app widget ID." }
        require(Store.schoolClasses(context).any { it.id == classId }) { "Выбранный класс не найден." }
        AppSettings.put(context, "$KEY_WIDGET_CLASS_PREFIX$appWidgetId", classId)
        requestWidgetRefresh(context, appWidgetId)
    }

    fun widgetName(context: Context, appWidgetId: Int): String =
        AppSettings.string(context, "$KEY_WIDGET_NAME_PREFIX$appWidgetId", "")

    fun saveWidgetName(context: Context, appWidgetId: Int, name: String) {
        require(appWidgetId >= 0) { "Invalid app widget ID." }
        val normalizedName = name.trim()
        require(normalizedName.length in 1..40) {
            "Название виджета должно содержать от 1 до 40 символов."
        }
        AppSettings.put(context, "$KEY_WIDGET_NAME_PREFIX$appWidgetId", normalizedName)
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

    fun notificationHistory(context: Context): List<AppNotification> {
        val raw = AppSettings.string(context, KEY_NOTIFICATION_HISTORY, "[]")
        val entries = JSONArray(raw)
        return (0 until entries.length()).map { index ->
            val entry = entries.getJSONObject(index)
            AppNotification(
                id = entry.getString("id"),
                title = entry.getString("title"),
                start = entry.getString("start"),
                end = entry.getString("end"),
                isEvent = entry.optBoolean("isEvent", false),
                timestampMillis = entry.getLong("timestamp"),
            )
        }.sortedByDescending { it.timestampMillis }
    }

    fun recordNotification(context: Context, title: String, start: String, end: String, isEvent: Boolean) {
        val entry = AppNotification(
            id = UUID.randomUUID().toString(),
            title = title,
            start = start,
            end = end,
            isEvent = isEvent,
            timestampMillis = System.currentTimeMillis(),
        )
        val history = (notificationHistory(context) + entry)
            .sortedByDescending { it.timestampMillis }
            .take(MAX_NOTIFICATION_HISTORY)
        AppSettings.put(
            context,
            KEY_NOTIFICATION_HISTORY,
            JSONArray().apply {
                history.forEach { notification ->
                    put(JSONObject().apply {
                        put("id", notification.id)
                        put("title", notification.title)
                        put("start", notification.start)
                        put("end", notification.end)
                        put("isEvent", notification.isEvent)
                        put("timestamp", notification.timestampMillis)
                    })
                }
            }.toString(),
        )
    }

    fun clearNotificationHistory(context: Context) {
        AppSettings.put(context, KEY_NOTIFICATION_HISTORY, "[]")
    }

    fun appAppearance(context: Context): AppAppearance {
        val storedThemeMode = AppSettings.int(context, KEY_THEME_MODE, -1)
        val themeMode = ThemeMode.entries.getOrNull(storedThemeMode)
            ?: if (AppSettings.boolean(context, KEY_DARK_MODE, true)) ThemeMode.DARK else ThemeMode.LIGHT
        val isSystemDark = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        return AppAppearance(
            darkMode = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            },
            accentIndex = AppSettings.int(context, KEY_UI_ACCENT, 0).coerceIn(0, AppAppearance.accents.lastIndex),
            compact = AppSettings.boolean(context, KEY_COMPACT_MODE, false),
            animations = AppSettings.boolean(context, KEY_ANIMATIONS, true),
            navigationStyle = when (AppSettings.int(context, KEY_NAVIGATION_STYLE, 1)) {
                2 -> NavigationStyle.OPAQUE
                else -> NavigationStyle.BLURRED_TRANSPARENT
            },
            themeMode = themeMode,
        )
    }

    fun saveAppAppearance(context: Context, appearance: AppAppearance) {
        AppSettings.putAll(
            context,
            mapOf(
                KEY_DARK_MODE to appearance.darkMode,
                KEY_THEME_MODE to appearance.themeMode.ordinal,
                KEY_UI_ACCENT to appearance.accentIndex.coerceIn(0, AppAppearance.accents.lastIndex),
                KEY_COMPACT_MODE to appearance.compact,
                KEY_ANIMATIONS to appearance.animations,
                KEY_NAVIGATION_STYLE to appearance.navigationStyle.storageValue,
            ),
        )
    }

    fun exportBackup(context: Context): String {
        val classSchedules = ClassScheduleRepository.schedules(context)
        val data = AppSettings.export(context)
            .apply {
                remove(KEY_PRESERVED_BACKUP_FIELDS)
                remove(KEY_FILE_CREATED_AT)
            }
            .put(KEY_SCHEDULE, scheduleText(context))
            .put(KEY_LOCAL_SCHEDULE_PLAN, DatabaseStore.localSchedulePlanJson(context))
            .put(KEY_EVENTS, JSONArray().apply { events(context).forEach { put(toJson(it)) } }.toString())
            .put(KEY_DAILY_SCHEDULES, dailySchedulesToJson(dailySchedules(context)).toString())
        val backup = JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 4)
            .put("preferences", data)
            .put("selectedClassId", selectedClassId(context))
            .put("classSchedules", JSONArray().apply {
                classSchedules.forEach { classSchedule ->
                    put(JSONObject().apply {
                        put("id", classSchedule.schoolClass.id)
                        put("name", classSchedule.schoolClass.name)
                        put("grade", classSchedule.schoolClass.grade)
                        put("payload", JSONObject(DatabaseStore.classSchedulePayload(classSchedule)))
                    })
                }
            })
            .apply { DatabaseStore.history(context)?.let { put("changeHistory", it) } }
        preservedBackupFields(context)?.let { mergeUnknownFields(it, backup) }
        return backup.toString(2)
    }

    fun exportLessonly(context: Context): ByteArray {
        val payload = backupJsonForLessonly(JSONObject(exportBackup(context))).toCborMap().toMutableMap()
        val images = linkedMapOf<String, ByteArray>()
        val settings = AppSettings.export(context)
        val imageDirectory = java.io.File(context.filesDir, "widget-backgrounds")
        val settingKeys = settings.keys()
        while (settingKeys.hasNext()) {
            val key = settingKeys.next()
            if (!key.startsWith(KEY_WIDGET_BACKGROUND_PREFIX)) continue
            val background = try {
                JSONObject(settings.optString(key))
            } catch (error: org.json.JSONException) {
                throw IllegalStateException("Не удалось прочитать настройку фона виджета.", error)
            }
            val name = background.optString("imageFileName")
                .takeIf { it.isNotBlank() && '/' !in it && '\\' !in it }
                ?: continue
            val image = java.io.File(imageDirectory, name)
            if (!image.isFile) {
                throw IllegalStateException("Не найден файл изображения фона виджета «$name».")
            }
            images[name] = image.readBytes()
        }
        payload["widgetImages"] = images
        val now = System.currentTimeMillis()
        val createdAt = AppSettings.string(context, KEY_FILE_CREATED_AT, "")
            .toLongOrNull()
            ?.takeIf { it in 0L..now }
            ?: now
        AppSettings.put(context, KEY_FILE_CREATED_AT, createdAt.toString())
        return LessonlyFileFormat.encode(payload, nowMillis = now, createdAtMillis = createdAt)
    }

    data class BackupPreview(
        val lessonCount: Int,
        val eventCount: Int,
        val dailyScheduleCount: Int,
        val classCount: Int = 1,
        val fileInfo: String? = null,
    ) {
        fun summary(): String = "Недельных уроков: $lessonCount\n" +
            "Классов: $classCount\n" +
            "Событий: $eventCount\n" +
            "Разовых расписаний: $dailyScheduleCount" +
            (fileInfo?.let { "\n\n$it" } ?: "")
    }

    private data class ParsedBackup(
        val preferences: JSONObject,
        val schedule: String,
        val localSchedulePlan: LocalSchedulePlan,
        val events: List<CustomEvent>,
        val dailySchedules: List<DailySchedule>,
        val classSchedules: List<ClassScheduleData>,
        val selectedClassId: String,
        val preview: BackupPreview,
    )

    fun previewBackup(raw: String): BackupPreview = parseBackup(raw).preview

    fun previewBackup(bytes: ByteArray): BackupPreview =
        when (LessonlyFileFormat.detect(bytes)) {
            BackupFileType.LESSONLY -> {
                val document = LessonlyFileFormat.decode(bytes)
                val preview = parseBackup(backupJsonWithoutImages(document).toString()).preview
                preview.copy(fileInfo = lessonlyFileInfo(document))
            }
            BackupFileType.LEGACY_JSON -> previewBackup(bytes.decodeBackupJson())
            BackupFileType.UNKNOWN -> throw IllegalArgumentException(
                "Формат файла не распознан. Выбери .lessonly или JSON-резервную копию Lessonly.",
            )
        }

    fun importBackup(context: Context, raw: String) {
        val backupData = parseBackup(raw)
        val history = (JSONObject(raw).opt("changeHistory") as? String)
            ?.takeIf(String::isNotBlank)
        history?.let(::validateHistorySnapshot)
        saveUndoSnapshotAll(context)
        try {
            val settings = JSONObject(backupData.preferences.toString()).apply {
                remove(KEY_SCHEDULE)
                remove(KEY_LOCAL_SCHEDULE_PLAN)
                remove(KEY_EVENTS)
                remove(KEY_DAILY_SCHEDULES)
            }
            DatabaseStore.saveClassSchedules(context, backupData.classSchedules)
            AppSettings.import(context, settings)
            ClassScheduleRepository.invalidateInitialization()
            AppSettings.put(context, KEY_PRESERVED_BACKUP_FIELDS, raw)
            AppSettings.put(context, KEY_FILE_CREATED_AT, System.currentTimeMillis().toString())
            history?.let { DatabaseStore.saveHistory(context, it) }
            selectClass(
                context,
                backupData.selectedClassId.takeIf { selected ->
                    backupData.classSchedules.any { it.schoolClass.id == selected }
                } ?: SchoolClasses.LEGACY_CLASS_ID,
            )
            requestWidgetRefresh(context)
            ReminderScheduler.scheduleNext(context)
        } catch (error: Exception) {
            undoLastChange(context)
            throw error
        }
    }

    private fun validateHistorySnapshot(raw: String) {
        val snapshot = JSONObject(raw)
        require(snapshot.has("classSchedules") ||
            (snapshot.has("classId") && snapshot.has("payload")) ||
            snapshot.has(KEY_SCHEDULE)
        ) { "В резервной копии повреждена история изменений." }
    }

    fun importBackup(context: Context, bytes: ByteArray) {
        when (LessonlyFileFormat.detect(bytes)) {
            BackupFileType.LESSONLY -> {
                val document = LessonlyFileFormat.decode(bytes)
                val imageData = widgetImages(document.payload)
                try {
                    importBackup(context, backupJsonWithoutImages(document).toString())
                    restoreWidgetImages(context, imageData)
                    AppSettings.put(
                        context,
                        KEY_FILE_CREATED_AT,
                        document.createdAtMillis.toString(),
                    )
                } catch (error: Exception) {
                    undoLastChange(context)
                    throw error
                }
            }
            BackupFileType.LEGACY_JSON -> importBackup(context, bytes.decodeBackupJson())
            BackupFileType.UNKNOWN -> throw IllegalArgumentException(
                "Формат файла не распознан. Выбери .lessonly или JSON-резервную копию Lessonly.",
            )
        }
    }

    private fun lessonlyFileInfo(document: LessonlyDocument): String =
        ".lessonly ${document.formatMajor}.${document.formatMinor} · схема " +
            "${document.originalSchemaVersion} → ${document.schemaVersion} · " +
            "создан: ${java.time.Instant.ofEpochMilli(document.createdAtMillis)} · " +
            "изменён: ${java.time.Instant.ofEpochMilli(document.modifiedAtMillis)}"

    private fun ByteArray.decodeBackupJson(): String =
        try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(this))
                .toString()
                .removePrefix("\uFEFF")
        } catch (error: java.nio.charset.CharacterCodingException) {
            throw IllegalArgumentException("JSON-резервная копия содержит некорректный UTF-8.", error)
        }

    private fun backupJsonForLessonly(backup: JSONObject): JSONObject {
        val preferences = backup.getJSONObject("preferences")
        val keys = preferences.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val raw = preferences.opt(name) as? String ?: continue
            val complexValue = when {
                name == KEY_LOCAL_SCHEDULE_PLAN -> JSONObject(raw)
                name == KEY_EVENTS || name == KEY_DAILY_SCHEDULES ||
                    name == KEY_NOTIFICATION_HISTORY -> JSONArray(raw)
                name.startsWith(KEY_WIDGET_BACKGROUND_PREFIX) -> JSONObject(raw)
                else -> null
            }
            if (complexValue != null) preferences.put(name, complexValue)
        }
        val history = backup.opt("changeHistory") as? String
        if (!history.isNullOrBlank()) backup.put("changeHistory", JSONObject(history))
        return backup
    }

    private fun backupJsonWithoutImages(document: LessonlyDocument): JSONObject {
        val backup = document.payload.filterKeys { it != "widgetImages" }.toBackupJson()
        val preferences = backup.optJSONObject("preferences") ?: return backup
        val keys = preferences.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val value = preferences.opt(name)
            if (value is JSONObject || value is JSONArray) {
                if (name == KEY_LOCAL_SCHEDULE_PLAN || name.startsWith(KEY_WIDGET_BACKGROUND_PREFIX)) {
                    preferences.put(name, value.toString())
                } else if (name == KEY_EVENTS || name == KEY_DAILY_SCHEDULES ||
                    name == KEY_NOTIFICATION_HISTORY
                ) {
                    preferences.put(name, value.toString())
                }
            }
        }
        (backup.opt("changeHistory") as? JSONObject)?.let {
            backup.put("changeHistory", it.toString())
        }
        return backup
    }

    private fun widgetImages(payload: Map<String, Any?>): Map<String, ByteArray> {
        val images = payload["widgetImages"] as? Map<*, *> ?: return emptyMap()
        return images.map { (name, data) ->
            val safeName = name as? String
                ?: throw IllegalArgumentException("В архиве найдено изображение без имени.")
            require(safeName.isNotBlank() && '/' !in safeName && '\\' !in safeName) {
                "Недопустимое имя файла изображения в резервной копии."
            }
            safeName to (data as? ByteArray
                ?: throw IllegalArgumentException("Данные изображения «$safeName» повреждены."))
        }.toMap()
    }

    private fun restoreWidgetImages(context: Context, images: Map<String, ByteArray>) {
        val directory = java.io.File(context.filesDir, "widget-backgrounds")
        if (images.isEmpty()) return
        require(directory.isDirectory || directory.mkdirs()) {
            "Не удалось создать папку для восстановления изображений виджетов."
        }
        images.forEach { (name, bytes) ->
            val destination = java.io.File(directory, name)
            val temporary = java.io.File.createTempFile(".lessonly-image-", ".tmp", directory)
            try {
                java.io.FileOutputStream(temporary).use { output ->
                    output.write(bytes)
                    output.fd.sync()
                }
                java.nio.file.Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            } finally {
                if (temporary.exists()) temporary.delete()
            }
        }
    }

    private fun preservedBackupFields(context: Context): JSONObject? =
        AppSettings.string(context, KEY_PRESERVED_BACKUP_FIELDS, "")
            .takeIf(String::isNotBlank)
            ?.let(::JSONObject)

    private fun mergeUnknownFields(source: JSONObject, target: JSONObject) {
        val keys = source.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!target.has(key)) {
                target.put(key, source.get(key))
                continue
            }
            val oldValue = source.opt(key)
            val currentValue = target.opt(key)
            if (oldValue is JSONObject && currentValue is JSONObject) {
                mergeUnknownFields(oldValue, currentValue)
            } else if (oldValue is JSONArray && currentValue is JSONArray) {
                mergeUnknownArrayFields(oldValue, currentValue)
            }
        }
    }

    private fun mergeUnknownArrayFields(source: JSONArray, target: JSONArray) {
        for (index in 0 until target.length()) {
            val current = target.opt(index) as? JSONObject ?: continue
            val id = current.optString("id").takeIf(String::isNotBlank)
            val previous = if (id == null) {
                source.opt(index) as? JSONObject
            } else {
                (0 until source.length())
                    .asSequence()
                    .mapNotNull { source.opt(it) as? JSONObject }
                    .firstOrNull { it.optString("id") == id }
            }
            if (previous != null) mergeUnknownFields(previous, current)
        }
    }

    private fun parseBackup(raw: String): ParsedBackup {
        val backup = JSONObject(raw)
        require(backup.getString("format") == "lessonwidget-backup") { "Файл не является резервной копией LessonWidget." }
        val version = backup.getInt("version")
        require(version in 1..4) { "Версия резервной копии не поддерживается." }
        val data = backup.getJSONObject("preferences")
        val storedClassSchedules = backup.optJSONArray("classSchedules")
        if (version >= 4 && storedClassSchedules != null) {
            val classes = (0 until storedClassSchedules.length()).map { index ->
                val item = storedClassSchedules.getJSONObject(index)
                val schoolClass = SchoolClass(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    grade = item.getInt("grade"),
                )
                DatabaseStore.parseClassSchedulePayload(
                    schoolClass,
                    item.getJSONObject("payload").toString(),
                )
            }
            require(classes.map { it.schoolClass.id }.distinct().size == classes.size) {
                "В резервной копии повторяются идентификаторы классов."
            }
            require(classes.map { it.schoolClass.name.trim().lowercase() }.distinct().size == classes.size) {
                "В резервной копии повторяются названия классов."
            }
            classes.firstOrNull { it.validationError() != null }?.let { invalid ->
                throw IllegalArgumentException(
                    "В резервной копии повреждено расписание ${invalid.schoolClass.name}: " +
                        invalid.validationError(),
                )
            }
            require(classes.any { it.schoolClass.id == SchoolClasses.LEGACY_CLASS_ID }) {
                "В резервной копии отсутствует класс 9А."
            }
            val selectedClassId = backup.optString("selectedClassId")
                .takeIf { id -> classes.any { it.schoolClass.id == id } }
                ?: SchoolClasses.LEGACY_CLASS_ID
            val selectedData = classes.first { it.schoolClass.id == selectedClassId }
            val preferences = JSONObject(data.toString()).apply {
                remove(KEY_SCHEDULE)
                remove(KEY_LOCAL_SCHEDULE_PLAN)
                remove(KEY_EVENTS)
                remove(KEY_DAILY_SCHEDULES)
            }
            AppSettings.validateImport(preferences)
            return ParsedBackup(
                preferences = preferences,
                schedule = selectedData.plan.toLegacyText(),
                localSchedulePlan = selectedData.plan,
                events = selectedData.events,
                dailySchedules = selectedData.dailySchedules,
                classSchedules = classes,
                selectedClassId = selectedClassId,
                preview = BackupPreview(
                    lessonCount = classes.sumOf { classData ->
                        DayOfWeek.entries.sumOf { day ->
                            classData.plan.weekLessons(day).count { it.status != LessonStatus.CANCELLED }
                        }
                    },
                    eventCount = classes.sumOf { it.events.size },
                    dailyScheduleCount = classes.sumOf { it.dailySchedules.size },
                    classCount = classes.size,
                    fileInfo = "Совместимый JSON · версия резервной копии $version",
                ),
            )
        }

        val schedule = data.optString(KEY_SCHEDULE, Schedule.DEFAULT_TEXT)
        val parsedSchedule = ScheduleParser.parse(schedule)
        require(parsedSchedule.errors.isEmpty() && parsedSchedule.lessonCount > 0) {
            "В резервной копии повреждено обычное расписание."
        }
        require(!SchoolCalendar.hasWeekendLessons(parsedSchedule.week)) {
            "В резервной копии есть уроки в субботу или воскресенье."
        }
        val localSchedulePlan = data.optString(KEY_LOCAL_SCHEDULE_PLAN)
            .takeIf(String::isNotBlank)
            ?.let(DatabaseStore::parseLocalSchedulePlan)
            ?: LocalSchedulePlan.fromWeek(parsedSchedule.week)
        require(localSchedulePlan.validationError() == null) {
            "В резервной копии некорректное расписание звонков: " +
                (localSchedulePlan.validationError() ?: "проверь настройки профилей.")
        }
        val importedEvents = if (data.has(KEY_EVENTS) && !data.isNull(KEY_EVENTS)) {
            val array = JSONArray(data.optString(KEY_EVENTS))
            (0 until array.length()).map { fromJson(array.getJSONObject(it)) }
        } else {
            emptyList()
        }
        require(importedEvents.map { it.id }.distinct().size == importedEvents.size) {
            "В резервной копии повторяются идентификаторы событий."
        }
        val invalidEvent = importedEvents.firstOrNull { it.validationError() != null }
        require(invalidEvent == null) {
            "В резервной копии некорректное событие «${invalidEvent?.title}»: ${invalidEvent?.validationError()}"
        }
        val importedDailySchedules = if (data.has(KEY_DAILY_SCHEDULES) && !data.isNull(KEY_DAILY_SCHEDULES)) {
            val array = JSONArray(data.optString(KEY_DAILY_SCHEDULES))
            (0 until array.length()).map { dailyScheduleFromJson(array.getJSONObject(it)) }
        } else {
            emptyList()
        }
        require(importedDailySchedules.map { it.date }.distinct().size == importedDailySchedules.size) {
            "В резервной копии несколько раз указано разовое расписание на одну дату."
        }
        val invalidDailySchedule = importedDailySchedules.firstOrNull { it.validationError() != null }
        require(invalidDailySchedule == null) {
            "В резервной копии некорректное разовое расписание: ${invalidDailySchedule?.validationError()}"
        }
        val settings = JSONObject(data.toString()).apply {
            remove(KEY_SCHEDULE)
            remove(KEY_LOCAL_SCHEDULE_PLAN)
            remove(KEY_EVENTS)
            remove(KEY_DAILY_SCHEDULES)
        }
        AppSettings.validateImport(settings)
        val legacyClass = SchoolClasses.initial.first { it.id == SchoolClasses.LEGACY_CLASS_ID }
        val migratedPlan = ClassScheduleRepository.run {
            localSchedulePlan.withStableDetails(legacyClass.id)
        }
        val migratedData = ClassScheduleData(
            legacyClass,
            migratedPlan,
            importedEvents,
            importedDailySchedules,
        )
        return ParsedBackup(
            preferences = data,
            schedule = schedule,
            localSchedulePlan = migratedPlan,
            events = importedEvents,
            dailySchedules = importedDailySchedules,
            classSchedules = listOf(migratedData),
            selectedClassId = SchoolClasses.LEGACY_CLASS_ID,
            preview = BackupPreview(
                lessonCount = parsedSchedule.lessonCount,
                eventCount = importedEvents.size,
                dailyScheduleCount = importedDailySchedules.size,
                fileInfo = "Совместимый JSON · версия резервной копии $version",
            ),
        )
    }

    fun undoLastChange(context: Context): Boolean {
        val snapshot = DatabaseStore.history(context) ?: return false
        val json = JSONObject(snapshot)
        val allClassSnapshots = json.optJSONArray("classSchedules")
        if (allClassSnapshots != null) {
            for (index in 0 until allClassSnapshots.length()) {
                val item = allClassSnapshots.getJSONObject(index)
                val schoolClass = Store.schoolClasses(context)
                    .firstOrNull { it.id == item.getString("id") }
                    ?: SchoolClass(item.getString("id"), item.getString("name"), item.getInt("grade"))
                val data = DatabaseStore.parseClassSchedulePayload(
                    schoolClass,
                    item.getJSONObject("payload").toString(),
                )
                ClassScheduleRepository.save(context, data)
            }
            val selected = json.optString("selectedClassId")
            if (Store.schoolClasses(context).any { it.id == selected }) selectClass(context, selected)
        } else if (json.has("payload")) {
            val classId = json.getString("classId")
            val schoolClass = Store.schoolClasses(context).first { it.id == classId }
            ClassScheduleRepository.save(
                context,
                DatabaseStore.parseClassSchedulePayload(
                    schoolClass,
                    json.getJSONObject("payload").toString(),
                ),
            )
        } else {
            val parsed = parseSnapshot(snapshot)
            val schoolClass = Store.schoolClasses(context).first {
                it.id == SchoolClasses.LEGACY_CLASS_ID
            }
            ClassScheduleRepository.save(
                context,
                ClassScheduleData(
                    schoolClass,
                    ClassScheduleRepository.run {
                        parsed.localSchedulePlan.withStableDetails(schoolClass.id)
                    },
                    parsed.events,
                    parsed.dailySchedules,
                ),
            )
        }
        DatabaseStore.clearHistory(context)
        requestWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
        return true
    }

    private fun saveUndoSnapshot(context: Context, classId: String = selectedClassId(context)) {
        val data = ClassScheduleRepository.schedule(context, classId)
        val snapshot = JSONObject()
            .put("classId", classId)
            .put("payload", JSONObject(DatabaseStore.classSchedulePayload(data)))
        DatabaseStore.saveHistory(context, snapshot.toString())
    }

    private fun saveUndoSnapshotAll(context: Context) {
        val snapshot = JSONObject()
            .put("selectedClassId", selectedClassId(context))
            .put("classSchedules", JSONArray().apply {
                ClassScheduleRepository.schedules(context).forEach { data ->
                    put(JSONObject().apply {
                        put("id", data.schoolClass.id)
                        put("name", data.schoolClass.name)
                        put("grade", data.schoolClass.grade)
                        put("payload", JSONObject(DatabaseStore.classSchedulePayload(data)))
                    })
                }
            })
        DatabaseStore.saveHistory(context, snapshot.toString())
    }

    private data class ParsedSnapshot(
        val schedule: String,
        val events: List<CustomEvent>,
        val dailySchedules: List<DailySchedule>,
        val localSchedulePlan: LocalSchedulePlan,
    )

    private fun parseSnapshot(raw: String): ParsedSnapshot {
        val snapshot = JSONObject(raw)
        val eventArray = snapshot.getJSONArray(KEY_EVENTS)
        val scheduleArray = snapshot.getJSONArray(KEY_DAILY_SCHEDULES)
        val schedule = snapshot.getString(KEY_SCHEDULE)
        val parsedSchedule = ScheduleParser.parse(schedule)
        val localSchedulePlan = snapshot.optString(KEY_LOCAL_SCHEDULE_PLAN)
            .takeIf(String::isNotBlank)
            ?.let(DatabaseStore::parseLocalSchedulePlan)
            ?: LocalSchedulePlan.fromWeek(parsedSchedule.week)
        return ParsedSnapshot(
            schedule = schedule,
            events = (0 until eventArray.length()).map { fromJson(eventArray.getJSONObject(it)) },
            dailySchedules = (0 until scheduleArray.length()).map { dailyScheduleFromJson(scheduleArray.getJSONObject(it)) },
            localSchedulePlan = localSchedulePlan,
        )
    }
}

data class AppAppearance(
    val darkMode: Boolean = true,
    val accentIndex: Int = 0,
    val compact: Boolean = false,
    val animations: Boolean = true,
    val navigationStyle: NavigationStyle = NavigationStyle.BLURRED_TRANSPARENT,
    val themeMode: ThemeMode = ThemeMode.DARK,
) {
    companion object {
        val accents = listOf(
            0xFF2F8CFF.toInt(),
            0xFFFF8FAB.toInt(),
            0xFF73D7B3.toInt(),
            0xFFFFC078.toInt(),
            0xFFC3A6FF.toInt(),
        )
        val accentNames = listOf("Синий", "Розовый", "Мятный", "Янтарный", "Лавандовый")
    }
}

enum class NavigationStyle(val storageValue: Int) {
    BLURRED_TRANSPARENT(1),
    OPAQUE(2),
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class WidgetBackgroundType {
    DEFAULT,
    SOLID,
    GRADIENT,
    IMAGE,
    TRANSPARENT,
}

enum class GradientDirection {
    HORIZONTAL,
    VERTICAL,
    DIAGONAL,
}

data class WidgetBackground(
    val type: WidgetBackgroundType = WidgetBackgroundType.DEFAULT,
    val colorStart: Int = 0xFF111827.toInt(),
    val colorEnd: Int = 0xFF0B101B.toInt(),
    val direction: GradientDirection = GradientDirection.DIAGONAL,
    val alpha: Int = 255,
    val imageFileName: String? = null,
)

data class WidgetStyle(
    val backgroundStart: Int = 0xFF111827.toInt(),
    val backgroundEnd: Int = 0xFF0B101B.toInt(),
    val accentColor: Int = 0xFF378BFA.toInt(),
    val textScale: Float = 1.0f,
    val showLater: Boolean = true,
    val laterCount: Int = 2,
    val hideCountdownWhenNotToday: Boolean = false,
) {
    fun textColor(): Int {
        return 0xFFFFFFFF.toInt()
    }

    fun dimTextColor(): Int {
        return 0xFFA5B1C4.toInt()
    }

    companion object {
        val palettes = listOf(
            WidgetStyle(),
            WidgetStyle(0xFF14243A.toInt(), 0xFF0A1423.toInt(), 0xFF5AA2FF.toInt()),
            WidgetStyle(0xFF182333.toInt(), 0xFF0B111C.toInt(), 0xFF78B4FF.toInt()),
            WidgetStyle(0xFF172239.toInt(), 0xFF0A101D.toInt(), 0xFF4F83E8.toInt()),
        )

        val paletteNames = listOf("Графит", "Океан", "Сталь", "Индиго")
    }
}
