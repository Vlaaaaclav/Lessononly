package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.ZoneId

/** Обновляет виджет и уведомления после смены расписания, событий или системного времени. */
fun requestWidgetRefresh(context: Context) {
    context.sendBroadcast(
        Intent(context, LessonWidgetProvider::class.java)
            .setAction(LessonWidgetProvider.ACTION_REFRESH),
    )
}

class LessonWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id) }
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        Alarms.cancelWidgetRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.Default).launch {
                    try {
                        ReminderScheduler.scheduleNext(context)
                        val manager = AppWidgetManager.getInstance(context)
                        val ids = manager.getAppWidgetIds(
                            ComponentName(context, LessonWidgetProvider::class.java),
                        )
                        ids.forEach { id -> updateWidget(context, manager, id) }
                        if (ids.isNotEmpty()) Alarms.scheduleWidgetRefresh(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.lessonwidget.ACTION_REFRESH"

        private fun updateWidget(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val now = LocalDateTime.now()
            val planner = Store.planner(context)
            val state = planner.compute(now)
            val style = Store.widgetStyle(context)
            val options = manager.getAppWidgetOptions(appWidgetId)
            val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val appearance = Store.appAppearance(context)
            val views = RemoteViews(context.packageName, R.layout.widget_lesson)

            views.setImageViewResource(
                R.id.widget_background,
                when (style.backgroundStart to style.backgroundEnd) {
                    0xFF523A8C.toInt() to 0xFF241846.toInt() -> R.drawable.widget_bg_amethyst
                    0xFF26735E.toInt() to 0xFF123D3D.toInt() -> R.drawable.widget_bg_forest
                    0xFFAD5A3A.toInt() to 0xFF572E4A.toInt() -> R.drawable.widget_bg_sunset
                    else -> R.drawable.widget_bg
                },
            )
            views.setTextColor(R.id.widget_heading, style.dimTextColor())
            views.setTextColor(R.id.widget_lesson_name, AppAppearance.accents[appearance.accentIndex])
            views.setTextColor(R.id.widget_lesson_time, style.textColor())
            views.setTextColor(R.id.widget_countdown_label, style.dimTextColor())
            views.setTextColor(R.id.widget_countdown, style.dimTextColor())
            views.setTextColor(R.id.widget_day, style.dimTextColor())
            views.setTextColor(R.id.widget_today_status, AppAppearance.accents[appearance.accentIndex])
            views.setTextColor(R.id.widget_later_heading, style.dimTextColor())
            views.setTextColor(R.id.widget_later_first, style.textColor())
            views.setTextColor(R.id.widget_later_second, style.textColor())

            val primary = state.primary
            views.setTextViewText(
                R.id.widget_heading,
                when {
                    state.isBreak -> context.getString(R.string.widget_break_heading)
                    state.primaryIsNoLesson -> context.getString(R.string.widget_no_lesson_heading)
                    state.primaryIsCurrent -> context.getString(R.string.widget_now_heading)
                    primary != null -> context.getString(R.string.widget_next_lesson_heading)
                    else -> context.getString(R.string.widget_today_heading)
                },
            )
            views.setTextViewText(
                R.id.widget_lesson_name,
                when {
                    state.isBreak -> context.getString(R.string.widget_break_title)
                    else -> primary?.displayName ?: state.todayReasonText
                        ?: context.getString(R.string.widget_no_lessons)
                },
            )
            views.setTextViewText(
                R.id.widget_lesson_time,
                when {
                    state.isBreak -> "До ${state.phaseEnd?.let { formatTime(it.toLocalTime()) }.orEmpty()}"
                    primary != null -> primary.timeRange
                    else -> ""
                },
            )
            val primaryDate = primaryDate(planner, primary, state, now)
            val dailySchedules = Store.dailySchedules(context)
            val hasDailyChange = primaryDate != null && dailySchedules.any { it.date == primaryDate }
            val hasTodayDailyChange = SchoolCalendar.isSchoolDay(now.toLocalDate()) &&
                dailySchedules.any { it.date == now.toLocalDate() }
            views.setTextViewText(
                R.id.widget_day,
                if (hasDailyChange && primaryDate != null) {
                    "${state.dayLabel} · ${primaryDate.format(DateTimeFormatter.ofPattern("dd.MM"))}"
                } else {
                    state.dayLabel
                },
            )
            val todayStatus = listOfNotNull(
                state.todayReasonText.takeIf { primary != null },
                if (hasTodayDailyChange) "Разовое расписание сегодня" else null,
            ).joinToString(" · ")
            views.setTextViewText(R.id.widget_today_status, todayStatus)
            val showTodayStatus = todayStatus.isNotEmpty() &&
                (heightDp >= 125 || primary == null)
            views.setViewVisibility(
                R.id.widget_today_status,
                if (showTodayStatus) android.view.View.VISIBLE else android.view.View.GONE,
            )
            val isToday = primaryDate == now.toLocalDate()
            val showCountdownLabel = primary != null && heightDp >= 100 &&
                !(style.hideCountdownWhenNotToday && !isToday)
            if (showCountdownLabel) {
                views.setTextViewText(
                    R.id.widget_countdown_label,
                    context.getString(
                        when {
                            state.isBreak -> R.string.widget_countdown_until_end_of_break
                            state.primaryIsNoLesson -> R.string.widget_countdown_until_end_of_free_period
                            state.primaryIsCurrent -> R.string.widget_countdown_until_end_of_lesson
                            state.dayLabel != "Сегодня" -> R.string.widget_countdown_until_lesson
                            else -> R.string.widget_countdown_until_start_of_lesson
                        },
                    ),
                )
            }
            views.setViewVisibility(
                R.id.widget_countdown_label,
                if (showCountdownLabel) android.view.View.VISIBLE else android.view.View.GONE,
            )
            views.setViewVisibility(
                R.id.widget_countdown,
                if (showCountdownLabel) android.view.View.VISIBLE else android.view.View.GONE,
            )

            val countdownTarget = countdownTarget(planner, state, now)
            val remainingMs = Duration.between(now, countdownTarget).toMillis().coerceAtLeast(0)
            val base = SystemClock.elapsedRealtime() + remainingMs
            views.setChronometerCountDown(R.id.widget_countdown, true)
            views.setChronometer(R.id.widget_countdown, base, null, true)

            val laterCount = adaptiveLaterCount(widthDp, heightDp, style.laterCount, style.showLater)
            val laterLessons = state.later.take(laterCount)
            val hasRoomForLater = laterCount > 0
            val showLater = laterLessons.isNotEmpty() &&
                hasRoomForLater
            views.setViewVisibility(
                R.id.widget_later_block,
                if (showLater) android.view.View.VISIBLE else android.view.View.GONE,
            )
            views.setTextViewText(
                R.id.widget_later_heading,
                context.getString(R.string.widget_later_heading),
            )
            views.setTextViewText(
                R.id.widget_later_first,
                laterLessons.getOrNull(0)?.widgetText(style.dimTextColor()) ?: "",
            )
            views.setTextViewText(
                R.id.widget_later_second,
                laterLessons.getOrNull(1)?.widgetText(style.dimTextColor()) ?: "",
            )
            views.setViewVisibility(
                R.id.widget_later_second,
                if (laterLessons.size > 1) android.view.View.VISIBLE else android.view.View.GONE,
            )

            val sizeScale = when {
                widthDp < 280 || heightDp < 120 -> 0.82f
                widthDp < 340 || heightDp < 155 -> 0.9f
                widthDp >= 420 && heightDp >= 190 -> 1.05f
                else -> 1f
            }
            val scale = style.textScale * sizeScale
            val paddingDp = if (widthDp < 300 || heightDp < 125) 9 else 14
            val density = context.resources.displayMetrics.density
            views.setViewPadding(
                R.id.widget_content,
                (paddingDp * density).toInt(),
                (paddingDp * density).toInt(),
                (paddingDp * density).toInt(),
                (paddingDp * density).toInt(),
            )
            views.setTextViewTextSize(R.id.widget_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_name, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_time, android.util.TypedValue.COMPLEX_UNIT_SP, 18f * scale)
            views.setTextViewTextSize(R.id.widget_countdown_label, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
            views.setTextViewTextSize(R.id.widget_day, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_today_status, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_later_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_later_first, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_later_second, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)

            val launchIntent = Intent(context, MainActivity::class.java)
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPendingIntent)
            val dayIntent = Intent(context, DayScheduleActivity::class.java)
                .putExtra(DayScheduleActivity.EXTRA_DATE, (primaryDate ?: now.toLocalDate()).toString())
            val dayPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 10_000,
                dayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_later_block, dayPendingIntent)
            manager.updateAppWidget(appWidgetId, views)
        }

        private fun primaryDate(
            planner: Planner,
            primary: Lesson?,
            state: ScheduleState,
            now: LocalDateTime,
        ): java.time.LocalDate? {
            if (primary == null) return null
            if (state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak) {
                return now.toLocalDate()
            }
            return (0L..7L)
                .map { offset -> now.toLocalDate().plusDays(offset) to offset }
                .firstNotNullOfOrNull { (date, offset) ->
                    planner.lessonsOn(date)
                        .firstOrNull { lesson ->
                            lesson == primary && (offset > 0 || date.atTime(lesson.start).isAfter(now))
                        }
                        ?.let { date }
                }
        }

        private fun countdownTarget(
            planner: Planner,
            state: ScheduleState,
            now: LocalDateTime,
        ): LocalDateTime {
            state.phaseEnd?.let { return it }
            val primary = state.primary ?: return now.toLocalDate().plusDays(1).atStartOfDay()
            for (offset in 0..7) {
                val day = now.toLocalDate().plusDays(offset.toLong())
                val target = planner.lessonsOn(day)
                    .firstOrNull { it == primary }
                    ?.let { day.atTime(it.start) }
                if (target != null && target.isAfter(now)) return target
            }
            return now.toLocalDate().plusDays(1).atStartOfDay()
        }

        private fun Lesson.widgetText(dimColor: Int): CharSequence {
            val text = "$displayName\n$timeRange"
            return SpannableString(text).apply {
                setSpan(
                    ForegroundColorSpan(dimColor),
                    displayName.length + 1,
                    text.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
    }
}

object Alarms {
    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, LessonWidgetProvider::class.java)
            .setAction(LessonWidgetProvider.ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Ставит неточный одноразовый будильник на ближайшую границу урока или полночь. */
    fun scheduleWidgetRefresh(context: Context) {
        val next = Store.planner(context).nextRefresh(LocalDateTime.now())
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC,
            triggerAt,
            refreshIntent(context),
        )
    }

    fun cancelWidgetRefresh(context: Context) {
        alarmManager(context).cancel(refreshIntent(context))
    }
}
