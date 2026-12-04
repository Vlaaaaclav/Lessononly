package ru.lessonwidget

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : ThemedActivity() {
    private var currentSection = MainSection.HOME
    private var selectedScheduleDate = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_CLASS_ID)?.let { Store.selectClass(this, it) }
        currentSection = MainSection.entries.getOrElse(
            intent.getIntExtra(EXTRA_SECTION, MainSection.HOME.ordinal),
        ) { MainSection.HOME }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_CLASS_ID)?.let { Store.selectClass(this, it) }
        currentSection = MainSection.entries.getOrElse(
            intent.getIntExtra(EXTRA_SECTION, MainSection.HOME.ordinal),
        ) { MainSection.HOME }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val now = LocalDateTime.now()
        val planner = Store.planner(this)
        val state = planner.compute(now)
        showScreen(
            selectedSection = currentSection,
            onSectionSelected = { section ->
                if (section != currentSection) {
                    currentSection = section
                    render()
                }
            },
        ) { root ->
            when (currentSection) {
                MainSection.HOME -> renderHome(root, planner, state, now)
                MainSection.SCHEDULE -> renderSchedule(root, planner, selectedScheduleDate, now)
                MainSection.DIARY -> renderDiary(root)
                MainSection.MORE -> renderMore(root)
            }
        }
    }

    private fun renderHome(
        root: LinearLayout,
        planner: Planner,
        state: ScheduleState,
        now: LocalDateTime,
    ) {
        val russian = Locale.forLanguageTag("ru")
        val date = now.toLocalDate()
        val dateLabel = date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", russian))
            .replaceFirstChar { it.titlecase(russian) }
        val dateHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dateHeader.addView(ImageView(this).apply {
            setImageResource(R.drawable.lessonly_calendar_cap_icon)
            contentDescription = "Lessonly"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                marginEnd = dp(9)
            }
        })
        dateHeader.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label("Lessonly", 17f, bold = true))
            addView(label(dateLabel, 11f, topDp = 2).apply { setTextColor(uiMutedText()) })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        dateHeader.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_notifications)
            setColorFilter(uiText())
            background = RippleDrawable(
                uiAccentRipple(64),
                GradientDrawable().apply {
                    setColor(uiSurface())
                    cornerRadius = dp(14).toFloat()
                },
                null,
            )
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = "Уведомления"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@MainActivity, NotificationsActivity::class.java))
            }
        })
        root.addView(dateHeader)

        root.addView(
            label(
                when (now.hour) {
                    in 5..11 -> "Доброе утро"
                    in 12..17 -> "Добрый день"
                    in 18..22 -> "Добрый вечер"
                    else -> "Хорошего отдыха"
                },
                27f,
                bold = true,
                topDp = 16,
            ),
        )
        val selectedClass = Store.schoolClasses(this).first { it.id == Store.selectedClassId(this) }
        root.addView(label("${selectedClass.name} · твой учебный день", 13f, topDp = 3)
            .apply { setTextColor(uiMutedText()) })

        val hero = lessonCard(planner, state, now)
        root.addView(hero)

        Store.dailySchedules(this).firstOrNull {
            it.date == date && SchoolCalendar.isSchoolDay(date)
        }?.let {
            root.addView(
                label("Действует разовое расписание на сегодня", 13f, bold = true, topDp = 12)
                    .apply { setTextColor(uiWarning()) },
            )
        }

        val lessonsRemaining = planner.lessonsOn(date)
            .count {
                !it.isEvent && it.status != LessonStatus.CANCELLED &&
                    it.start.isAfter(now.toLocalTime())
            }
        root.addView(sectionHeading("Далее", "Все ›") { navigate(MainSection.SCHEDULE) })
        if (lessonsRemaining > 0) {
            root.addView(
                label(
                    "$lessonsRemaining ${lessonCountNoun(lessonsRemaining)} осталось сегодня",
                    12f,
                    topDp = 1,
                ).apply { setTextColor(uiMutedText()) },
            )
        }

        val upcoming = upcomingLessons(planner, state, date)
        if (upcoming.isEmpty()) {
            root.addView(emptyState(
                "✓",
                state.todayReasonText ?: "Занятий пока нет",
                "Ближайшие занятия появятся здесь, когда будет расписание.",
            ))
        } else {
            val list = card()
            upcoming.forEachIndexed { index, (lessonDate, lesson) ->
                if (index > 0) addDivider(list)
                list.addView(homeLessonRow(lesson, lessonDate, date, index == 0))
            }
            root.addView(list)
        }
    }

    private fun lessonCard(
        planner: Planner,
        state: ScheduleState,
        now: LocalDateTime,
    ): LinearLayout {
        val primary = state.primary
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(uiPrimaryContainer())
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), uiAccent())
            }
            elevation = dp(2).toFloat()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        }
        val titleDate = primary?.let { primaryDate(planner, it, now.toLocalDate()) }
        val status = when {
            state.isLunchBreak -> "Сейчас перемена"
            state.isBreak -> "Сейчас перемена"
            state.primaryIsNoLesson -> "Свободное время"
            state.primaryIsCurrent -> "Сейчас идёт"
            primary != null && titleDate == now.toLocalDate() -> "Следующий урок"
            primary != null -> "Ближайший урок"
            else -> "Нет занятий"
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = status
            textSize = 12f
            setTextColor(uiAccent())
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        primary?.lessonNumber?.let { number ->
            top.addView(TextView(this).apply {
                text = "$number урок"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(uiText())
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = GradientDrawable().apply {
                    setColor(Color.argb(42, Color.red(uiAccent()), Color.green(uiAccent()), Color.blue(uiAccent())))
                    cornerRadius = dp(12).toFloat()
                }
            })
        }
        card.addView(
            top,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        val title = when {
            state.isBreak -> "Перемена"
            state.primaryIsNoLesson -> "Свободное время"
            primary != null -> primary.displayName.removePrefix("★ ")
            else -> state.todayReasonText ?: "Занятий пока нет"
        }
        card.addView(label(title, 22f, bold = true, topDp = 8).apply {
            setTextColor(uiText())
            maxLines = 2
        })

        if (primary != null) {
            val room = primary.room?.takeIf(String::isNotBlank)?.let { " · Кабинет $it" }.orEmpty()
            card.addView(
                label(
                    when {
                        state.isBreak -> "Далее · ${primary.displayName.removePrefix("★ ")} · ${primary.timeRange}$room"
                        else -> "${primary.timeRange}$room${if (titleDate != null && titleDate != now.toLocalDate()) " · ${state.dayLabel}" else ""}"
                    },
                    13f,
                    topDp = 3,
                ).apply { setTextColor(uiMutedText()) },
            )
        }

        val durationMinutes = if (state.isBreak) {
            state.phaseDurationMinutes
        } else if (state.primaryIsCurrent && primary != null) {
            Duration.between(primary.start, primary.end).toMinutes()
        } else {
            null
        }
        if (durationMinutes != null && durationMinutes > 0) {
            val remaining = state.remainingMinutes ?: 0L
            val progress = ((durationMinutes - remaining).toFloat() / durationMinutes * 100)
                .toInt().coerceIn(0, 100)
            card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                this.progress = progress
                progressTintList = ColorStateList.valueOf(uiAccent())
                progressBackgroundTintList = ColorStateList.valueOf(getColor(R.color.lessonly_primary_track))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(5),
                ).apply { topMargin = dp(12) }
            })
            val progressDetails = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(6) }
            }
            progressDetails.addView(label(
                when {
                    state.isBreak -> "До конца перемены"
                    state.primaryIsNoLesson -> "До конца свободного времени"
                    else -> "До конца урока"
                },
                12f,
            ).apply {
                setTextColor(uiText())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            progressDetails.addView(label("$progress%", 12f, bold = true).apply {
                setTextColor(uiAccent())
            })
            card.addView(progressDetails)
            card.addView(label(
                durationLabel(state.remainingMinutes ?: 0L),
                12f,
                topDp = 2,
            ).apply { setTextColor(uiMutedText()) })
        }

        if (durationMinutes == null && primary != null && titleDate != null) {
            val minutesUntil = Duration.between(now, titleDate.atTime(primary.start))
                .toMinutes().coerceAtLeast(0)
            card.addView(
                label("Начнётся через ${durationLabel(minutesUntil)}", 12f, topDp = 8).apply {
                    setTextColor(uiMutedText())
                },
            )
        }
        return card
    }

    private fun homeLessonRow(
        lesson: Lesson,
        lessonDate: LocalDate?,
        today: LocalDate,
        emphasize: Boolean,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(8))
        addView(TextView(context).apply {
            text = lesson.lessonNumber?.toString() ?: if (lesson.isEvent) "•" else "—"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (emphasize) Color.WHITE else uiText())
            background = GradientDrawable().apply {
                setColor(if (emphasize) uiAccent() else uiSurfaceHigh())
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginEnd = dp(10)
            }
        })
        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = lesson.displayName.removePrefix("★ ")
                textSize = 14f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(uiText())
                if (emphasize) setTypeface(typeface, Typeface.BOLD)
            })
            if (lessonDate != null && lessonDate != today) {
                addView(TextView(context).apply {
                    text = lessonDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("ru"))
                        .replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }
                    textSize = 11f
                    setTextColor(uiMutedText())
                })
            }
            lesson.room?.takeIf(String::isNotBlank)?.let { room ->
                addView(TextView(context).apply {
                    text = "Кабинет $room"
                    textSize = 11f
                    setTextColor(uiMutedText())
                })
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        addView(details)
        addView(TextView(context).apply {
            text = lesson.timeRange
            textSize = 12f
            setTextColor(uiMutedText())
            gravity = Gravity.END
        })
    }

    private fun lessonCountNoun(count: Int): String {
        val lastTwo = count % 100
        val last = count % 10
        return when {
            lastTwo in 11..14 -> "уроков"
            last == 1 -> "урок"
            last in 2..4 -> "урока"
            else -> "уроков"
        }
    }

    private fun renderSchedule(
        root: LinearLayout,
        planner: Planner,
        selectedDate: LocalDate,
        now: LocalDateTime,
    ) {
        root.addView(screenHeader("Расписание", "Выбери день и посмотри занятия"))
        val selectedClass = Store.schoolClasses(this).first { it.id == Store.selectedClassId(this) }
        root.addView(navigationTile(
            "▦",
            "Класс ${selectedClass.name}",
            "Нажми, чтобы выбрать другой класс",
        ) {
            startActivity(Intent(this, ClassPickerActivity::class.java))
        })
        val russian = Locale.forLanguageTag("ru")
        val weekStart = selectedDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val monthLabel = selectedDate.format(
            java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", russian),
        ).replaceFirstChar { it.titlecase(russian) }
        val monthRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        monthRow.addView(scheduleAction("‹") {
            selectedScheduleDate = selectedScheduleDate.minusWeeks(1)
            render()
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        monthRow.addView(label(monthLabel, 16f, bold = true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        monthRow.addView(scheduleAction("Сегодня") {
            selectedScheduleDate = LocalDate.now()
            render()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        monthRow.addView(scheduleAction("›") {
            selectedScheduleDate = selectedScheduleDate.plusWeeks(1)
            render()
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(monthRow)

        val dayPicker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        for (index in 0..6) {
            val date = weekStart.plusDays(index.toLong())
            val selected = date == selectedDate
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, russian)
                .removeSuffix(".")
                .replaceFirstChar { it.titlecase(russian) }
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(8), dp(2), dp(8))
                background = GradientDrawable().apply {
                    setColor(if (selected) uiAccent() else Color.TRANSPARENT)
                    cornerRadius = dp(14).toFloat()
                }
                isClickable = true
                isFocusable = true
                contentDescription = "$weekday, ${date.dayOfMonth}"
                setOnClickListener {
                    selectedScheduleDate = date
                    render()
                }
                addView(TextView(context).apply {
                    text = weekday
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(if (selected) Color.WHITE else uiMutedText())
                })
                addView(TextView(context).apply {
                    text = date.dayOfMonth.toString()
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (selected) Color.WHITE else uiText())
                })
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(3)
                }
            }
            dayPicker.addView(chip)
        }
        root.addView(dayPicker)

        val changedSchedule = Store.dailySchedules(this).firstOrNull { it.date == selectedDate }
        changedSchedule?.let {
            root.addView(
                label("Разовое расписание на этот день", 12f, bold = true, topDp = 8)
                    .apply { setTextColor(uiWarning()) },
            )
        }

        val lessons = planner.lessonsOn(selectedDate)
        val nowTime = now.toLocalTime()
        val lessonNumberedCount = lessons.count {
            !it.isEvent && it.isNumberedLesson && it.status != LessonStatus.CANCELLED
        }
        root.addView(
            sectionHeading(
                selectedDate.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", russian))
                    .replaceFirstChar { it.titlecase(russian) },
                "$lessonNumberedCount ${lessonCountNoun(lessonNumberedCount)}",
            ),
        )
        if (lessons.isEmpty()) {
            val reason = when {
                SchoolCalendar.breakOn(selectedDate) != null -> SchoolCalendar.breakOn(selectedDate)?.name
                selectedDate.dayOfWeek.value >= 6 -> "Выходной"
                else -> "На этот день занятий нет."
            }
            root.addView(emptyState("◷", reason ?: "Занятий нет", "Выбери другой день или измени расписание."))
        } else {
            val lessonList = card()
            lessons.forEachIndexed { index, lesson ->
                if (index > 0) addDivider(lessonList)
                val isCurrent = selectedDate == now.toLocalDate() &&
                    lesson.status != LessonStatus.CANCELLED &&
                    nowTime >= lesson.start && nowTime < lesson.end
                lessonList.addView(scheduleLessonRow(lesson, isCurrent))
            }
            root.addView(lessonList)
        }

        root.addView(sectionHeading("Управление расписанием"))
        root.addView(navigationTile("◷", "Звонки и предметы", "Профили, уроки и предметы по дням") {
            startActivity(Intent(this, ScheduleProfilesActivity::class.java))
        })
        root.addView(navigationTile("↻", "Изменить расписание", "Шаблон и разовые изменения") {
            startActivity(
                Intent(this, ScheduleEditActivity::class.java)
                    .putExtra(ScheduleEditActivity.EXTRA_CLASS_ID, selectedClass.id),
            )
        })
        root.addView(navigationTile("⇄", "Копировать между классами", "Создать независимую копию недельного расписания") {
            startActivity(Intent(this, ScheduleCopyActivity::class.java))
        })
        root.addView(navigationTile("＋", "Разовые изменения", "Замены и отмены на выбранную дату") {
            startActivity(
                Intent(this, DailyScheduleActivity::class.java)
                    .putExtra(DailyScheduleActivity.EXTRA_CLASS_ID, selectedClass.id),
            )
        })
        root.addView(navigationTile("▦", "Подробно за день", "Перерывы и изменения расписания") {
            startActivity(
                Intent(this, DayScheduleActivity::class.java)
                    .putExtra(DayScheduleActivity.EXTRA_DATE, selectedDate.toString())
                    .putExtra(DayScheduleActivity.EXTRA_CLASS_ID, selectedClass.id),
            )
        })
    }

    private fun scheduleLessonRow(lesson: Lesson, isCurrent: Boolean): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(TextView(context).apply {
                text = lesson.lessonNumber?.toString() ?: if (lesson.isEvent) "•" else "—"
                textSize = 13f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isCurrent) Color.WHITE else uiText())
                background = GradientDrawable().apply {
                    setColor(if (isCurrent) uiAccent() else uiSurfaceHigh())
                    cornerRadius = dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                    marginEnd = dp(12)
                }
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = lesson.displayName.removePrefix("★ ")
                    textSize = 14f
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(if (isCurrent) uiAccent() else uiText())
                    if (isCurrent) setTypeface(typeface, Typeface.BOLD)
                })
                addView(TextView(context).apply {
                    text = lesson.timeRange
                    textSize = 11f
                    setTextColor(uiMutedText())
                })
                lesson.room?.takeIf(String::isNotBlank)?.let { room ->
                    addView(TextView(context).apply {
                        text = "Кабинет $room"
                        textSize = 11f
                        setTextColor(uiMutedText())
                    })
                }
                val status = when (lesson.status) {
                    LessonStatus.SCHEDULED -> null
                    LessonStatus.REPLACED -> "Заменён"
                    LessonStatus.CANCELLED -> "Отменён"
                }
                status?.let { value ->
                    addView(TextView(context).apply {
                        text = value
                        textSize = 11f
                        setTextColor(if (lesson.status == LessonStatus.CANCELLED) uiError() else uiWarning())
                    })
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (isCurrent) {
                addView(TextView(context).apply {
                    text = "Сейчас"
                    textSize = 10f
                    setTextColor(uiAccent())
                    setTypeface(typeface, Typeface.BOLD)
                })
            }
        }

    private fun renderDiary(root: LinearLayout) {
        root.addView(screenHeader("Дневник", "Оценки, четверти и домашние задания"))
        root.addView(navigationTile(
            "◉",
            "Подключить NetSchool",
            "Авторизация и выбор профиля ученика",
        ) {
            startActivity(Intent(this, NetSchoolActivity::class.java))
        })
        val sections = listOf("Оценки", "Четверти", "ДЗ", "Успеваемость")
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sections.forEach { title ->
            tabs.addView(TextView(this).apply {
                text = title
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(uiMutedText())
                setPadding(dp(9), dp(8), dp(9), dp(8))
                background = GradientDrawable().apply {
                    setColor(uiSurface())
                    cornerRadius = dp(12).toFloat()
                }
                isEnabled = false
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                }
            })
        }
        root.addView(tabs)
        root.addView(
            emptyState(
                "▤",
                "Электронный дневник недоступен",
                "Оценки, четверти и задания появятся после подключения источника данных. Сейчас приложение их не получает.",
            ),
        )
        root.addView(sectionHeading("Предметы"))
        root.addView(
            emptyState(
                "◉",
                "Нет данных по предметам",
                "Список и страницы предметов будут доступны, когда появятся реальные оценки.",
            ),
        )
    }

    private fun renderMore(root: LinearLayout) {
        root.addView(screenHeader("Ещё", "Инструменты и настройки"))
        root.addView(sectionHeading("Настройки"))
        val settings = card()
        settings.addView(navigationTile("◐", "Внешний вид", "Тема, цвет и размер интерфейса") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        addDivider(settings)
        settings.addView(navigationTile("▦", "Виджеты", "Размер, фон и содержимое") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        addDivider(settings)
        settings.addView(navigationTile("◖", "Напоминания", "Время, звук и вибрация") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(settings)

        root.addView(sectionHeading("Расписание"))
        val schedule = card()
        schedule.addView(navigationTile("◷", "Настройки расписания", "Звонки и предметы по дням") {
            startActivity(Intent(this, ScheduleProfilesActivity::class.java))
        })
        addDivider(schedule)
        schedule.addView(navigationTile("↻", "Изменения расписания", "Замены и отмены на отдельные даты") {
            startActivity(Intent(this, DailyScheduleActivity::class.java))
        })
        addDivider(schedule)
        schedule.addView(navigationTile("●", "События", "Дополнительные занятия и консультации") {
            startActivity(Intent(this, EventsActivity::class.java))
        })
        root.addView(schedule)

        root.addView(sectionHeading("Данные"))
        val data = card()
        data.addView(navigationTile("⇄", "Импорт и резервная копия", "Восстановить или сохранить данные") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        addDivider(data)
        data.addView(navigationTile("✎", "Обычное расписание", "Просмотреть и изменить расписание") {
            startActivity(Intent(this, ScheduleEditActivity::class.java))
        })
        root.addView(data)

        root.addView(sectionHeading("NetSchool"))
        val netschool = card()
        netschool.addView(navigationTile(
            "◉",
            "Подключение",
            "Войти в аккаунт или управлять сессией",
        ) {
            startActivity(Intent(this, NetSchoolActivity::class.java))
        })
        root.addView(netschool)
    }

    private fun scheduleAction(title: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(uiText())
            setPadding(dp(8), dp(9), dp(8), dp(9))
            background = RippleDrawable(
                uiAccentRipple(32),
                GradientDrawable().apply {
                    setColor(uiSurface())
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), uiOutline())
                },
                null,
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun lessonRow(
        title: String,
        time: String,
        secondary: String? = null,
        first: Boolean,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(if (first) 5 else 7), 0, dp(5))
        addView(View(context).apply {
            val isEvent = title.startsWith("★")
            background = GradientDrawable().apply {
                setColor(if (isEvent) uiWarning() else uiAccent())
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginEnd = dp(9)
            }
        })
        val text = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                this.text = title
                textSize = 15f
                maxLines = 2
                setTextColor(if (title.startsWith("★")) uiWarning() else uiText())
                setTypeface(typeface, Typeface.BOLD)
            })
            secondary?.let {
                addView(TextView(context).apply {
                    text = it
                    textSize = 12f
                    setTextColor(uiMutedText())
                })
            }
        }
        addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            this.text = time
            textSize = 12f
            setTextColor(uiMutedText())
            gravity = Gravity.END
        })
    }

    private fun primaryDate(planner: Planner, lesson: Lesson, from: LocalDate): LocalDate? =
        (0L..14L).map(from::plusDays).firstOrNull { planner.lessonsOn(it).contains(lesson) }

    private fun upcomingLessons(
        planner: Planner,
        state: ScheduleState,
        today: LocalDate,
    ): List<Pair<LocalDate, Lesson>> {
        val primary = state.primary
        if (primary == null) return lessonsOnNextScheduledDay(planner, today.plusDays(1))

        if (state.primaryIsNoLesson) {
            val phaseEnd = state.phaseEnd?.toLocalTime()
            val laterToday = phaseEnd?.let { end ->
                planner.lessonsOn(today).filter {
                    it.status != LessonStatus.CANCELLED && !it.start.isBefore(end)
                }
            }.orEmpty()
            if (laterToday.isNotEmpty()) return laterToday.map { today to it }
            return lessonsOnNextScheduledDay(planner, today.plusDays(1))
        }

        val primaryDate = primaryDate(planner, primary, today)
            ?: return lessonsOnNextScheduledDay(planner, today.plusDays(1))
        val sameDay = planner.lessonsOn(primaryDate)
            .dropWhile { it != primary }
            .drop(if (state.isBreak || !state.primaryIsCurrent) 0 else 1)
            .filter { it.status != LessonStatus.CANCELLED }
            .map { primaryDate to it }
        if (sameDay.isNotEmpty()) return sameDay
        return lessonsOnNextScheduledDay(planner, primaryDate.plusDays(1))
    }

    private fun lessonsOnNextScheduledDay(
        planner: Planner,
        startDate: LocalDate,
    ): List<Pair<LocalDate, Lesson>> {
        for (offset in 0L..14L) {
            val day = startDate.plusDays(offset)
            val lessons = planner.lessonsOn(day)
            if (lessons.any { it.status != LessonStatus.CANCELLED }) {
                return lessons.filter { it.status != LessonStatus.CANCELLED }.map { day to it }
            }
        }
        return emptyList()
    }

    private fun navigate(section: MainSection) {
        currentSection = section
        render()
    }

    companion object {
        const val EXTRA_SECTION = "ru.lessonwidget.extra.MAIN_SECTION"
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.MAIN_CLASS_ID"
    }
}
