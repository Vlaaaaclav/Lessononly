package ru.lessonwidget

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/** Свои события (консультации и т. п.): разовые на дату или еженедельные. */
class EventsActivity : ThemedActivity() {

    private val ru: Locale = Locale.forLanguageTag("ru")
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private lateinit var listContainer: LinearLayout
    private lateinit var editor: LinearLayout
    private lateinit var addEventButton: Button
    private lateinit var titleInput: EditText
    private lateinit var dateButton: Button
    private lateinit var startButton: Button
    private lateinit var endButton: Button
    private lateinit var saveButton: Button
    private lateinit var repeatFrequency: LessonlySelectionField
    private lateinit var weekdayChecks: Map<DayOfWeek, CheckBox>
    private lateinit var repeatUntilButton: Button
    private lateinit var excludedDatesInput: EditText
    private var editingEventId: String? = null

    private var date: LocalDate = LocalDate.now()
    private var repeatUntil: LocalDate? = null
    private var start: LocalTime = LocalTime.of(15, 0)
    private var end: LocalTime = LocalTime.of(15, 40)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val schoolClass = Store.schoolClasses(this).first { it.id == Store.selectedClassId(this) }

        showScreen { root ->
            root.addView(
                screenHeader(
                    "Дополнительные занятия",
                    "Класс ${schoolClass.name} · события и консультации по датам",
                ) { finish() },
            )

            listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            root.addView(listContainer)

            editor = card().apply { visibility = View.GONE }
            editor.addView(label("Дополнительное занятие", 15f, bold = true))

            titleInput = inputField("Название, например «Консультация по алгебре»", multiline = true)
                .apply { minLines = 1 }
            editor.addView(titleInput)

            dateButton = actionButton("") { pickDate() }
            startButton = actionButton("") { pickTime(isStart = true) }
            endButton = actionButton("") { pickTime(isStart = false) }
            editor.addView(dateButton)
            editor.addView(startButton)
            editor.addView(endButton)

            editor.addView(label("Повторение", 13f, topDp = 8))
            repeatFrequency = LessonlyDialogs.selectionField(
                this,
                "Повторение",
                repeatFrequencyOptions,
                ONCE_REPEAT_INDEX,
            ) { updateRepeatControls(it) }
            editor.addView(repeatFrequency)
            weekdayChecks = DayOfWeek.entries.associateWith { day ->
                CheckBox(this).apply {
                    text = day.getDisplayName(TextStyle.FULL_STANDALONE, ru)
                    visibility = android.view.View.GONE
                    buttonTintList = ColorStateList.valueOf(uiAccent())
                }.also(editor::addView)
            }
            repeatUntilButton = actionButton("Без даты окончания") { pickRepeatUntil() }.apply {
                visibility = android.view.View.GONE
            }
            editor.addView(repeatUntilButton)
            excludedDatesInput = inputField(
                "Исключить даты: 08.12.2026, 15.12.2026",
                multiline = true,
            ).apply {
                visibility = android.view.View.GONE
            }
            editor.addView(excludedDatesInput)

            saveButton = actionButton("Добавить занятие") { saveEvent() }
            editor.addView(saveButton)
            addEventButton = actionButton("＋ Добавить событие") {
                setEditorExpanded(editor.visibility != View.VISIBLE)
            }.apply {
                setTextColor(android.graphics.Color.WHITE)
                background = android.graphics.drawable.RippleDrawable(
                    uiAccentRipple(80),
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(uiAccent())
                        cornerRadius = dp(13).toFloat()
                    },
                    null,
                )
            }
            root.addView(addEventButton)
            root.addView(editor)
        }

        updateRepeatControls(repeatFrequency.selectedIndex)
        updateButtons()
        renderList()
    }

    private fun updateRepeatControls(position: Int) {
        weekdayChecks.values.forEach {
            it.visibility = if (position == WEEKLY_REPEAT_INDEX) View.VISIBLE else View.GONE
        }
        repeatUntilButton.visibility = if (position == ONCE_REPEAT_INDEX) View.GONE else View.VISIBLE
        excludedDatesInput.visibility = if (position == ONCE_REPEAT_INDEX) View.GONE else View.VISIBLE
    }

    private fun setEditorExpanded(expanded: Boolean) {
        editor.visibility = if (expanded) View.VISIBLE else View.GONE
        addEventButton.text = if (expanded) "Скрыть форму" else "＋ Добавить событие"
        if (expanded) {
            editor.post {
                editor.requestRectangleOnScreen(
                    android.graphics.Rect(0, 0, editor.width, editor.height),
                    true,
                )
            }
        }
    }

    private fun setRepeatFrequency(position: Int) {
        repeatFrequency.updateOptions(repeatFrequencyOptions, position)
        updateRepeatControls(position)
    }

    private fun updateButtons() {
        dateButton.text = getString(R.string.event_date, date.format(dateFormat), weekdayName(date))
        startButton.text = getString(R.string.event_start, formatTime(start))
        endButton.text = getString(R.string.event_end, formatTime(end))
    }

    private fun weekdayName(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, ru)

    private fun pickDate() {
        LessonlyDialogs.datePicker(
            this,
            "Дата события",
            date,
        ) { selected ->
                date = selected
                updateButtons()
        }
    }

    private fun pickTime(isStart: Boolean) {
        val initial = if (isStart) start else end
        LessonlyDialogs.timePicker(
            this,
            if (isStart) "Начало события" else "Конец события",
            initial,
        ) { selected ->
                if (isStart) start = selected else end = selected
                updateButtons()
        }
    }

    private fun pickRepeatUntil() {
        val initial = repeatUntil ?: date.plusMonths(1)
        LessonlyDialogs.datePicker(
            this,
            "Повторять до",
            initial,
        ) { selected ->
                repeatUntil = selected
                updateRepeatUntilButton()
        }
    }

    private fun updateRepeatUntilButton() {
        repeatUntilButton.text = repeatUntil?.let {
            "Повторять до ${it.format(dateFormat)}"
        } ?: "Без даты окончания"
    }

    private fun saveEvent() {
        val title = titleInput.text.toString().trim()
        if (title.isEmpty()) {
            Toast.makeText(this, "Введи название", Toast.LENGTH_SHORT).show()
            return
        }
        if (!end.isAfter(start)) {
            Toast.makeText(this, "Конец должен быть позже начала", Toast.LENGTH_SHORT).show()
            return
        }
        val frequency = when (repeatFrequency.selectedIndex) {
            DAILY_REPEAT_INDEX -> EventRepeatFrequency.DAILY
            WEEKLY_REPEAT_INDEX -> EventRepeatFrequency.WEEKLY
            MONTHLY_REPEAT_INDEX -> EventRepeatFrequency.MONTHLY
            else -> EventRepeatFrequency.ONCE
        }
        val selectedWeekdays = weekdayChecks.filterValues { it.isChecked }.keys
        if (frequency == EventRepeatFrequency.WEEKLY && selectedWeekdays.isEmpty()) {
            Toast.makeText(this, "Выбери хотя бы один день недели", Toast.LENGTH_SHORT).show()
            return
        }
        val excludedDates = try {
            excludedDatesInput.text.toString()
                .split(',', ';', '\n')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .map { LocalDate.parse(it, dateFormat) }
                .toSet()
        } catch (_: java.time.format.DateTimeParseException) {
            Toast.makeText(this, "Проверь формат исключений: дд.мм.гггг", Toast.LENGTH_SHORT).show()
            return
        }
        val event = CustomEvent(
            id = editingEventId ?: UUID.randomUUID().toString(),
            title = title,
            start = start,
            end = end,
            date = date.takeIf { frequency == EventRepeatFrequency.ONCE },
            weekday = if (frequency == EventRepeatFrequency.WEEKLY) selectedWeekdays.first() else null,
            repeatFrequency = frequency,
            repeatWeekdays = selectedWeekdays,
            repeatFrom = date.takeUnless { frequency == EventRepeatFrequency.ONCE },
            repeatUntil = repeatUntil.takeUnless { frequency == EventRepeatFrequency.ONCE },
            excludedDates = excludedDates,
        )
        event.validationError()?.let { message ->
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            return
        }
        val events = Store.events(this)
        val updated = if (editingEventId == null) {
            events + event
        } else {
            events.map { if (it.id == editingEventId) event else it }
        }
        val conflicts = ScheduleConflictValidator.findConflicts(
            Store.scheduleWeek(this),
            updated,
            Store.dailySchedules(this),
        )
        if (conflicts.isNotEmpty()) {
            LessonlyDialogs.confirm(
                this,
                "Есть пересечение по времени",
                ScheduleConflictValidator.describe(conflicts),
                "Сохранить",
                "Проверить",
            ) {
                persistEvents(updated)
            }
            return
        }
        persistEvents(updated)
    }

    private fun persistEvents(events: List<CustomEvent>) {
        Store.saveEvents(this, events)
        requestWidgetRefresh(this)
        titleInput.setText("")
        editingEventId = null
        repeatUntil = null
        excludedDatesInput.setText("")
        setRepeatFrequency(ONCE_REPEAT_INDEX)
        saveButton.text = "Добавить занятие"
        setEditorExpanded(false)
        renderList()
    }

    private fun editEvent(event: CustomEvent) {
        setEditorExpanded(true)
        editingEventId = event.id
        titleInput.setText(event.title)
        date = event.date ?: event.repeatFrom ?: event.weekday?.let {
            LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(it))
        } ?: LocalDate.now()
        start = event.start
        end = event.end
        repeatUntil = event.repeatUntil
        setRepeatFrequency(
            when (event.repeatFrequency) {
                EventRepeatFrequency.ONCE -> ONCE_REPEAT_INDEX
                EventRepeatFrequency.DAILY -> DAILY_REPEAT_INDEX
                EventRepeatFrequency.WEEKLY -> WEEKLY_REPEAT_INDEX
                EventRepeatFrequency.MONTHLY -> MONTHLY_REPEAT_INDEX
            },
        )
        weekdayChecks.forEach { (day, checkbox) ->
            checkbox.isChecked = day in event.repeatWeekdays ||
                (event.repeatWeekdays.isEmpty() && day == event.weekday)
        }
        excludedDatesInput.setText(event.excludedDates.sorted().joinToString(", ") { it.format(dateFormat) })
        updateRepeatUntilButton()
        saveButton.text = "Сохранить изменения"
        updateButtons()
        titleInput.requestFocus()
    }

    private fun deleteEvent(id: String) {
        Store.saveEvents(this, Store.events(this).filter { it.id != id })
        requestWidgetRefresh(this)
        if (editingEventId == id) {
            editingEventId = null
            titleInput.setText("")
            repeatUntil = null
            setRepeatFrequency(ONCE_REPEAT_INDEX)
            excludedDatesInput.setText("")
            saveButton.text = "Добавить занятие"
            setEditorExpanded(false)
        }
        renderList()
    }

    private fun describe(e: CustomEvent): String {
        val time = "${formatTime(e.start)} – ${formatTime(e.end)}"
        val repeatStart = e.repeatFrom?.format(dateFormat) ?: "без ограничения по началу"
        val recurrence = when (e.repeatFrequency) {
            EventRepeatFrequency.ONCE -> "${e.date!!.format(dateFormat)} (${weekdayName(e.date)})"
            EventRepeatFrequency.DAILY -> "ежедневно с $repeatStart"
            EventRepeatFrequency.WEEKLY -> {
                val days = e.repeatWeekdays.ifEmpty { setOfNotNull(e.weekday) }
                    .sortedBy { it.value }
                    .joinToString(", ") { it.getDisplayName(TextStyle.FULL_STANDALONE, ru) }
                "по дням: $days, с $repeatStart"
            }
            EventRepeatFrequency.MONTHLY -> "ежемесячно с $repeatStart"
        }
        val until = e.repeatUntil?.let { " до ${it.format(dateFormat)}" }.orEmpty()
        val exclusions = if (e.excludedDates.isEmpty()) "" else
            " · кроме ${e.excludedDates.sorted().joinToString { it.format(dateFormat) }}"
        return "$recurrence$until · $time$exclusions"
    }

    private fun renderList() {
        listContainer.removeAllViews()
        val events = Store.events(this).sortedWith(
            compareBy<CustomEvent>(
                { it.date == null },
                { it.date ?: LocalDate.MAX },
                { it.weekday?.value ?: 0 },
                { it.start },
            ),
        )
        if (events.isEmpty()) {
            listContainer.addView(
                emptyState(
                    "●",
                    "Событий пока нет",
                    "Добавь занятие ниже — оно появится в расписании по дате.",
                ),
            )
            return
        }

        val today = LocalDate.now()
        val nowTime = LocalTime.now()
        val upcoming = (0L..60L).asSequence()
            .map(today::plusDays)
            .flatMap { day ->
                events.asSequence()
                    .filter { it.occursOn(day) && (day != today || it.end.isAfter(nowTime)) }
                    .map { day to it }
            }
            .take(24)
            .toList()

        if (upcoming.isEmpty()) {
            listContainer.addView(
                emptyState("●", "Ближайших событий нет", "Добавленные события будут сгруппированы по дате."),
            )
        } else {
            val russian = Locale.forLanguageTag("ru")
            upcoming.groupBy { it.first }.forEach { (day, entries) ->
                val heading = when (day) {
                    today -> "Сегодня"
                    today.plusDays(1) -> "Завтра"
                    else -> day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", russian))
                        .replaceFirstChar { it.titlecase(russian) }
                }
                listContainer.addView(sectionHeading(heading))
                entries.forEach { (eventDate, event) ->
                    listContainer.addView(eventTimelineRow(eventDate, event, today))
                }
            }
        }

        val pastEvents = events.filter { event ->
            event.repeatFrequency == EventRepeatFrequency.ONCE &&
                event.date != null && event.date.isBefore(today)
        }
        if (pastEvents.isNotEmpty()) {
            listContainer.addView(sectionHeading("Прошедшие события"))
            val pastRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            pastEvents.forEachIndexed { index, event ->
                if (index > 0) addDivider(pastRows)
                pastRows.addView(eventManagementRow(event))
            }
            listContainer.addView(pastRows)
        }

        val listedIds = upcoming.mapTo(mutableSetOf()) { it.second.id } +
            pastEvents.map { it.id }
        val otherEvents = events.filter { it.id !in listedIds }
        if (otherEvents.isNotEmpty()) {
            listContainer.addView(sectionHeading("Другие события"))
            val otherRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            otherEvents.forEachIndexed { index, event ->
                if (index > 0) addDivider(otherRows)
                otherRows.addView(eventManagementRow(event))
            }
            listContainer.addView(otherRows)
        }
    }

    private fun eventTimelineRow(
        eventDate: LocalDate,
        event: CustomEvent,
        today: LocalDate,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.TOP
        setPadding(0, dp(8), 0, dp(8))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            addView(View(context).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (eventDate == today) uiAccent() else uiSuccess())
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                }
                layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                    topMargin = dp(4)
                }
            })
            addView(View(context).apply {
                setBackgroundColor(uiOutline())
                layoutParams = LinearLayout.LayoutParams(dp(1), dp(42)).apply {
                    topMargin = dp(4)
                }
            })
            layoutParams = LinearLayout.LayoutParams(dp(20), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        addView(
            eventManagementRow(event, eventDate),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
    }

    private fun eventManagementRow(event: CustomEvent, eventDate: LocalDate? = null): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(2))
            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(label(event.title, 14f, bold = true), LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ))
                if (eventDate != null) {
                    addView(TextView(context).apply {
                        text = "⋮"
                        textSize = 20f
                        gravity = Gravity.CENTER
                        setTextColor(uiMutedText())
                        contentDescription = "Действия с событием"
                        isClickable = true
                        isFocusable = true
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                        setOnClickListener {
                            LessonlyDialogs.selection(
                                this@EventsActivity,
                                "Событие",
                                listOf("Изменить", "Удалить"),
                            ) { index ->
                                if (index == 0) {
                                    editEvent(event)
                                } else {
                                    LessonlyDialogs.confirm(
                                        this@EventsActivity,
                                        "Удалить событие?",
                                        event.title,
                                        "Удалить",
                                    ) { deleteEvent(event.id) }
                                }
                            }
                        }
                    })
                }
            }
            addView(titleRow)
            addView(
                label(
                    buildString {
                        if (eventDate != null) append("${formatTime(event.start)}–${formatTime(event.end)}")
                        else append(describe(event))
                        if (eventDate != null && event.repeatFrequency != EventRepeatFrequency.ONCE) {
                            append(" · ${repeatSummary(event)}")
                        }
                    },
                    11f,
                    topDp = 3,
                ).apply { setTextColor(uiMutedText()) },
            )
            if (eventDate == null) {
                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.START
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(2) }
                }
                actions.addView(smallEventAction("Изменить") { editEvent(event) })
                actions.addView(smallEventAction("Удалить") { deleteEvent(event.id) })
                addView(actions)
            }
        }

    private fun smallEventAction(title: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(if (title == "Удалить") uiError() else uiAccent())
            setPadding(dp(8), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun repeatSummary(event: CustomEvent): String = when (event.repeatFrequency) {
        EventRepeatFrequency.ONCE -> "Разовое"
        EventRepeatFrequency.DAILY -> "Ежедневно"
        EventRepeatFrequency.WEEKLY -> event.repeatWeekdays.ifEmpty { setOfNotNull(event.weekday) }
            .sortedBy { it.value }
            .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, ru).removeSuffix(".") }
            .ifBlank { "Еженедельно" }
        EventRepeatFrequency.MONTHLY -> "Ежемесячно"
    }

    private companion object {
        val repeatFrequencyOptions = listOf("Один раз", "Каждый день", "По дням недели", "Ежемесячно")
        const val ONCE_REPEAT_INDEX = 0
        const val DAILY_REPEAT_INDEX = 1
        const val WEEKLY_REPEAT_INDEX = 2
        const val MONTHLY_REPEAT_INDEX = 3
    }
}
