package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/** Обновляет виджет и уведомления после смены расписания, событий или системного времени. */
fun requestWidgetRefresh(context: Context) {
    val appContext = context.applicationContext
    CoroutineScope(Dispatchers.Default).launch {
        ReminderScheduler.scheduleNext(appContext)
        LessonWidget().updateAll(appContext)
        val hasWidgets = GlanceAppWidgetManager(appContext)
            .getGlanceIds(LessonWidget::class.java)
            .isNotEmpty()
        if (hasWidgets) LessonWidgetReceiver.scheduleNextRefresh(appContext)
    }
}

class LessonWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = LessonWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleNextRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        scheduleNextRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        alarmManager(context).cancel(refreshIntent(context))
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
                        LessonWidget().updateAll(context)
                        val hasWidgets = GlanceAppWidgetManager(context)
                            .getGlanceIds(LessonWidget::class.java)
                            .isNotEmpty()
                        if (hasWidgets) scheduleNextRefresh(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.lessonwidget.ACTION_REFRESH"

        private fun alarmManager(context: Context) =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        private fun refreshIntent(context: Context): PendingIntent {
            val intent = Intent(context, LessonWidgetReceiver::class.java).setAction(ACTION_REFRESH)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /**
         * Ставит одноразовый будильник на ближайшую границу урока (+1 с, чтобы не сработать
         * чуть раньше границы). Неточный вариант: не требует разрешения на точные будильники,
         * сдвиг может быть до нескольких минут в режиме Doze.
         */
        fun scheduleNextRefresh(context: Context) {
            val next = Store.planner(context).nextRefresh(LocalDateTime.now())
            val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
            alarmManager(context).setAndAllowWhileIdle(
                AlarmManager.RTC,
                triggerAt,
                refreshIntent(context),
            )
        }
    }
}
