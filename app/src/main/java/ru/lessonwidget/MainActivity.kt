package ru.lessonwidget

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Главный экран: кнопки редактирования и обзор текущего расписания. */
class MainActivity : ThemedActivity() {

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val planner = Store.planner(this)
        val events = Store.events(this)
        val ru = Locale.forLanguageTag("ru")
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val state = planner.compute(now)
        val widgetStyle = Store.widgetStyle(this)
        val (heroStart, heroEnd) = widgetStyle.gradient()

        showScreen { root ->
            root.addView(screenHeader("Расписание", "Твой учебный день — под контролем"))

            val hero = card().apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(heroStart, heroEnd),
                ).apply { cornerRadius = dp(22).toFloat() }
                setPadding(dp(20), dp(18), dp(20), dp(18))
            }
            hero.addView(
                label(
                    when {
                        state.isBreak -> "СЕЙЧАС ПЕРЕМЕНА"
                        state.primaryIsNoLesson -> "СЕЙЧАС УРОКА НЕТ · ДАЛЕЕ"
                        state.primary == null -> "СЕГОДНЯ"
                        else -> "БЛИЖАЙШЕЕ"
                    },
                    11f,
                    bold = true,
                ).apply { setTextColor(0xFFDCE3F2.toInt()) },
            )
            hero.addView(
                label(
                    if (state.isBreak) {
                        "Перемена"
                    } else {
                        state.primary?.displayName ?: state.todayReasonText ?: "На сегодня нет занятий"
                    },
                    21f,
                    bold = true,
                    topDp = 8,
                ).apply {
                    setTextColor(Color.WHITE)
                },
            )
            if (state.primary != null) {
                hero.addView(
                    label(
                        if (state.isBreak) {
                            "Всего ${minutesLabel(state.phaseDurationMinutes ?: 0)} · до ${state.phaseEnd?.let { formatTime(it.toLocalTime()) }.orEmpty()}"
                        } else {
                            "${state.primary.timeRange} · ${state.dayLabel}"
                        },
                        14f,
                        topDp = 4,
                    ).apply {
                        setTextColor(0xFFDCE3F2.toInt())
                    },
                )
            }
            state.todayReasonText?.takeIf { state.primary != null }?.let { reason ->
                hero.addView(
                    label(reason, 12f, topDp = 6).apply { setTextColor(0xFFDCE3F2.toInt()) },
                )
            }
            state.remainingMinutes?.let { remaining ->
                hero.addView(
                    label(
                        if (state.isBreak) "Перемена закончится через ${minutesLabel(remaining)}"
                        else "До конца: ${minutesLabel(remaining)}",
                        13f,
                        topDp = 6,
                    ).apply { setTextColor(Color.WHITE) },
                )
            }
            if (state.primaryIsNoLesson || state.isBreak) {
                val next = if (state.isBreak) state.primary else state.later.firstOrNull()
                next?.let {
                    hero.addView(
                        label(
                            "${if (state.isBreak) "Следующий урок" else "Дальше"}: ${it.displayName} · ${it.timeRange}",
                            14f,
                            topDp = 8,
                        ).apply {
                            setTextColor(Color.WHITE)
                        },
                    )
                }
            }
            root.addView(hero)

            val firstActions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            }
            firstActions.addView(
                navigationTile("01  /  WEEK", "Обычное расписание", "Изменить учебную неделю") {
                    startActivity(Intent(this, ScheduleEditActivity::class.java))
                },
                LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                },
            )
            firstActions.addView(
                navigationTile("02  /  DAY", "На один день", "Разовые изменения") {
                    startActivity(Intent(this, DailyScheduleActivity::class.java))
                },
                LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(5)
                },
            )
            root.addView(firstActions)

            val secondActions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            }
            secondActions.addView(
                navigationTile("03  /  EXTRA", "Доп. занятия", "${events.size} в расписании") {
                    startActivity(Intent(this, EventsActivity::class.java))
                },
                LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                },
            )
            secondActions.addView(
                navigationTile("04  /  STYLE", "Настройки", "Виджет и оформление") {
                    startActivity(Intent(this, SettingsActivity::class.java))
                },
                LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(5)
                },
            )
            root.addView(secondActions)
            Store.dailySchedules(this)
                .firstOrNull { it.date == today && SchoolCalendar.isSchoolDay(today) }
                ?.let { daily ->
                val exceptionCard = card()
                exceptionCard.addView(label("ИЗМЕНЁННОЕ РАСПИСАНИЕ · СЕГОДНЯ", 11f, bold = true))
                daily.slots.forEach { slot ->
                    exceptionCard.addView(
                        label(
                            "${slot.number}. ${formatTime(slot.start)}–${formatTime(slot.end)}   ${slot.subject ?: "Урока нет"}",
                            14f,
                            topDp = 6,
                        ),
                    )
                }
                root.addView(exceptionCard)
            }
            root.addView(label("Расписание недели", 21f, bold = true, topDp = 22))

            for (offset in 0L..6L) {
                val date = today.plusDays(offset)
                val day = date.dayOfWeek
                val lessons = planner.lessonsOn(date)
                if (lessons.isEmpty()) continue
                val dayCard = card()
                dayCard.addView(
                    label(
                        "${if (offset == 0L) "Сегодня · " else ""}${day.getDisplayName(TextStyle.FULL_STANDALONE, ru).replaceFirstChar { it.titlecase(ru) }}",
                        16f,
                        bold = true,
                    ),
                )
                var previousEnd: LocalTime? = null
                lessons.forEach { lesson ->
                    previousEnd?.takeIf { it.isBefore(lesson.start) }?.let { end ->
                        val breakStart = date.atTime(end)
                        val breakEnd = date.atTime(lesson.start)
                        val minutes = Duration.between(breakStart, breakEnd).toMinutes()
                        dayCard.addView(
                            label(
                                "Перемена · ${minutesLabel(minutes)}  (${formatTime(end)}–${formatTime(lesson.start)})",
                                12f,
                                topDp = 8,
                            ).apply { setTextColor(uiAccent()) },
                        )
                    }
                    val isCurrent = offset == 0L && now >= date.atTime(lesson.start) && now < date.atTime(lesson.end)
                    dayCard.addView(
                        label(
                            "${formatTime(lesson.start)}–${formatTime(lesson.end)}   ${lesson.displayName}${if (isCurrent) " · СЕЙЧАС" else ""}",
                            14f,
                            bold = isCurrent,
                            topDp = 6,
                        ),
                    )
                    previousEnd = maxOf(previousEnd ?: lesson.end, lesson.end)
                }
                root.addView(dayCard)
            }
        }
    }
}
