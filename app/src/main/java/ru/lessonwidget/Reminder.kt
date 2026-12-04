package ru.lessonwidget

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import org.json.JSONException
import java.time.LocalDateTime
import java.time.ZoneId

object ReminderScheduler {
    private const val REQUEST_CODE = 301
    private const val NOTIFICATION_ID = 302
    private const val ACTION_REMINDER = "ru.lessonwidget.ACTION_LESSON_REMINDER"
    private const val TAG = "ReminderScheduler"

    fun scheduleNext(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, LessonReminderReceiver::class.java).setAction(ACTION_REMINDER)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.cancel(pendingIntent)
        if (!Store.remindersEnabled(context)) return

        val classId = Store.selectedClassId(context)
        val schoolClass = Store.schoolClasses(context).first { it.id == classId }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val events = Store.events(context)
        val lastRelevantDay = (
            events.flatMap { event ->
                listOfNotNull(event.date, event.repeatFrom) + event.excludedDates
            } + Store.dailySchedules(context).map { it.date }
            )
            .filter { !it.isBefore(today) }
            .maxOrNull()
        val daysToSearch = maxOf(
            40L,
            lastRelevantDay?.toEpochDay()?.minus(today.toEpochDay())?.plus(1) ?: 0L,
        )
        val planner = Store.planner(context, classId)
        val next = (0L..daysToSearch)
            .asSequence()
            .flatMap { offset ->
                val date = today.plusDays(offset)
                planner.lessonsOn(date).asSequence()
                    .filter { it.status != LessonStatus.CANCELLED }
                    .map { lesson ->
                    val leadTime = if (lesson.isEvent) {
                        Store.eventReminderMinutes(context)
                    } else {
                        Store.lessonReminderMinutes(context)
                    }.toLong()
                    date.atTime(lesson.start).minusMinutes(leadTime) to lesson
                }
            }
            .filter { (trigger, _) -> trigger.isAfter(now) }
            .minByOrNull { it.first }
            ?: return

        val (triggerAt, lesson) = next
        val notificationIntent = Intent(context, LessonReminderReceiver::class.java)
            .setAction(ACTION_REMINDER)
            .putExtra(EXTRA_TITLE, lesson.displayName)
            .putExtra(EXTRA_START, formatTime(lesson.start))
            .putExtra(EXTRA_END, formatTime(lesson.end))
            .putExtra(EXTRA_IS_EVENT, lesson.isEvent)
            .putExtra(EXTRA_CLASS_ID, classId)
            .putExtra(EXTRA_CLASS_NAME, schoolClass.name)
            .putExtra(EXTRA_ROOM, lesson.room)
        val notificationPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val triggerMillis = triggerAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, notificationPendingIntent)
    }

    fun show(
        context: Context,
        title: String,
        start: String,
        end: String,
        isEvent: Boolean = false,
        className: String? = null,
        room: String? = null,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sound = Store.reminderSoundEnabled(context)
        val vibration = Store.reminderVibrationEnabled(context)
        val channelId = "lesson_reminders_${if (sound) 1 else 0}_${if (vibration) 1 else 0}"
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Напоминания об уроках", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(
                    if (sound) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
                )
                enableVibration(vibration)
                if (vibration) vibrationPattern = longArrayOf(0, 180, 90, 180)
            },
        )
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(listOfNotNull(className, title).joinToString(" · "))
                .setContentText(
                    "$start – $end" + room?.takeIf(String::isNotBlank)?.let { " · Кабинет $it" }.orEmpty(),
                )
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setSound(if (sound && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                } else null)
                .setVibrate(if (vibration && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    longArrayOf(0, 180, 90, 180)
                } else null)
                .build(),
        )
        try {
            Store.recordNotification(context, title, start, end, isEvent)
        } catch (error: JSONException) {
            Log.e(TAG, "Failed to write notification history", error)
        }
    }

    fun clearCurrentNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
    }

    internal const val EXTRA_TITLE = "title"
    internal const val EXTRA_START = "start"
    internal const val EXTRA_END = "end"
    internal const val EXTRA_IS_EVENT = "is_event"
    internal const val EXTRA_CLASS_ID = "class_id"
    internal const val EXTRA_CLASS_NAME = "class_name"
    internal const val EXTRA_ROOM = "room"
}

class LessonReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderClassId = intent.getStringExtra(ReminderScheduler.EXTRA_CLASS_ID)
        if (Store.remindersEnabled(context) &&
            (reminderClassId == null || reminderClassId == Store.selectedClassId(context))
        ) {
            val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE)
            if (title != null) {
                ReminderScheduler.show(
                    context,
                    title,
                    intent.getStringExtra(ReminderScheduler.EXTRA_START).orEmpty(),
                    intent.getStringExtra(ReminderScheduler.EXTRA_END).orEmpty(),
                    intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_EVENT, false),
                    intent.getStringExtra(ReminderScheduler.EXTRA_CLASS_NAME),
                    intent.getStringExtra(ReminderScheduler.EXTRA_ROOM),
                )
            }
        }
        ReminderScheduler.scheduleNext(context)
    }
}
