package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/** Updates the widget after schedule, event, or system-time changes. */
fun requestWidgetRefresh(context: Context, appWidgetId: Int? = null) {
    val intent = Intent(context, WidgetRefreshReceiver::class.java)
        .setAction(WidgetRefreshReceiver.ACTION_REFRESH)
    if (appWidgetId != null) {
        intent.putExtra(WidgetRefreshReceiver.EXTRA_APP_WIDGET_ID, appWidgetId)
    }
    context.sendBroadcast(intent)
}

private fun requestWidgetScheduling(context: Context) {
    context.sendBroadcast(
        Intent(context, WidgetRefreshReceiver::class.java)
            .setAction(WidgetRefreshReceiver.ACTION_SCHEDULE),
    )
}

class LessonWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = LessonGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        requestWidgetScheduling(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        requestWidgetScheduling(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Alarms.cancelWidgetRefresh(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { Store.deleteWidgetBackground(context, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        requestWidgetScheduling(context)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        requestWidgetRefresh(context)
    }
}

class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val shouldUpdateWidgets = shouldUpdateWidgetsForAction(intent.action) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.scheduleNext(context)
                if (shouldUpdateWidgets) {
                    updateWidgets(context, intent)
                }
                Alarms.scheduleWidgetRefresh(context)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun updateWidgets(context: Context, intent: Intent) {
        val widget = LessonGlanceWidget()
        val manager = GlanceAppWidgetManager(context)
        val requestedId = intent.getIntExtra(EXTRA_APP_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (requestedId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            widget.updateAll(context)
            return
        }
        manager.getGlanceIds(LessonGlanceWidget::class.java)
            .firstOrNull { manager.getAppWidgetId(it) == requestedId }
            ?.let { widget.update(context, it) }
    }

    companion object {
        const val ACTION_REFRESH = "ru.lessonwidget.ACTION_REFRESH"
        const val ACTION_SCHEDULE = "ru.lessonwidget.ACTION_SCHEDULE"
        const val EXTRA_APP_WIDGET_ID = "ru.lessonwidget.extra.APP_WIDGET_ID"

        internal fun shouldUpdateWidgetsForAction(action: String?): Boolean? =
            when (action) {
                ACTION_SCHEDULE -> false
                ACTION_REFRESH,
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED -> true
                else -> null
            }
    }
}

object Alarms {
    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, WidgetRefreshReceiver::class.java)
            .setAction(WidgetRefreshReceiver.ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Schedules the next lesson boundary, minute progress update, or midnight refresh. */
    fun scheduleWidgetRefresh(context: Context) {
        val now = LocalDateTime.now()
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val widgetIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, LessonWidgetProvider::class.java),
        )
        if (widgetIds.isEmpty()) {
            cancelWidgetRefresh(context)
            return
        }
        val classIds = widgetIds.map { Store.widgetClassId(context, it) }.distinct()
        val next = classIds
            .map { classId -> Store.planner(context, classId).nextRefresh(now) }
            .minOrNull()
            ?: return
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            refreshIntent(context),
        )
    }

    fun cancelWidgetRefresh(context: Context) {
        alarmManager(context).cancel(refreshIntent(context))
    }
}
