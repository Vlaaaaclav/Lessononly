package ru.lessonwidget.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ru.lessonwidget.AppSettings
import ru.lessonwidget.MainActivity
import ru.lessonwidget.R

class UpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (!AppSettings.boolean(applicationContext, "update_auto_check", true)) return Result.success()
        val manager = UpdateManager(applicationContext)
        return try {
            val result = manager.check(force = false)
            AppSettings.put(applicationContext, "update_last_check", java.time.Instant.now().toString())
            if (result is UpdateResult.Available) {
                val dismissed = AppSettings.string(
                    applicationContext,
                    "update_dismissed_version",
                    "",
                )
                if (dismissed != result.info.versionCode.toString()) {
                    showNotification(result.info)
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun showNotification(info: UpdateInfo) {
        val channelId = "lessonly_updates"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            channelId,
            "Обновления Lessonly",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle("Доступно обновление Lessonly")
            .setContentText("Новая версия ${info.versionName}")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(applicationContext).notify(7001, notification)
        } catch (error: SecurityException) {
            Log.w("UpdateWorker", "Notification permission is unavailable.", error)
        }
    }
}
