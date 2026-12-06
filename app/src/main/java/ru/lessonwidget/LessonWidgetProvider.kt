package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import java.time.LocalDateTime
import java.time.ZoneId

/** Обновляет виджет после смены расписания, событий или системного времени. */
fun requestWidgetRefresh(context: Context, appWidgetId: Int? = null) {
    val intent = Intent(context, WidgetRefreshReceiver::class.java)
        .setAction(LessonWidgetProvider.ACTION_REFRESH)
    if (appWidgetId != null) {
        intent.putExtra(LessonWidgetProvider.EXTRA_APP_WIDGET_ID, appWidgetId)
    }
    context.sendBroadcast(intent)
}

abstract class TypedLessonWidgetProvider : GlanceAppWidgetReceiver() {
    protected abstract val widgetType: WidgetType

    final override val glanceAppWidget: GlanceAppWidget
        get() = LessonGlanceWidget.forType(widgetType)

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Alarms.cancelLegacyWidgetRefresh(context)
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Alarms.cancelLegacyWidgetRefresh(context)
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        if (WidgetRegistry.installedWidgets(context).isEmpty()) {
            Alarms.cancelWidgetRefresh(context)
        } else {
            Alarms.scheduleWidgetRefresh(context)
        }
    }
}

class LessonWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.SCHEDULE

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            Alarms.cancelLegacyWidgetRefresh(context)
            context.sendBroadcast(
                Intent(context, WidgetRefreshReceiver::class.java)
                    .setAction(ACTION_REFRESH)
                    .putExtra(
                        EXTRA_APP_WIDGET_ID,
                        intent.getIntExtra(EXTRA_APP_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
                    ),
            )
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_REFRESH = "ru.lessonwidget.ACTION_REFRESH"
        const val EXTRA_APP_WIDGET_ID = "ru.lessonwidget.extra.APP_WIDGET_ID"
    }
}

class CurrentLessonWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.CURRENT_LESSON
}

class NextLessonWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.NEXT_LESSON
}

class DayAgendaWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.DAY_AGENDA
}

class WeekOverviewWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.WEEK_OVERVIEW
}

class WeekScheduleWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.WEEK_SCHEDULE
}

class EventsWidgetProvider : TypedLessonWidgetProvider() {
    override val widgetType = WidgetType.EVENTS
}

object Alarms {
    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun refreshIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetRefreshReceiver::class.java)
                .setAction(LessonWidgetProvider.ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun legacyRefreshIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, LessonWidgetProvider::class.java)
                .setAction(LessonWidgetProvider.ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun cancelLegacyWidgetRefresh(context: Context) {
        alarmManager(context).cancel(legacyRefreshIntent(context))
    }

    /** Ставит будильник на ближайшее изменение состояния виджета или полночь. */
    fun scheduleWidgetRefresh(context: Context) {
        val now = LocalDateTime.now()
        val widgets = WidgetRegistry.installedWidgets(context)
        val classIds = widgets.map { (id, _) -> Store.widgetClassId(context, id) }
            .distinct()
            .ifEmpty { listOf(Store.selectedClassId(context)) }
        val style = Store.widgetStyle(context)
        val next = classIds.minOf { classId ->
            val planner = Store.planner(context, classId)
            val state = planner.compute(now)
            val hasCountdownWidget = widgets.any { (id, type) ->
                Store.widgetClassId(context, id) == classId &&
                    type in setOf(
                        WidgetType.SCHEDULE,
                        WidgetType.CURRENT_LESSON,
                        WidgetType.NEXT_LESSON,
                    )
            }
            val countdownIsVisible = state.primary != null &&
                (!style.hideCountdownWhenNotToday || state.dayLabel == "Сегодня")
            val minuteRefresh = if (hasCountdownWidget && countdownIsVisible) {
                now.withSecond(0).withNano(0).plusMinutes(1)
            } else {
                null
            }
            listOfNotNull(planner.nextRefresh(now), minuteRefresh)
                .minOrNull()
                ?: planner.nextRefresh(now)
        }
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            refreshIntent(context),
        )
    }

    fun cancelWidgetRefresh(context: Context) {
        alarmManager(context).cancel(refreshIntent(context))
        cancelLegacyWidgetRefresh(context)
    }
}
