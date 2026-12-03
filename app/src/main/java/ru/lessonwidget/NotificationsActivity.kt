package ru.lessonwidget

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class NotificationsActivity : ThemedActivity() {

    private lateinit var historyContainer: LinearLayout
    private val russian = Locale.forLanguageTag("ru")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", russian)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showScreen { root ->
            root.addView(screenHeader("Уведомления", "История уведомлений Lessonly"))
            historyContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            root.addView(historyContainer)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::historyContainer.isInitialized) renderHistory()
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        val notifications = try {
            Store.notificationHistory(this)
        } catch (error: JSONException) {
            historyContainer.addView(
                emptyState(
                    "!",
                    "Не удалось загрузить уведомления",
                    error.message ?: "История уведомлений повреждена.",
                ),
            )
            historyContainer.addView(actionButton("Сбросить историю") {
                Store.clearNotificationHistory(this)
                renderHistory()
            })
            return
        }
        if (notifications.isEmpty()) {
            historyContainer.addView(
                emptyState(
                    "●",
                    "Пока нет уведомлений",
                    "Напоминания об уроках и событиях появятся здесь.",
                ),
            )
            return
        }

        historyContainer.addView(sectionHeading("Недавние", "Очистить") { confirmClear() })
        val byDate = notifications.groupBy { notificationDate(it.timestampMillis) }
        byDate.forEach { (date, entries) ->
            historyContainer.addView(sectionHeading(dateLabel(date)))
            val dayCard = card()
            entries.forEachIndexed { index, entry ->
                if (index > 0) addDivider(dayCard)
                dayCard.addView(notificationRow(entry))
            }
            historyContainer.addView(dayCard)
        }
    }

    private fun notificationRow(notification: AppNotification): LinearLayout {
        val kind = if (notification.isEvent) "Дополнительное занятие" else "Урок"
        val time = Instant.ofEpochMilli(notification.timestampMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .format(timeFormatter)

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, dp(9))
            addView(View(context).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (notification.isEvent) uiWarning() else uiAccent())
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                }
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    marginEnd = dp(12)
                }
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = notification.title
                    textSize = 15f
                    setTextColor(uiText())
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                addView(TextView(context).apply {
                    text = "$kind · ${notification.start}–${notification.end}"
                    textSize = 12f
                    setTextColor(uiMutedText())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(3) }
                })
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = time
                textSize = 12f
                setTextColor(uiMutedText())
                gravity = Gravity.END
            })
        }
    }

    private fun notificationDate(timestampMillis: Long): LocalDate =
        Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun dateLabel(date: LocalDate): String = when (date) {
        LocalDate.now() -> "Сегодня"
        LocalDate.now().minusDays(1) -> "Вчера"
        else -> date.format(DateTimeFormatter.ofPattern("d MMMM", russian))
            .replaceFirstChar { it.titlecase(russian) }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("Очистить уведомления?")
            .setMessage("История уведомлений Lessonly будет удалена.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Очистить") { _, _ ->
                Store.clearNotificationHistory(this)
                ReminderScheduler.clearCurrentNotification(this)
                renderHistory()
            }
            .show()
    }
}
