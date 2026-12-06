package ru.lessonwidget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WidgetRefreshReceiver : BroadcastReceiver() {
    private val errorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Widget refresh failed.", error)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            LessonWidgetProvider.ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> Unit
            else -> return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default + errorHandler).launch {
            try {
                ReminderScheduler.scheduleNext(context)
                val widgets = WidgetRegistry.installedWidgets(context)
                val ids = widgets.map { it.first }
                val requestedId = intent.getIntExtra(
                    LessonWidgetProvider.EXTRA_APP_WIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                if (requestedId in ids) {
                    LessonGlanceWidget.refresh(context, requestedId)
                } else {
                    widgets.forEach { (id, _) -> LessonGlanceWidget.refresh(context, id) }
                }
                if (ids.isNotEmpty()) Alarms.scheduleWidgetRefresh(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "WidgetRefresh"
    }
}
