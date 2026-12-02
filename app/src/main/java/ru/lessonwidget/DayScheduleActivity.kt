package ru.lessonwidget

import android.os.Bundle
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class DayScheduleActivity : ThemedActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val date = intent.getStringExtra(EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now()
        val planner = Store.planner(this)
        val now = LocalDateTime.now()
        val russian = Locale.forLanguageTag("ru")
        val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, russian)
            .replaceFirstChar { it.titlecase(russian) }
        val dateLabel = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian))
        val dailyChanges = Store.dailySchedules(this).firstOrNull { it.date == date }
        val lessons = planner.lessonsOn(date)

        showScreen { root ->
            root.addView(
                screenHeader(
                    weekday,
                    dateLabel,
                ),
            )
            dailyChanges?.let { changes ->
                root.addView(label("Разовые изменения на этот день", 14f, bold = true, topDp = 8))
                changes.slots.forEach { slot ->
                    root.addView(
                        label(
                            "${slot.number}. ${slot.subject ?: "Урока нет"} · ${formatTime(slot.start)}–${formatTime(slot.end)}",
                            13f,
                            topDp = 4,
                        ).apply { setTextColor(uiMutedText()) },
                    )
                }
            }

            root.addView(label("Расписание дня", 20f, bold = true, topDp = 18))
            if (lessons.isEmpty() && dailyChanges == null) {
                root.addView(label("На этот день занятий нет.", 14f, topDp = 8))
            } else {
                val dayCard = card()
                val entries = (lessons.map { DayEntry(it.start, it.end, it.displayName) } +
                    dailyChanges?.slots.orEmpty()
                        .filter { it.subject == null }
                        .map { DayEntry(it.start, it.end, "Урока нет") })
                    .sortedBy { it.start }
                entries.forEach { entry ->
                    val isCurrent = date == now.toLocalDate() &&
                        now.toLocalTime() >= entry.start && now.toLocalTime() < entry.end
                    dayCard.addView(
                        label(
                            "${formatTime(entry.start)}–${formatTime(entry.end)}   ${entry.title}" +
                                if (isCurrent) " · СЕЙЧАС" else "",
                            15f,
                            bold = isCurrent,
                            topDp = 7,
                        ).apply {
                            if (isCurrent) setTextColor(uiAccent())
                        },
                    )
                }
                root.addView(dayCard)
            }
        }
    }

    private data class DayEntry(
        val start: java.time.LocalTime,
        val end: java.time.LocalTime,
        val title: String,
    )

    companion object {
        const val EXTRA_DATE = "ru.lessonwidget.extra.DAY_SCHEDULE_DATE"
    }
}
