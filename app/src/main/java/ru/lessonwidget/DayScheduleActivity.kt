package ru.lessonwidget

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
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
        val classId = intent.getStringExtra(EXTRA_CLASS_ID) ?: Store.selectedClassId(this)
        val schoolClass = Store.schoolClasses(this).first { it.id == classId }
        val planner = Store.planner(this, classId)
        val now = LocalDateTime.now()
        val russian = Locale.forLanguageTag("ru")
        val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, russian)
            .replaceFirstChar { it.titlecase(russian) }
        val dateLabel = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian))
        val dailyChanges = Store.dailySchedules(this, classId).firstOrNull { it.date == date }
        val lessons = planner.lessonsOn(date)

        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    weekday,
                    "$dateLabel · ${schoolClass.name}",
                ),
            )
            val dateNavigation = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val setDate: (LocalDate) -> Unit = { selected ->
                setIntent(intent.putExtra(EXTRA_DATE, selected.toString()))
                recreate()
            }
            dateNavigation.addView(actionButton("‹") {
                setDate(date.minusDays(1))
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            dateNavigation.addView(actionButton(dateLabel) {
                DatePickerDialog(
                    this,
                    { _, year, month, day ->
                        setDate(LocalDate.of(year, month + 1, day))
                    },
                    date.year,
                    date.monthValue - 1,
                    date.dayOfMonth,
                ).show()
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            dateNavigation.addView(actionButton("›") {
                setDate(date.plusDays(1))
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            root.addView(dateNavigation)
            if (date != LocalDate.now()) {
                root.addView(actionButton("Перейти к сегодня") {
                    setDate(LocalDate.now())
                })
            }
            root.addView(actionButton("Изменить разовое расписание") {
                startActivity(
                    android.content.Intent(this, DailyScheduleActivity::class.java)
                        .putExtra(DailyScheduleActivity.EXTRA_CLASS_ID, classId),
                )
            })
            dailyChanges?.let { changes ->
                root.addView(label("Разовые изменения на этот день", 14f, bold = true, topDp = 8))
                changes.slots.forEach { slot ->
                    root.addView(
                        label(
                            "${slot.number}. ${slot.subject ?: "Урока нет"} · " +
                                "${formatTime(slot.start)}–${formatTime(slot.end)}" +
                                (slot.room?.let { " · Каб. $it" } ?: ""),
                            13f,
                            topDp = 4,
                        ).apply { setTextColor(uiMutedText()) },
                    )
                }
            }

            root.addView(sectionHeading("Расписание дня"))
            if (lessons.isEmpty() && dailyChanges == null) {
                val reason = when {
                    SchoolCalendar.breakOn(date) != null -> SchoolCalendar.breakOn(date)?.name
                    date.dayOfWeek.value >= 6 -> "Выходной"
                    else -> "На этот день занятий нет."
                }
                root.addView(
                    label(reason ?: "На этот день занятий нет.", 14f, topDp = 8)
                        .apply { setTextColor(uiMutedText()) },
                )
            } else {
                val dayCard = card()
                val classes = (lessons.map {
                    DayEntry(
                        it.start,
                        it.end,
                        it.displayName,
                        isNumberedLesson = it.isNumberedLesson,
                        number = it.lessonNumber,
                        room = it.room,
                        status = it.status,
                    )
                }).sortedBy { it.start }
                val entries = buildList {
                    var previousEnd: java.time.LocalTime? = null
                    var numberedLessonsPassed = 0
                    var lastNumberedLessonEnd: java.time.LocalTime? = null
                    val lunchAfterLesson = if (
                        date.dayOfWeek == java.time.DayOfWeek.MONDAY ||
                        date.dayOfWeek == java.time.DayOfWeek.THURSDAY
                    ) {
                        3
                    } else {
                        4
                    }
                    classes.forEach { entry ->
                        previousEnd?.takeIf { it.isBefore(entry.start) }?.let { end ->
                            val isLunchBreak = numberedLessonsPassed == lunchAfterLesson &&
                                lastNumberedLessonEnd == end && entry.isNumberedLesson
                            add(
                                DayEntry(
                                    end,
                                    entry.start,
                                    if (isLunchBreak) "Столовая · перемена" else "Перемена",
                                    isBreak = true,
                                    isLunchBreak = isLunchBreak,
                                ),
                            )
                        }
                        add(entry)
                        if (entry.isNumberedLesson && entry.status != LessonStatus.CANCELLED) {
                            numberedLessonsPassed++
                            lastNumberedLessonEnd = entry.end
                        }
                        previousEnd = maxOf(previousEnd ?: entry.end, entry.end)
                    }
                }
                entries.forEach { entry ->
                    val isCurrent = date == now.toLocalDate() &&
                        entry.status != LessonStatus.CANCELLED &&
                        now.toLocalTime() >= entry.start && now.toLocalTime() < entry.end
                    dayCard.addView(timelineRow(entry, isCurrent))
                }
                root.addView(dayCard)
            }
        }
    }

    private data class DayEntry(
        val start: java.time.LocalTime,
        val end: java.time.LocalTime,
        val title: String,
        val isBreak: Boolean = false,
        val isLunchBreak: Boolean = false,
        val isNumberedLesson: Boolean = false,
        val number: Int? = null,
        val room: String? = null,
        val status: LessonStatus = LessonStatus.SCHEDULED,
    )

    private fun timelineRow(entry: DayEntry, isCurrent: Boolean): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(7))

            val marker = TextView(this@DayScheduleActivity).apply {
                text = if (entry.isBreak) "·" else entry.number?.toString() ?: "•"
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(if (isCurrent) android.graphics.Color.WHITE else uiText())
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(
                        when {
                            isCurrent -> uiAccent()
                            entry.isBreak && !entry.isLunchBreak -> uiSurfaceHigh()
                            else -> uiPrimaryContainer()
                        },
                    )
                    cornerRadius = dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginEnd = dp(12)
                }
            }
            addView(marker)

            val details = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = "${formatTime(entry.start)}–${formatTime(entry.end)}" +
                        if (isCurrent) " · СЕЙЧАС" else ""
                    textSize = 12f
                    setTextColor(if (isCurrent) uiAccent() else uiMutedText())
                })
                addView(TextView(context).apply {
                    text = entry.title
                    textSize = 15f
                    setTextColor(if (entry.isBreak && !entry.isLunchBreak) uiMutedText() else uiText())
                    if (entry.status == LessonStatus.CANCELLED) setTextColor(uiError())
                    if (isCurrent) setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                entry.room?.takeIf(String::isNotBlank)?.let { room ->
                    addView(TextView(context).apply {
                        text = "Кабинет $room"
                        textSize = 11f
                        setTextColor(uiMutedText())
                    })
                }
                if (entry.status != LessonStatus.SCHEDULED) {
                    addView(TextView(context).apply {
                        text = if (entry.status == LessonStatus.CANCELLED) "Отменён" else "Заменён"
                        textSize = 11f
                        setTextColor(if (entry.status == LessonStatus.CANCELLED) uiError() else uiWarning())
                    })
                }
            }
            addView(
                details,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
        }

    companion object {
        const val EXTRA_DATE = "ru.lessonwidget.extra.DAY_SCHEDULE_DATE"
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.DAY_SCHEDULE_CLASS_ID"
    }
}
