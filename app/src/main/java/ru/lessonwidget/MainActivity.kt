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
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.CheckBox
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : ThemedActivity() {
    private enum class DiaryTab(val title: String) {
        OVERVIEW("Оценки"),
        RESULTS("Четверти"),
        HOMEWORK("ДЗ"),
        SUBJECTS("Успеваемость"),
    }

    private enum class DiaryHomeworkFilter(val title: String) {
        ALL("Все"),
        TODAY("Сегодня"),
        UPCOMING("Предстоящие"),
        OVERDUE("Просроченные"),
        COMPLETED("Выполненные"),
    }

    private data class DiarySubjectOption(val id: Int, val name: String)

    private var currentSection = MainSection.HOME
    private var selectedScheduleDate = LocalDate.now()
    private val diaryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var diaryDataRepository: NetSchoolDataRepository
    private var diaryResult: NetSchoolDashboardResult? = null
    private var diaryProfileId: Int? = null
    private var diaryLoading = false
    private var diaryNeedsLoad = true
    private var diaryNeedsConnection = false
    private var diaryError: String? = null
    private var diaryLocalStatusError: String? = null
    private var diaryTab = DiaryTab.OVERVIEW
    private var diarySchoolYearId: Int? = null
    private var diaryTermId: Int? = null
    private var diaryGradeSubjectId: Int? = null
    private var diaryGradeType: String? = null
    private var diaryGradeNewestFirst = true
    private var diaryHomeworkFilter = DiaryHomeworkFilter.ALL
    private var diaryShowingAllGrades = false
    private var diaryGradeDetailsFromAllGrades = false
    private var diarySelectedSubjectId: Int? = null
    private var diarySelectedGrade: NetSchoolGradeEntry? = null
    private var completedHomeworkKeys: Set<String> = emptySet()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        diaryDataRepository = NetSchoolDataRepository(
            applicationContext,
            NetSchoolAuthRepository(applicationContext),
        )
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
        if (currentSection == MainSection.DIARY) diaryNeedsLoad = true
        render()
    }

    override fun onResume() {
        super.onResume()
        if (currentSection == MainSection.DIARY && diaryNeedsLoad) loadDiary()
        render()
    }

    override fun onDestroy() {
        diaryScope.cancel()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (currentSection == MainSection.DIARY &&
            (diarySelectedGrade != null || diarySelectedSubjectId != null)
        ) {
            val wasGradeDetails = diarySelectedGrade != null
            diarySelectedGrade = null
            diarySelectedSubjectId = null
            if (wasGradeDetails) {
                diaryShowingAllGrades = diaryGradeDetailsFromAllGrades
            }
            render()
            return
        }
        super.onBackPressed()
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
                    if (section == MainSection.DIARY) {
                        diaryNeedsLoad = true
                        loadDiary()
                    }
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
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                marginEnd = dp(8)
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
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            setPadding(dp(9), dp(9), dp(9), dp(9))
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
                21f,
                bold = true,
                topDp = 12,
            ),
        )
        val selectedClass = Store.schoolClasses(this).first { it.id == Store.selectedClassId(this) }
        root.addView(label("${selectedClass.name} · твой учебный день", 12f, topDp = 2)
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
        root.addView(card().apply {
            addView(navigationTile("▤", "Дневник", "Оценки, четверти и домашние задания") {
                navigate(MainSection.DIARY)
            })
        })
    }

    private fun lessonCard(
        planner: Planner,
        state: ScheduleState,
        now: LocalDateTime,
    ): LinearLayout {
        val primary = state.primary
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = GradientDrawable().apply {
                setColor(uiPrimaryContainer())
                cornerRadius = dp(16).toFloat()
            }
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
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
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        primary?.lessonNumber?.let { number ->
            top.addView(TextView(this).apply {
                text = "$number урок"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = GradientDrawable().apply {
                    setColor(Color.argb(34, 255, 255, 255))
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
        card.addView(label(title, 20f, bold = true, topDp = 6).apply {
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
                    12f,
                    topDp = 2,
                ).apply { setTextColor(Color.argb(220, 255, 255, 255)) },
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
                progressTintList = ColorStateList.valueOf(Color.WHITE)
                progressBackgroundTintList = ColorStateList.valueOf(getColor(R.color.lessonly_primary_track))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(4),
                ).apply { topMargin = dp(9) }
            })
            val progressDetails = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(4) }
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
                setTextColor(Color.WHITE)
            })
            card.addView(progressDetails)
            card.addView(label(
                durationLabel(state.remainingMinutes ?: 0L),
                12f,
                topDp = 1,
            ).apply { setTextColor(uiMutedText()) })
        }

        if (durationMinutes == null && primary != null && titleDate != null) {
            val minutesUntil = Duration.between(now, titleDate.atTime(primary.start))
                .toMinutes().coerceAtLeast(0)
            card.addView(
                label("Начнётся через ${durationLabel(minutesUntil)}", 12f, topDp = 6).apply {
                    setTextColor(Color.argb(220, 255, 255, 255))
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
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        monthRow.addView(label(monthLabel, 14f, bold = true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        monthRow.addView(scheduleAction("Сегодня") {
            selectedScheduleDate = LocalDate.now()
            render()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
        monthRow.addView(scheduleAction("›") {
            selectedScheduleDate = selectedScheduleDate.plusWeeks(1)
            render()
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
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
                setPadding(dp(2), dp(6), dp(2), dp(6))
                background = GradientDrawable().apply {
                    setColor(if (selected) uiAccent() else Color.TRANSPARENT)
                    cornerRadius = dp(11).toFloat()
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
            lessons.forEach { lesson ->
                val isCurrent = selectedDate == now.toLocalDate() &&
                    lesson.status != LessonStatus.CANCELLED &&
                    nowTime >= lesson.start && nowTime < lesson.end
                root.addView(scheduleLessonRow(lesson, isCurrent))
            }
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
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(if (isCurrent) uiPrimaryContainer() else uiSurface())
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), if (isCurrent) uiAccent() else uiOutline())
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            addView(TextView(context).apply {
                text = lesson.lessonNumber?.toString() ?: if (lesson.isEvent) "•" else "—"
                textSize = 12f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isCurrent) Color.WHITE else uiText())
                background = GradientDrawable().apply {
                    setColor(if (isCurrent) uiAccent() else uiSurfaceHigh())
                    cornerRadius = dp(11).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(10)
                }
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = lesson.displayName.removePrefix("★ ")
                    textSize = 14f
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(if (isCurrent) Color.WHITE else uiText())
                    if (isCurrent) setTypeface(typeface, Typeface.BOLD)
                })
                addView(TextView(context).apply {
                    text = lesson.timeRange
                    textSize = 11f
                    setTextColor(if (isCurrent) Color.argb(220, 255, 255, 255) else uiMutedText())
                })
                lesson.room?.takeIf(String::isNotBlank)?.let { room ->
                    addView(TextView(context).apply {
                        text = "Кабинет $room"
                        textSize = 11f
                        setTextColor(if (isCurrent) Color.argb(220, 255, 255, 255) else uiMutedText())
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
                    setTextColor(Color.WHITE)
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(dp(7), dp(4), dp(7), dp(4))
                    background = GradientDrawable().apply {
                        setColor(uiAccent())
                        cornerRadius = dp(10).toFloat()
                    }
                })
            }
        }

    private fun renderDiary(root: LinearLayout) {
        root.addView(screenHeader("Дневник", "Электронный журнал"))
        renderDiaryTabs(root)

        val result = diaryResult
        val data = result?.dashboard
        if (data == null) {
            if (diaryLoading) {
                root.addView(emptyState("↻", "Загружаем дневник", "Получаем оценки и задания из NetSchool."))
            } else if (diaryNeedsConnection) {
                root.addView(emptyState(
                    "◉",
                    "Подключи NetSchool",
                    diaryError ?: "Войди через региональный портал, чтобы открыть электронный журнал.",
                ))
                root.addView(navigationTile(
                    "◉",
                    "Подключить NetSchool",
                    "Войти в аккаунт и выбрать профиль ученика",
                ) { openDiaryConnection() })
            } else {
                root.addView(emptyState(
                    "!",
                    if (diaryError == null) "Нет данных" else "Ошибка загрузки",
                    diaryError ?: "Не удалось загрузить данные NetSchool.",
                ))
                root.addView(navigationTile(
                    "↻",
                    "Повторить загрузку",
                    "Попробовать получить данные NetSchool ещё раз",
                ) {
                    diaryNeedsLoad = true
                    loadDiary()
                    render()
                })
            }
            return
        }

        renderDiaryStatus(root, result)

        when (diaryTab) {
            DiaryTab.OVERVIEW -> {
                val selectedGrade = diarySelectedGrade
                when {
                    selectedGrade != null -> renderDiaryGradeDetails(root, selectedGrade)
                    diaryShowingAllGrades -> renderDiaryGrades(root, data)
                    else -> renderDiaryOverview(root, data)
                }
            }
            DiaryTab.RESULTS -> renderDiaryResults(root, data)
            DiaryTab.HOMEWORK -> renderDiaryHomework(root, data)
            DiaryTab.SUBJECTS -> diarySelectedSubjectId?.let {
                renderDiarySubjectDetails(root, data, it)
            } ?: renderDiarySubjects(root, data)
        }
    }

    private fun loadDiary() {
        if (diaryLoading || !::diaryDataRepository.isInitialized) return
        diaryNeedsLoad = false
        diaryLoading = true
        diaryError = null
        diaryLocalStatusError = null
        diaryScope.launch {
            try {
                val result = diaryDataRepository.loadDashboard(
                    schoolYearId = diarySchoolYearId,
                )
                diaryResult = result
                diarySchoolYearId = result.dashboard.selectedYearId
                val profileId = result.profileId ?: throw NetSchoolProfileNotSelectedException()
                diaryProfileId = profileId
                diaryTermId = diaryTermId
                    ?.takeIf { id -> result.dashboard.terms.any { it.id == id } }
                    ?: result.dashboard.selectedTermId
                completedHomeworkKeys = try {
                    diaryDataRepository.completedHomeworkKeys(profileId).also {
                        diaryLocalStatusError = null
                    }
                } catch (e: NetSchoolDataException) {
                    diaryLocalStatusError =
                        e.message ?: "Не удалось прочитать локальные отметки заданий."
                    completedHomeworkKeys
                }
                diaryNeedsConnection = false
            } catch (e: NetSchoolAuthException) {
                diaryError = e.message ?: "Не удалось загрузить данные NetSchool."
                diaryNeedsConnection = e is NetSchoolInvalidSessionException ||
                    e is NetSchoolProfileNotSelectedException
                if (diaryNeedsConnection) diaryResult = null
            } finally {
                diaryLoading = false
                if (currentSection == MainSection.DIARY) render()
            }
        }
    }

    private fun openDiaryConnection() {
        diaryNeedsLoad = true
        startActivity(Intent(this, NetSchoolActivity::class.java))
    }

    private fun renderDiaryTabs(root: LinearLayout) {
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(tabs)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        DiaryTab.entries.forEachIndexed { index, tab ->
            val selected = tab == diaryTab
            val tabView = TextView(this).apply {
                text = tab.title
                textSize = 12f
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = 1
                setTextColor(if (selected) Color.WHITE else uiMutedText())
                if (selected) setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(9), dp(7), dp(9), dp(7))
                background = GradientDrawable().apply {
                    setColor(if (selected) uiAccent() else uiSurface())
                    cornerRadius = dp(11).toFloat()
                }
                isClickable = true
                isFocusable = true
                contentDescription = tab.title
                setOnClickListener {
                    diarySelectedGrade = null
                    diarySelectedSubjectId = null
                    diaryShowingAllGrades = false
                    diaryTab = tab
                    render()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (index > 0) marginStart = dp(7)
                }
            }
            tabs.addView(tabView)
        }
        root.addView(tabScroll)
    }

    private fun renderDiaryStatus(root: LinearLayout, result: NetSchoolDashboardResult) {
        val status = when {
            diaryLoading -> "Синхронизация NetSchool…"
            result.failure is NetSchoolInvalidSessionException ->
                "Сессия истекла · показываем сохранённые данные"
            result.failure is NetSchoolNetworkException ->
                "Нет соединения · показываем сохранённые данные"
            result.failure != null -> "Ошибка NetSchool · показываем сохранённые данные"
            result.isFromCache -> "Показываем сохранённые данные"
            else -> "Подключено к NetSchool"
        }
        val statusColor = when {
            diaryLoading -> uiAccent()
            result.isFromCache -> uiWarning()
            else -> uiSuccess()
        }
        val card = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(statusColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(9)
            }
        })
        row.addView(
            label(status, 13f, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (result.failure is NetSchoolInvalidSessionException) {
            row.addView(TextView(this).apply {
                text = "Войти"
                textSize = 12f
                setTextColor(uiAccent())
                setPadding(dp(8), dp(6), dp(4), dp(6))
                isClickable = true
                isFocusable = true
                setOnClickListener { openDiaryConnection() }
            })
        }
        card.addView(row)
        card.addView(label(
            "Последняя синхронизация: ${formatSyncTime(result.updatedAt)}",
            12f,
            topDp = 4,
        ).apply { setTextColor(uiMutedText()) })
        result.warning?.let { warning ->
            card.addView(label(warning, 12f, topDp = 6).apply {
                setTextColor(uiWarning())
            })
        }
        diaryLocalStatusError?.let { error ->
            card.addView(label(error, 12f, topDp = 6).apply {
                setTextColor(uiError())
            })
        }
        root.addView(card)
    }

    private fun renderDiaryPeriodControls(root: LinearLayout, data: NetSchoolDashboard) {
        val year = data.schoolYears.firstOrNull { it.id == diarySchoolYearId }
        val term = data.terms.firstOrNull { it.id == diaryTermId }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        row.addView(periodChip(year?.name ?: "Учебный год") {
            chooseDiarySchoolYear(data)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(periodChip(term?.name ?: "Все периоды") {
            chooseDiaryTerm(data)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(6)
        })
        row.addView(diarySyncButton(), LinearLayout.LayoutParams(dp(36), dp(36)).apply {
            marginStart = dp(6)
        })
        root.addView(row)
    }

    private fun periodChip(title: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = "$title  ▾"
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(uiText())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                setColor(uiSurfaceHigh())
                cornerRadius = dp(11).toFloat()
                setStroke(dp(1), uiOutline())
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun chooseDiarySchoolYear(data: NetSchoolDashboard) {
        if (data.schoolYears.isEmpty() || diaryLoading) return
        LessonlyDialogs.selection(
            this,
            "Учебный год",
            data.schoolYears.map { it.name },
            data.schoolYears.indexOfFirst { it.id == diarySchoolYearId }.takeIf { it >= 0 },
        ) { index ->
            val yearId = data.schoolYears[index].id
            if (yearId == diarySchoolYearId) return@selection
            diarySchoolYearId = yearId
            diaryTermId = null
            diaryGradeSubjectId = null
            diaryGradeType = null
            diarySelectedSubjectId = null
            diarySelectedGrade = null
            diaryNeedsLoad = true
            loadDiary()
            render()
        }
    }

    private fun chooseDiaryTerm(data: NetSchoolDashboard) {
        val options = listOf("Все периоды") + data.terms.map { it.name }
        val selected = data.terms.indexOfFirst { it.id == diaryTermId } + 1
        LessonlyDialogs.selection(this, "Период", options, selected) { index ->
            diaryTermId = data.terms.getOrNull(index - 1)?.id
            render()
        }
    }

    private fun renderDiaryOverview(root: LinearLayout, data: NetSchoolDashboard) {
        renderDiaryPeriodControls(root, data)
        val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId }
        val subjectMarks = data.subjectGrades.mapNotNull { subject ->
            val mark = subject.termMarks.firstOrNull { it.termId == selectedTerm?.id }
            mark?.let { subject to it }
        }
        val availableAverages = subjectMarks.mapNotNull { (_, mark) ->
            mark.averageMark?.takeIf { it.isFinite() }
        }
        val overallAverage = availableAverages.takeIf { it.isNotEmpty() }
            ?.average()
            ?.let(::formatDiaryMark) ?: "—"
        val averageCard = card()
        averageCard.addView(label("Средний балл", 12f).apply { setTextColor(uiMutedText()) })
        averageCard.addView(label(overallAverage, 30f, bold = true, topDp = 2))
        averageCard.addView(label(
            selectedTerm?.name?.let { "По средним оценкам NetSchool · $it" }
                ?: "Выбери период, чтобы увидеть средний балл",
            11f,
            topDp = 1,
        ).apply { setTextColor(uiMutedText()) })
        root.addView(averageCard)

        root.addView(sectionHeading("Предметы", "Все ›") {
            diaryShowingAllGrades = false
            diarySelectedSubjectId = null
            diaryTab = DiaryTab.SUBJECTS
            render()
        })
        val subjects = diarySubjectOptions(data)
        if (subjects.isEmpty()) {
            root.addView(label("Предметов пока нет.", 12f).apply { setTextColor(uiMutedText()) })
        } else {
            val subjectCard = card()
            subjects.forEachIndexed { index, subject ->
                if (index > 0) addDivider(subjectCard)
                val mark = subjectMarks.firstOrNull { it.first.subjectId == subject.id }?.second
                val numericAverage = mark?.averageMark?.takeIf { it.isFinite() }
                val displayedMark = mark?.mark?.takeIf(String::isNotBlank)
                    ?: numericAverage?.let(::formatDiaryMark)
                    ?: "—"
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(6), 0, dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                }
                val titleRow = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                }
                titleRow.addView(label(subject.name, 13f).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, 0, dp(44), 0)
                }, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START,
                ))
                titleRow.addView(label(displayedMark, 13f, bold = true).apply {
                    setTextColor(uiText())
                    gravity = Gravity.END
                }, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END,
                ))
                row.addView(titleRow)
                if (numericAverage != null) {
                    row.addView(FrameLayout(this).apply {
                        clipChildren = true
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(3),
                        ).apply { topMargin = dp(5) }
                        addView(View(this@MainActivity).apply {
                            setBackgroundColor(uiOutline())
                        }, FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ))
                        addView(View(this@MainActivity).apply {
                            setBackgroundColor(uiAccent())
                            pivotX = 0f
                            scaleX = (numericAverage / 5.0).toFloat().coerceIn(0f, 1f)
                        }, FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ))
                    })
                }
                subjectCard.addView(row)
            }
            root.addView(subjectCard)
        }

        val recentGrades = gradesForSelectedPeriod(data).sortedByDescending(::gradeSortKey).take(4)
        root.addView(sectionHeading("Последние оценки", "Все ›") {
            diaryShowingAllGrades = true
            diarySelectedSubjectId = null
            diaryTab = DiaryTab.OVERVIEW
            diarySelectedGrade = null
            render()
        })
        if (recentGrades.isEmpty()) {
            root.addView(label(
                "Оценок за выбранный период нет.",
                12f,
            ).apply { setTextColor(uiMutedText()) })
        } else {
            val gradeCard = card()
            recentGrades.forEachIndexed { index, entry ->
                if (index > 0) addDivider(gradeCard)
                gradeCard.addView(gradeEntryRow(entry))
            }
            root.addView(gradeCard)
        }
    }

    private fun diarySyncButton(): TextView = TextView(this).apply {
        text = if (diaryLoading) "…" else "↻"
        contentDescription = if (diaryLoading) "Синхронизация" else "Синхронизировать"
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(uiAccent())
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = GradientDrawable().apply {
            setColor(uiSurfaceHigh())
            cornerRadius = dp(11).toFloat()
            setStroke(dp(1), uiOutline())
        }
        isClickable = !diaryLoading
        isFocusable = !diaryLoading
        setOnClickListener {
            if (!diaryLoading) {
                diaryNeedsLoad = true
                loadDiary()
                render()
            }
        }
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
    }

    private fun renderDiaryGrades(root: LinearLayout, data: NetSchoolDashboard) {
        root.addView(label("‹ Обзор оценок", 13f, bold = true, topDp = 4).apply {
            setTextColor(uiAccent())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                diaryShowingAllGrades = false
                render()
            }
        })
        renderDiaryPeriodControls(root, data)
        renderDiaryGradeFilters(root, data)
        var entries = gradesForSelectedPeriod(data)
        diaryGradeSubjectId?.let { subjectId ->
            entries = entries.filter { it.lesson.subjectId == subjectId }
        }
        diaryGradeType?.let { type ->
            entries = entries.filter {
                it.assignment.typeName.trim() == type
            }
        }
        entries = if (diaryGradeNewestFirst) {
            entries.sortedByDescending(::gradeSortKey)
        } else {
            entries.sortedBy(::gradeSortKey)
        }
        if (entries.isEmpty()) {
            val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId }
            val periodUnspecified = selectedTerm != null &&
                NetSchoolDiaryLogic.grades(data).any {
                    NetSchoolDiaryLogic.assignmentInTerm(it, selectedTerm) == null
                }
            if (periodUnspecified) {
                root.addView(label(
                    "NetSchool не указал период для отдельных работ. Чтобы увидеть все оценки, выбери «Все периоды».",
                    13f,
                    topDp = 8,
                ).apply { setTextColor(uiWarning()) })
            }
            root.addView(emptyState(
                "◷",
                "Оценок нет",
                if (diaryGradeSubjectId != null || diaryGradeType != null) {
                    "Измени фильтры, чтобы показать другие оценки."
                } else {
                    "За выбранный период в NetSchool нет оценок."
                },
            ))
            return
        }

        entries.groupBy { it.lesson.subjectId to it.lesson.subjectName }
            .toSortedMap(
                compareBy<Pair<Int, String>> { it.second.lowercase(Locale.forLanguageTag("ru")) }
                    .thenBy { it.first },
            )
            .forEach { (subject, subjectEntries) ->
                root.addView(sectionHeading(
                    subject.second,
                    subjectEntries.size.toString(),
                ))
                val card = card()
                subjectEntries.forEachIndexed { index, entry ->
                    if (index > 0) addDivider(card)
                    card.addView(gradeEntryRow(entry))
                }
                root.addView(card)
            }
    }

    private fun renderDiaryGradeFilters(root: LinearLayout, data: NetSchoolDashboard) {
        val filters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(filters)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        val selectedSubject = diarySubjectOptions(data)
            .firstOrNull { it.id == diaryGradeSubjectId }?.name ?: "Все предметы"
        filters.addView(filterChip(selectedSubject, diaryGradeSubjectId != null) {
            chooseGradeSubject(data)
        })
        val selectedType = diaryGradeType?.ifBlank { "Без типа" } ?: "Все типы"
        filters.addView(filterChip(selectedType, diaryGradeType != null) {
            chooseGradeType(data)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(7) })
        filters.addView(filterChip(
            if (diaryGradeNewestFirst) "Сначала новые" else "Сначала старые",
        ) {
            diaryGradeNewestFirst = !diaryGradeNewestFirst
            render()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(7) })
        root.addView(scroll)
    }

    private fun filterChip(
        title: String,
        selected: Boolean = false,
        onClick: () -> Unit,
    ): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            maxLines = 1
            setTextColor(if (selected) uiAccent() else uiText())
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = GradientDrawable().apply {
                setColor(if (selected) uiPrimaryContainer() else uiSurface())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), if (selected) uiAccent() else uiOutline())
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun chooseGradeSubject(data: NetSchoolDashboard) {
        val subjects = diarySubjectOptions(data)
        val options = listOf("Все предметы") + subjects.map { it.name }
        val selected = subjects.indexOfFirst { it.id == diaryGradeSubjectId } + 1
        LessonlyDialogs.selection(this, "Предмет", options, selected) { index ->
            diaryGradeSubjectId = subjects.getOrNull(index - 1)?.id
            render()
        }
    }

    private fun chooseGradeType(data: NetSchoolDashboard) {
        val types = NetSchoolDiaryLogic.grades(data)
            .map { it.assignment.typeName.trim() }
            .distinct()
            .sorted()
        val options = listOf("Все типы") + types.map { it.ifBlank { "Без типа" } }
        val selected = types.indexOf(diaryGradeType).let { if (it < 0) 0 else it + 1 }
        LessonlyDialogs.selection(this, "Тип работы", options, selected) { index ->
            diaryGradeType = types.getOrNull(index - 1)
            render()
        }
    }

    private fun renderDiaryResults(root: LinearLayout, data: NetSchoolDashboard) {
        renderDiaryPeriodControls(root, data)
        root.addView(label(
            "Итоги показываются только в том виде, в котором их вернул NetSchool.",
            13f,
            topDp = 8,
        ).apply { setTextColor(uiMutedText()) })
        val results = data.subjectGrades.flatMap { subject ->
            subject.termMarks
                .filter { diaryTermId == null || it.termId == diaryTermId }
                .filter { it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank() }
                .map { subject to it }
        }.groupBy { (_, mark) -> mark.termId to mark.termName }
        if (results.isEmpty()) {
            root.addView(emptyState(
                "◷",
                "Итогов нет",
                "NetSchool не предоставил официальные результаты за выбранный период.",
            ))
            return
        }
        results.entries.sortedBy { (period, _) ->
            data.terms.indexOfFirst { it.id == period.first }.let { if (it < 0) Int.MAX_VALUE else it }
        }.forEach { (period, subjectMarks) ->
            val periodName = data.terms.firstOrNull { it.id == period.first }?.name ?: period.second
            root.addView(sectionHeading(periodName))
            val card = card()
            subjectMarks.sortedBy { it.first.subjectName.lowercase(Locale.forLanguageTag("ru")) }
                .forEachIndexed { index, (subject, mark) ->
                    if (index > 0) addDivider(card)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(8), 0, dp(8))
                    }
                    row.addView(label(subject.subjectName, 14f), LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f,
                    ))
                    val officialMark = mark.mark?.takeIf(String::isNotBlank)
                    val averageMark = mark.averageMark?.takeIf { it.isFinite() }
                        ?.let(::formatDiaryMark)
                    row.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.END
                        if (officialMark == null && averageMark != null) {
                            addView(label("Средний", 11f).apply {
                                gravity = Gravity.END
                                setTextColor(uiMutedText())
                            })
                        }
                        addView(label(officialMark ?: averageMark ?: "—", 16f, bold = true).apply {
                            gravity = Gravity.END
                            setTextColor(uiAccent())
                        })
                        if (officialMark != null && averageMark != null) {
                            addView(label("Средний: $averageMark", 11f, topDp = 2).apply {
                                gravity = Gravity.END
                                setTextColor(uiMutedText())
                            })
                        }
                    }, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ))
                    card.addView(row)
                }
            root.addView(card)
        }
    }

    private fun renderDiaryHomework(root: LinearLayout, data: NetSchoolDashboard) {
        renderDiaryPeriodControls(root, data)
        root.addView(label(
            "Локальная отметка видна только на этом устройстве и не отправляется учителю.",
            12f,
            topDp = 7,
        ).apply { setTextColor(uiMutedText()) })
        renderHomeworkFilters(root)

        val allHomework = homeworkForSelectedPeriod(data)
        val today = LocalDate.now()
        val filtered = allHomework.filter { entry ->
            val key = NetSchoolDiaryLogic.homeworkKey(entry)
            val completed = key in completedHomeworkKeys
            val dueDate = homeworkDueDate(entry)
            when (diaryHomeworkFilter) {
                DiaryHomeworkFilter.ALL -> true
                DiaryHomeworkFilter.TODAY -> dueDate == today
                DiaryHomeworkFilter.UPCOMING -> !completed && dueDate?.isAfter(today) == true
                DiaryHomeworkFilter.OVERDUE -> !completed && dueDate?.isBefore(today) == true
                DiaryHomeworkFilter.COMPLETED -> completed
            }
        }.sortedWith(
            compareBy<NetSchoolHomeworkEntry> { homeworkDueDate(it) ?: LocalDate.MAX }
                .thenBy { it.lesson.date },
        )
        if (filtered.isEmpty()) {
            val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId }
            val missingPeriod = selectedTerm != null && allHomework.isEmpty() &&
                NetSchoolDiaryLogic.homework(data).any {
                    NetSchoolDiaryLogic.homeworkInTerm(it, selectedTerm) == null
                }
            if (missingPeriod) {
                root.addView(label(
                    "NetSchool не указал границы выбранного периода для заданий. Выбери «Все периоды», чтобы увидеть список за учебный год.",
                    13f,
                    topDp = 8,
                ).apply { setTextColor(uiWarning()) })
            }
            root.addView(emptyState(
                "✓",
                when (diaryHomeworkFilter) {
                    DiaryHomeworkFilter.TODAY -> "На сегодня заданий нет"
                    DiaryHomeworkFilter.UPCOMING -> "Предстоящих заданий нет"
                    DiaryHomeworkFilter.OVERDUE -> "Просроченных заданий нет"
                    DiaryHomeworkFilter.COMPLETED -> "Выполненных заданий нет"
                    DiaryHomeworkFilter.ALL -> "Домашних заданий нет"
                },
                "NetSchool не вернул задания для выбранного периода и фильтра.",
            ))
            return
        }
        filtered.groupBy { homeworkDueDate(it) }.forEach { (dueDate, entries) ->
            root.addView(sectionHeading(
                dueDate?.let(::homeworkGroupTitle) ?: "Срок не указан",
            ))
            val homeworkCard = card()
            entries.forEachIndexed { index, entry ->
                if (index > 0) addDivider(homeworkCard)
                homeworkCard.addView(homeworkEntryRow(entry, showCompletion = true))
            }
            root.addView(homeworkCard)
        }
    }

    private fun homeworkGroupTitle(date: LocalDate): String {
        val today = LocalDate.now()
        return when (date) {
            today -> "Сегодня"
            today.plusDays(1) -> "Завтра"
            else -> {
                val formatted = date.format(
                    DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")),
                ).replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }
                if (date.isBefore(today)) "Просрочено · $formatted" else formatted
            }
        }
    }

    private fun renderHomeworkFilters(root: LinearLayout) {
        val filters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(filters)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        DiaryHomeworkFilter.entries.forEachIndexed { index, filter ->
            val chip = filterChip(filter.title, filter == diaryHomeworkFilter) {
                diaryHomeworkFilter = filter
                render()
            }
            if (index == 0) {
                filters.addView(chip)
            } else {
                filters.addView(chip, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(7) })
            }
        }
        root.addView(scroll)
    }

    private fun homeworkEntryRow(
        entry: NetSchoolHomeworkEntry,
        showCompletion: Boolean,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(7), 0, dp(7))
        val subjectLine = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        subjectLine.addView(TextView(context).apply {
            text = subjectGlyph(entry.lesson.subjectName)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(uiAccent())
            background = GradientDrawable().apply {
                setColor(uiSurfaceHigh())
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                marginEnd = dp(8)
            }
        })
        subjectLine.addView(label(entry.lesson.subjectName, 14f, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val dueDate = homeworkDueDate(entry)
        subjectLine.addView(label(
            dueDate?.let { "До ${formatDiaryDate(it.toString())}" } ?: "Срок не указан",
            12f,
        ).apply { setTextColor(if (dueDate == null) uiMutedText() else uiAccent()) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        addView(subjectLine)
        addView(label(
            entry.assignment.title.ifBlank { "Домашнее задание" },
            14f,
            bold = true,
            topDp = 4,
        ))
        addView(label(
            "Урок: ${formatDiaryDate(entry.lesson.date)}",
            12f,
            topDp = 3,
        ).apply { setTextColor(uiMutedText()) })
        entry.lesson.lessonTheme.takeIf(String::isNotBlank)?.let { theme ->
            addView(label("Тема: $theme", 12f, topDp = 3).apply {
                setTextColor(uiMutedText())
            })
        }
        entry.assignment.description.takeIf(String::isNotBlank)?.let { description ->
            addView(label(description, 13f, topDp = 5))
        }
        if (showCompletion) {
            val key = NetSchoolDiaryLogic.homeworkKey(entry)
            addView(CheckBox(context).apply {
                text = "Выполнено на устройстве"
                textSize = 12f
                setTextColor(uiMutedText())
                buttonTintList = ColorStateList.valueOf(uiAccent())
                isChecked = key in completedHomeworkKeys
                setOnCheckedChangeListener { _, checked ->
                    updateHomeworkCompletion(key, checked)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(3) }
            })
        }
    }

    private fun updateHomeworkCompletion(key: String, completed: Boolean) {
        diaryScope.launch {
            try {
                val profileId = diaryProfileId
                    ?: throw NetSchoolProfileNotSelectedException()
                diaryDataRepository.setHomeworkCompleted(profileId, key, completed)
                completedHomeworkKeys = if (completed) {
                    completedHomeworkKeys + key
                } else {
                    completedHomeworkKeys - key
                }
                diaryLocalStatusError = null
                diaryError = null
            } catch (e: NetSchoolAuthException) {
                diaryLocalStatusError =
                    e.message ?: "Не удалось сохранить отметку на устройстве."
            } finally {
                render()
            }
        }
    }

    private fun gradesForSelectedPeriod(data: NetSchoolDashboard): List<NetSchoolGradeEntry> {
        val grades = NetSchoolDiaryLogic.grades(data)
        val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId } ?: return grades
        return grades.filter { NetSchoolDiaryLogic.assignmentInTerm(it, selectedTerm) == true }
    }

    private fun homeworkForSelectedPeriod(data: NetSchoolDashboard): List<NetSchoolHomeworkEntry> {
        val homework = NetSchoolDiaryLogic.homework(data)
        val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId } ?: return homework
        return homework.filter { NetSchoolDiaryLogic.homeworkInTerm(it, selectedTerm) == true }
    }

    private fun homeworkDueDate(entry: NetSchoolHomeworkEntry): LocalDate? =
        parseDiaryDate(entry.assignment.dueDate)

    private fun gradeSortKey(entry: NetSchoolGradeEntry): String =
        "${entry.lesson.date}T${entry.lesson.startTime}"

    private fun formatSyncTime(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru")))

    private fun gradeCountLabel(count: Int): String {
        val lastTwo = count % 100
        val last = count % 10
        val noun = when {
            lastTwo in 11..14 -> "оценок"
            last == 1 -> "оценка"
            last in 2..4 -> "оценки"
            else -> "оценок"
        }
        return "$count $noun"
    }

    private fun parseDiaryDate(value: String): LocalDate? = try {
        LocalDate.parse(value.take(10))
    } catch (_: java.time.format.DateTimeParseException) {
        null
    }

    private fun gradeEntryRow(entry: NetSchoolGradeEntry): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            background = RippleDrawable(
                uiAccentRipple(40),
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(10).toFloat()
                },
                null,
            )
            isClickable = true
            isFocusable = true
            setOnClickListener {
                diaryGradeDetailsFromAllGrades = diaryShowingAllGrades
                diarySelectedGrade = entry
                render()
            }
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(
                    entry.assignment.title.ifBlank { "Оценка" },
                    14f,
                    bold = true,
                ))
                val type = entry.assignment.typeName.takeIf(String::isNotBlank)
                    ?: "Тип работы не указан"
                addView(label(
                    "${entry.lesson.subjectName} · ${formatDiaryDate(entry.lesson.date)} · $type",
                    12f,
                    topDp = 3,
                ).apply { setTextColor(uiMutedText()) })
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = entry.assignment.result?.takeIf { it.isFinite() }
                    ?.let(::formatDiaryMark) ?: "—"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(uiSuccess())
                }
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    marginStart = dp(10)
                }
            })
        }

    private fun renderDiaryGradeDetails(root: LinearLayout, entry: NetSchoolGradeEntry) {
        root.addView(label(
            if (diaryGradeDetailsFromAllGrades) "‹ Все оценки" else "‹ Обзор оценок",
            13f,
            bold = true,
            topDp = 4,
        ).apply {
            setTextColor(uiAccent())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                diarySelectedGrade = null
                diaryShowingAllGrades = diaryGradeDetailsFromAllGrades
                render()
            }
        })
        root.addView(label(
            entry.assignment.title.ifBlank { "Оценка" },
            20f,
            bold = true,
            topDp = 12,
        ))
        val details = card()
        val score = entry.assignment.result?.takeIf { it.isFinite() }
            ?.let(::formatDiaryMark) ?: "—"
        details.addView(label("Оценка", 12f).apply { setTextColor(uiMutedText()) })
        details.addView(label(score, 30f, bold = true, topDp = 2))
        addDiaryDetail(details, "Предмет", entry.lesson.subjectName)
        addDiaryDetail(details, "Дата", formatDiaryDate(entry.lesson.date))
        entry.assignment.typeName.takeIf(String::isNotBlank)?.let {
            addDiaryDetail(details, "Тип работы", it)
        }
        entry.assignment.description.takeIf(String::isNotBlank)?.let {
            addDiaryDetail(details, "Описание", it)
        }
        entry.lesson.lessonTheme.takeIf(String::isNotBlank)?.let {
            addDiaryDetail(details, "Тема урока", it)
        }
        entry.lesson.teacherNames.joinToString().takeIf(String::isNotBlank)?.let {
            addDiaryDetail(details, "Учитель", it)
        }
        root.addView(details)
    }

    private fun addDiaryDetail(parent: LinearLayout, title: String, value: String) {
        parent.addView(label(title, 12f, topDp = 10).apply { setTextColor(uiMutedText()) })
        parent.addView(label(value, 14f, topDp = 2))
    }

    private fun diarySubjectOptions(data: NetSchoolDashboard): List<DiarySubjectOption> {
        val names = linkedMapOf<Int, String>()
        fun addSubject(id: Int, rawName: String) {
            if (id <= 0) return
            val name = rawName.trim().replace(Regex("\\s+"), " ")
            if (name.isBlank()) return
            val previous = names[id]
            if (previous == null || previous == "Предмет $id" && name != previous) {
                names[id] = name
            }
        }
        data.subjectGrades.forEach { addSubject(it.subjectId, it.subjectName) }
        data.lessons.forEach { addSubject(it.subjectId, it.subjectName) }
        val gradedSubjectIds = NetSchoolDiaryLogic.grades(data)
            .mapTo(mutableSetOf()) { it.lesson.subjectId }
        val officiallyGradedSubjectIds = data.subjectGrades
            .filter { subject ->
                subject.termMarks.any {
                    it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank()
                }
            }
            .mapTo(mutableSetOf()) { it.subjectId }
        return names.map { (id, name) -> DiarySubjectOption(id, name) }
            .filter { option ->
                option.name != "Предмет ${option.id}" ||
                    option.id in gradedSubjectIds || option.id in officiallyGradedSubjectIds
            }
            .sortedBy { it.name.lowercase(Locale.forLanguageTag("ru")) }
    }

    private fun renderDiarySubjects(root: LinearLayout, data: NetSchoolDashboard) {
        renderDiaryPeriodControls(root, data)
        val subjects = diarySubjectOptions(data)
        if (subjects.isEmpty()) {
            root.addView(emptyState(
                "▤",
                "Предметов нет",
                "NetSchool не вернул список предметов за этот учебный год.",
            ))
            return
        }
        val grades = gradesForSelectedPeriod(data)
        val rows = card()
        subjects.forEachIndexed { index, subject ->
            if (index > 0) addDivider(rows)
            val subjectGrades = grades.filter { it.lesson.subjectId == subject.id }
                .sortedByDescending(::gradeSortKey)
            val latest = subjectGrades.firstOrNull()
            val termMark = data.subjectGrades.firstOrNull { it.subjectId == subject.id }
                ?.termMarks?.firstOrNull { it.termId == diaryTermId }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(9), 0, dp(9))
                isClickable = true
                isFocusable = true
                background = RippleDrawable(
                    uiAccentRipple(36),
                    GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        cornerRadius = dp(10).toFloat()
                    },
                    null,
                )
                setOnClickListener {
                    diarySelectedSubjectId = subject.id
                    render()
                }
            }
            row.addView(TextView(this).apply {
                text = subjectGlyph(subject.name)
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(uiMutedText())
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                    marginEnd = dp(10)
                }
            })
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(subject.name, 14f, bold = true))
                val lastGrade = latest?.let { entry ->
                    val score = entry.assignment.result?.takeIf { it.isFinite() }
                        ?.let(::formatDiaryMark) ?: return@let null
                    "Последняя: $score · " +
                        formatDiaryDate(entry.lesson.date)
                }
                val count = gradeCountLabel(subjectGrades.size)
                addView(label(
                    listOfNotNull(lastGrade, count).joinToString(" · "),
                    12f,
                    topDp = 3,
                ).apply { setTextColor(uiMutedText()) })
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val officialMark = termMark?.mark?.takeIf(String::isNotBlank)
            val averageMark = termMark?.averageMark?.takeIf { it.isFinite() }
                ?.let(::formatDiaryMark)
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                if (officialMark == null && averageMark != null) {
                    addView(label("Средний", 10f).apply {
                        gravity = Gravity.END
                        setTextColor(uiMutedText())
                    })
                }
                addView(label(officialMark ?: averageMark ?: "—", 15f, bold = true).apply {
                    gravity = Gravity.END
                    setTextColor(uiAccent())
                })
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            rows.addView(row)
        }
        root.addView(rows)
    }

    private fun renderDiarySubjectDetails(
        root: LinearLayout,
        data: NetSchoolDashboard,
        subjectId: Int,
    ) {
        val subject = diarySubjectOptions(data).firstOrNull { it.id == subjectId }
        if (subject == null) {
            diarySelectedSubjectId = null
            root.addView(emptyState("!", "Предмет не найден", "Обнови данные дневника."))
            return
        }
        root.addView(label("‹ Все предметы", 13f, bold = true, topDp = 4).apply {
            setTextColor(uiAccent())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                diarySelectedSubjectId = null
                render()
            }
        })
        val grades = gradesForSelectedPeriod(data)
            .filter { it.lesson.subjectId == subjectId }
            .sortedByDescending(::gradeSortKey)
        val homework = homeworkForSelectedPeriod(data)
            .filter { it.lesson.subjectId == subjectId }
            .sortedBy { homeworkDueDate(it) ?: LocalDate.MAX }
        val officialResults = data.subjectGrades.firstOrNull { it.subjectId == subjectId }
            ?.termMarks.orEmpty()
            .filter { diaryTermId == null || it.termId == diaryTermId }
            .filter { it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank() }

        val selectedTerm = data.terms.firstOrNull { it.id == diaryTermId }
        val selectedMark = data.subjectGrades.firstOrNull { it.subjectId == subjectId }
            ?.termMarks?.firstOrNull { it.termId == selectedTerm?.id }
        val subjectHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(12), 0, dp(8))
        }
        subjectHeader.addView(TextView(this).apply {
            text = subjectGlyph(subject.name)
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(uiAccent())
            background = GradientDrawable().apply {
                setColor(uiPrimaryContainer())
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply {
                bottomMargin = dp(8)
            }
        })
        subjectHeader.addView(label(subject.name, 21f, bold = true).apply {
            gravity = Gravity.CENTER
        })
        val averageMark = selectedMark?.averageMark?.takeIf { it.isFinite() }
        val officialMark = selectedMark?.mark?.takeIf(String::isNotBlank)
        val displayedMark = averageMark?.let(::formatDiaryMark) ?: officialMark ?: "—"
        val markCaption = when {
            averageMark != null -> "Средний балл"
            officialMark != null -> "Итоговая оценка"
            else -> "Оценки NetSchool"
        }
        subjectHeader.addView(label(displayedMark, 28f, bold = true, topDp = 6).apply {
            gravity = Gravity.CENTER
        })
        subjectHeader.addView(label(markCaption, 12f).apply {
            gravity = Gravity.CENTER
            setTextColor(uiMutedText())
        })
        subjectHeader.addView(label(gradeCountLabel(grades.size), 11f, topDp = 2).apply {
            gravity = Gravity.CENTER
            setTextColor(uiMutedText())
        })
        root.addView(subjectHeader)
        renderDiaryPeriodControls(root, data)

        val summary = card()
        val periodDescription = selectedTerm?.name ?: "учебный год"
        summary.addView(label("$periodDescription · ${gradeCountLabel(grades.size)}", 12f)
            .apply { setTextColor(uiMutedText()) })
        val latest = grades.firstOrNull()
        if (latest != null) {
            val latestMark = latest.assignment.result?.takeIf { it.isFinite() }
                ?.let(::formatDiaryMark) ?: "—"
            summary.addView(label(
                "Последняя оценка: $latestMark · ${formatDiaryDate(latest.lesson.date)}",
                12f,
                topDp = 3,
            ).apply { setTextColor(uiMutedText()) })
        }
        root.addView(summary)

        root.addView(sectionHeading("Итоги"))
        if (officialResults.isEmpty()) {
            root.addView(label("Официальных итогов NetSchool не предоставил.", 13f)
                .apply { setTextColor(uiMutedText()) })
        } else {
            val resultsCard = card()
            officialResults.forEachIndexed { index, result ->
                if (index > 0) addDivider(resultsCard)
                val finalMark = result.mark?.takeIf(String::isNotBlank)
                val averageMark = result.averageMark?.takeIf { it.isFinite() }
                    ?.let(::formatDiaryMark)
                val markDescription = when {
                    finalMark != null && averageMark != null ->
                        "${result.termName}: $finalMark · средний $averageMark"
                    finalMark != null -> "${result.termName}: $finalMark"
                    finalMark == null && averageMark != null -> "Средний ${result.termName}: $averageMark"
                    else -> "${result.termName}: —"
                }
                resultsCard.addView(label(
                    markDescription,
                    14f,
                    topDp = if (index == 0) 0 else 8,
                ))
            }
            root.addView(resultsCard)
        }

        root.addView(sectionHeading("История оценок"))
        if (grades.isEmpty()) {
            root.addView(label("Оценок за работы пока нет.", 13f).apply {
                setTextColor(uiMutedText())
            })
        } else {
            val gradesCard = card()
            grades.forEachIndexed { index, entry ->
                if (index > 0) addDivider(gradesCard)
                gradesCard.addView(gradeEntryRow(entry))
            }
            root.addView(gradesCard)
        }

        root.addView(sectionHeading("Домашние задания"))
        val subjectHomework = homework.take(10)
        if (subjectHomework.isEmpty()) {
            root.addView(label("Домашних заданий нет.", 13f).apply {
                setTextColor(uiMutedText())
            })
        } else {
            subjectHomework.forEach { entry ->
                root.addView(card().apply {
                    addView(homeworkEntryRow(entry, showCompletion = false))
                })
            }
        }
    }

    private fun formatDiaryMark(value: Double): String =
        java.text.DecimalFormat("#.#", java.text.DecimalFormatSymbols(Locale.forLanguageTag("ru")))
            .format(value)

    private fun subjectGlyph(name: String): String {
        val normalized = name.lowercase(Locale.forLanguageTag("ru"))
        return when {
            "физ" in normalized -> "⚛"
            "математ" in normalized || "алгебр" in normalized || "геометр" in normalized -> "∑"
            "хими" in normalized -> "⚗"
            "биолог" in normalized -> "♧"
            else -> name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•"
        }
    }

    private fun formatDiaryDate(value: String): String {
        val date = try {
            LocalDate.parse(value.take(10))
        } catch (_: java.time.format.DateTimeParseException) {
            return value
        }
        return date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")))
    }

    private fun renderMore(root: LinearLayout) {
        root.addView(screenHeader("Ещё", "Инструменты и настройки"))
        root.addView(sectionHeading("Настройки"))
        val settings = card()
        settings.addView(navigationTile(
            "⚙",
            "Настройки приложения",
            "Внешний вид, виджеты, расписание, уведомления, данные и NetSchool",
        ) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(settings)

        root.addView(sectionHeading("Расписание"))
        val schedule = card()
        schedule.addView(navigationTile("↻", "Изменения расписания", "Замены и отмены на отдельные даты") {
            startActivity(Intent(this, DailyScheduleActivity::class.java))
        })
        addDivider(schedule)
        schedule.addView(navigationTile("●", "События", "Дополнительные занятия и консультации") {
            startActivity(Intent(this, EventsActivity::class.java))
        })
        root.addView(schedule)
    }

    private fun scheduleAction(title: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(uiText())
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = RippleDrawable(
                uiAccentRipple(32),
                GradientDrawable().apply {
                    setColor(uiSurface())
                    cornerRadius = dp(10).toFloat()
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
        if (section == MainSection.DIARY) {
            diaryNeedsLoad = true
            loadDiary()
        }
        render()
    }

    companion object {
        const val EXTRA_SECTION = "ru.lessonwidget.extra.MAIN_SECTION"
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.MAIN_CLASS_ID"
    }
}
