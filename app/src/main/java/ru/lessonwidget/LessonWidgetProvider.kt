package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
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
            views.setTextColor(R.id.widget_lesson_name, style.textColor())
            views.setTextColor(R.id.widget_lesson_time, style.textColor())
            views.setTextColor(R.id.widget_countdown_label, style.dimTextColor())
            views.setTextColor(R.id.widget_countdown, style.dimTextColor())
            views.setTextColor(R.id.widget_day, style.dimTextColor())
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
                    else -> primary?.displayName ?: context.getString(R.string.widget_no_lessons)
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
            views.setTextViewText(R.id.widget_day, state.dayLabel)
            val showCountdownLabel = primary != null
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

            val countdownTarget = countdownTarget(planner, state, now)
            val remainingMs = Duration.between(now, countdownTarget).toMillis().coerceAtLeast(0)
            val base = SystemClock.elapsedRealtime() + remainingMs
            views.setChronometerCountDown(R.id.widget_countdown, true)
            views.setChronometer(R.id.widget_countdown, base, null, true)

            val laterLessons = when {
                state.isBreak -> listOfNotNull(primary) + state.later
                else -> state.later
            }.take(2)
            val showLater = laterLessons.isNotEmpty() &&
                (state.isBreak || state.primaryIsNoLesson || style.showLater)
            views.setViewVisibility(
                R.id.widget_later_block,
                if (showLater) android.view.View.VISIBLE else android.view.View.GONE,
            )
            views.setTextViewText(
                R.id.widget_later_heading,
                context.getString(
                    if (state.isBreak) R.string.widget_next_lesson_heading else R.string.widget_later_heading,
                ),
            )
            views.setTextViewText(R.id.widget_later_first, laterLessons.getOrNull(0)?.widgetText().orEmpty())
            views.setTextViewText(R.id.widget_later_second, laterLessons.getOrNull(1)?.widgetText().orEmpty())
            views.setViewVisibility(
                R.id.widget_later_second,
                if (laterLessons.size > 1) android.view.View.VISIBLE else android.view.View.GONE,
            )

            val scale = style.textScale
            views.setTextViewTextSize(R.id.widget_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_name, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_time, android.util.TypedValue.COMPLEX_UNIT_SP, 18f * scale)
            views.setTextViewTextSize(R.id.widget_countdown_label, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
            views.setTextViewTextSize(R.id.widget_day, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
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
            manager.updateAppWidget(appWidgetId, views)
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

        private fun Lesson.widgetText(): String = "$displayName\n$timeRange"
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
