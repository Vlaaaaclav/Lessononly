package ru.lessonwidget

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Удобное редактирование уроков по дням с возможностью правки исходного текста. */
class ScheduleEditActivity : ThemedActivity() {

    private data class LessonFields(
        val start: EditText,
        val end: EditText,
        val subject: EditText,
        val number: EditText,
        val room: EditText,
        val numbered: CheckBox,
        val status: Spinner,
        val id: String,
        val container: LinearLayout,
    )

    private val russian = Locale.forLanguageTag("ru")
    private val dayNames = DayOfWeek.entries.associateWith {
        it.getDisplayName(TextStyle.FULL_STANDALONE, russian).replaceFirstChar { first -> first.titlecase(russian) }
    }
    private val days = DayOfWeek.entries
    private val lessonsByDay = DayOfWeek.entries.associateWith { mutableListOf<LessonFields>() }

    private lateinit var dayPicker: Spinner
    private lateinit var rowsContainer: LinearLayout
    private lateinit var tableEditor: LinearLayout
    private lateinit var textEditor: LinearLayout
    private lateinit var input: EditText
    private lateinit var errorView: TextView
    private lateinit var modeLabel: TextView
    private lateinit var tableValidation: TextView
    private var selectedDay: DayOfWeek = DayOfWeek.MONDAY
    private var isTextMode = false
    private lateinit var classId: String

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        classId = intent.getStringExtra(EXTRA_CLASS_ID) ?: Store.selectedClassId(this)
        val schoolClass = Store.schoolClasses(this).first { it.id == classId }
        val initialText = Store.scheduleText(this, classId)
        val parsed = ScheduleParser.parse(initialText)

        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Обычное расписание",
                    "Класс ${schoolClass.name} · настрой уроки и кабинеты или отредактируй расписание текстом.",
                ),
            )

            val modeCard = card()
            modeLabel = label("Режим: по дням", 13f, bold = true)
            modeCard.addView(modeLabel)
            modeCard.addView(actionButton("Редактировать текстом") { setMode(textMode = true) })
            modeCard.addView(actionButton("Редактировать по дням") { switchToTable() })
            root.addView(modeCard)

            tableEditor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val dayCard = card()
            dayCard.addView(label("День недели", 14f, bold = true))
            dayPicker = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@ScheduleEditActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    days.map { dayNames.getValue(it) },
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            dayCard.addView(dayPicker)
            tableEditor.addView(dayCard)

            rowsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            tableEditor.addView(rowsContainer)
            tableValidation = label("", 13f, topDp = 8).apply { setTextColor(uiMutedText()) }
            tableEditor.addView(tableValidation)
            tableEditor.addView(actionButton("+ Добавить урок") { addLesson() })
            tableEditor.addView(actionButton("Скопировать расписание из другого дня") { copyDay() })
            root.addView(tableEditor)

            textEditor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val textCard = card()
            textCard.addView(
                label(
                    "Формат: заголовок дня, затем строки «8:00-8:40 — Предмет».",
                    13f,
                ),
            )
            input = inputField("", multiline = true).apply {
                gravity = Gravity.TOP or Gravity.START
                minLines = 12
                textSize = 14f
                typeface = Typeface.MONOSPACE
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            }
            textCard.addView(input)
            errorView = label("", 13f, topDp = 8).apply { setTextColor(uiError()) }
            textCard.addView(errorView)
            textEditor.addView(textCard)
            textEditor.addView(actionButton("Загрузить из файла (.txt)") { pickFile() })
            root.addView(textEditor)

            root.addView(actionButton("Сохранить расписание") { save() })
            root.addView(actionButton("Вернуть исходное расписание") { loadText(Schedule.DEFAULT_TEXT) })
        }

        if (parsed.errors.isEmpty() && parsed.lessonCount > 0) {
            loadWeek(parsed.week)
            input.setText(initialText)
        } else {
            input.setText(initialText)
            isTextMode = true
        }
        dayPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedDay = days[position]
                renderDay()
            }
        }
        setMode(isTextMode)
        renderDay()
    }

    private fun setMode(textMode: Boolean) {
        if (textMode && !isTextMode && ::input.isInitialized) {
            input.setText(serializeWeek())
        }
        isTextMode = textMode
        modeLabel.text = if (textMode) "Режим: исходный текст" else "Режим: по дням"
        tableEditor.visibility = if (textMode) View.GONE else View.VISIBLE
        textEditor.visibility = if (textMode) View.VISIBLE else View.GONE
    }

    private fun switchToTable() {
        val parsed = ScheduleParser.parse(input.text.toString())
        if (parsed.errors.isNotEmpty() || parsed.lessonCount == 0) {
            errorView.text = if (parsed.errors.isNotEmpty()) {
                parsed.errors.take(8).joinToString("\n")
            } else {
                "Сначала добавь хотя бы один урок в текстовом расписании."
            }
            setMode(textMode = true)
            return
        }
        loadWeek(parsed.week)
        errorView.text = ""
        setMode(textMode = false)
        dayPicker.setSelection(days.indexOf(selectedDay))
    }

    private fun loadText(text: String) {
        input.setText(text)
        val parsed = ScheduleParser.parse(text)
        if (parsed.errors.isEmpty() && parsed.lessonCount > 0) {
            loadWeek(parsed.week)
            errorView.text = ""
            setMode(textMode = false)
        } else {
            setMode(textMode = true)
        }
    }

    private fun loadWeek(week: Map<DayOfWeek, List<Lesson>>) {
        lessonsByDay.values.forEach { it.clear() }
        week.forEach { (day, lessons) ->
            lessons.sortedBy { it.start }.forEach { lesson ->
                lessonsByDay.getValue(day).add(createLessonFields(lesson))
            }
        }
        renderDay()
    }

    private fun renderDay() {
        if (!::rowsContainer.isInitialized) return
        rowsContainer.removeAllViews()
        val dayLessons = lessonsByDay.getValue(selectedDay)
        if (dayLessons.isEmpty()) {
            rowsContainer.addView(
                card().apply {
                    addView(label("На этот день уроков пока нет.", 14f))
                    addView(label("Нажми «+ Добавить урок», чтобы начать.", 13f, topDp = 4))
                },
            )
            tableValidation.text = ""
            return
        }
        var numberedLesson = 0
        dayLessons.forEach { fields ->
            val subject = fields.subject.text.toString().trim()
            val explicitNumber = fields.number.text.toString().toIntOrNull()
            if (fields.numbered.isChecked && explicitNumber == null) numberedLesson++
            fields.container.apply {
                val heading = findViewWithTag<TextView>("lesson_number")
                heading?.text = when {
                    subject.equals("Линейка", ignoreCase = true) -> "Линейка"
                    subject.startsWith("0.") -> "Нулевой урок"
                    !fields.numbered.isChecked -> "Дополнительный интервал"
                    else -> getString(
                        R.string.lesson_number,
                        explicitNumber ?: numberedLesson,
                    )
                }
            }
            if (fields.numbered.isChecked && explicitNumber != null) {
                numberedLesson = maxOf(numberedLesson, explicitNumber)
            }
            rowsContainer.addView(fields.container)
        }
        updateTableValidation()
    }

    private fun createLessonFields(lesson: Lesson? = null): LessonFields {
        val row = card()
        val heading = label("", 14f, bold = true)
        heading.tag = "lesson_number"
        row.addView(heading)

        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val start = timeInput(lesson?.start?.let(::formatTime) ?: "")
        val end = timeInput(lesson?.end?.let(::formatTime) ?: "")
        times.addView(start, weightedParams())
        times.addView(label("—", 16f).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        times.addView(end, weightedParams())
        row.addView(times)

        val subject = inputField("Название предмета").apply {
            setText(lesson?.subject.orEmpty())
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        row.addView(subject)
        val detailRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val number = inputField("№ урока").apply {
            setText(lesson?.lessonNumber?.toString().orEmpty())
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = weightedParams()
        }
        detailRow.addView(number)
        val room = inputField("Кабинет").apply {
            setText(lesson?.room.orEmpty())
            layoutParams = weightedParams()
        }
        detailRow.addView(room)
        row.addView(detailRow)
        val numbered = CheckBox(this).apply {
            text = "Учитывать как урок"
            isChecked = lesson?.isNumberedLesson ?: true
            setTextColor(uiText())
        }
        row.addView(numbered)
        val status = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@ScheduleEditActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Обычный", "Заменён", "Отменён"),
            )
            setSelection(
                when (lesson?.status ?: LessonStatus.SCHEDULED) {
                    LessonStatus.SCHEDULED -> 0
                    LessonStatus.REPLACED -> 1
                    LessonStatus.CANCELLED -> 2
                },
            )
        }
        row.addView(status)
        val orderControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        orderControls.addView(actionButton("↑ Выше") {
            swapLessonTimes(row, -1)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        orderControls.addView(actionButton("↓ Ниже") {
            swapLessonTimes(row, 1)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(orderControls)
        row.addView(actionButton("Удалить урок") {
            lessonsByDay.getValue(selectedDay).removeAll { it.container === row }
            renderDay()
        })
        val fields = LessonFields(
            start,
            end,
            subject,
            number,
            room,
            numbered,
            status,
            lesson?.id?.takeIf(String::isNotBlank) ?: java.util.UUID.randomUUID().toString(),
            row,
        )
        listOf(start, end, subject, number, room).forEach { edit ->
            edit.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateTableValidation()
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        return fields
    }

    private fun timeInput(value: String) = inputField("чч:мм").apply {
        setText(value)
        textSize = 15f
        gravity = Gravity.CENTER
        inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        layoutParams = weightedParams()
    }

    private fun weightedParams() = LinearLayout.LayoutParams(
        0,
        dp(52),
        1f,
    )

    private fun addLesson() {
        val dayLessons = lessonsByDay.getValue(selectedDay)
        val previousEnd = dayLessons.lastOrNull()?.end?.text?.toString()?.let(::parseTime)
        val start = previousEnd?.plusMinutes(15) ?: LocalTime.of(8, 0)
        val end = start.plusMinutes(40)
        dayLessons.add(createLessonFields(Lesson("", start, end)))
        renderDay()
        rowsContainer.post {
            dayLessons.lastOrNull()?.subject?.requestFocus()
        }
    }

    private fun swapLessonTimes(row: LinearLayout, direction: Int) {
        val dayLessons = lessonsByDay.getValue(selectedDay)
        val index = dayLessons.indexOfFirst { it.container === row }
        val targetIndex = index + direction
        if (index !in dayLessons.indices || targetIndex !in dayLessons.indices) return
        val current = dayLessons[index]
        val target = dayLessons[targetIndex]
        val oldStart = current.start.text.toString()
        val oldEnd = current.end.text.toString()
        current.start.text.replace(0, current.start.text.length, target.start.text)
        current.end.text.replace(0, current.end.text.length, target.end.text)
        target.start.text.replace(0, target.start.text.length, oldStart)
        target.end.text.replace(0, target.end.text.length, oldEnd)
        renderDay()
    }

    private fun copyDay() {
        val sourceDays = days - selectedDay
        AlertDialog.Builder(this)
                .setTitle("Скопировать уроки")
                .setItems(sourceDays.map { dayNames.getValue(it) }.toTypedArray()) { _, position ->
                    val source = lessonsByDay.getValue(sourceDays[position])
                    val copies = source.mapNotNull { fields ->
                        val start = parseTime(fields.start.text.toString()) ?: return@setItems
                        val end = parseTime(fields.end.text.toString()) ?: return@setItems
                        lessonFromFields(fields)?.copy(id = java.util.UUID.randomUUID().toString())
                    }
                    if (copies.size != source.size) {
                        errorView.text = "Сначала исправь время уроков в исходном дне."
                        setMode(textMode = true)
                        return@setItems
                    }
                    AlertDialog.Builder(this)
                        .setMessage("Заменить уроки на ${dayNames.getValue(selectedDay)} расписанием из ${dayNames.getValue(sourceDays[position])}?")
                        .setPositiveButton("Скопировать") { _, _ ->
                            val target = lessonsByDay.getValue(selectedDay)
                            target.clear()
                            copies.forEach { target.add(createLessonFields(it)) }
                            renderDay()
                        }
                        .setNegativeButton("Отмена", null)
                        .show()
                }
                .setNegativeButton("Отмена", null)
                .show()
    }

    private fun updateTableValidation() {
        if (!::tableValidation.isInitialized || isTextMode) return
        val entries = lessonsByDay.getValue(selectedDay).mapNotNull { fields ->
            val start = parseTime(fields.start.text.toString()) ?: return@mapNotNull null
            val end = parseTime(fields.end.text.toString()) ?: return@mapNotNull null
            if (!end.isAfter(start)) return@mapNotNull null
            start to end
        }.sortedBy { it.first }
        val issues = mutableListOf<String>()
        val gaps = mutableListOf<Long>()
        entries.zipWithNext().forEach { (current, next) ->
            if (next.first.isBefore(current.second)) {
                issues += "Время уроков пересекается около ${formatTime(next.first)}."
            } else if (next.first.isAfter(current.second)) {
                gaps += Duration.between(current.second, next.first).toMinutes()
            }
        }
        tableValidation.text = when {
            issues.isNotEmpty() -> issues.distinct().joinToString("\n")
            gaps.isNotEmpty() -> "Перемены: ${gaps.joinToString(" · ") { minutesLabel(it) }}."
            entries.isNotEmpty() -> "Время уроков не пересекается."
            else -> ""
        }
        tableValidation.setTextColor(if (issues.isNotEmpty()) uiError() else uiMutedText())
    }

    private fun parseTime(value: String): LocalTime? {
        val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(value.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    private fun serializeWeek(): String = buildString {
        appendLine("Расписание")
        days.forEach { day ->
            val entries = lessonsByDay.getValue(day)
            if (entries.isEmpty()) return@forEach
            appendLine(dayNames.getValue(day))
            entries.forEach { fields ->
                val status = when (fields.status.selectedItemPosition) {
                    1 -> " [Заменён]"
                    2 -> " [Отменён]"
                    else -> ""
                }
                val subject = fields.subject.text.toString().trim().ifBlank {
                    if (fields.status.selectedItemPosition == CANCELLED_STATUS_INDEX) "" else "Урок"
                }
                val number = fields.number.text.toString().trim().takeIf {
                    fields.numbered.isChecked && it.isNotEmpty()
                }?.let { " [№$it]" }.orEmpty()
                val displayedSubject = if (
                    !fields.numbered.isChecked &&
                    subject.isNotBlank() &&
                    !subject.equals("Линейка", ignoreCase = true) &&
                    !subject.startsWith("0.")
                ) {
                    "0. $subject"
                } else {
                    subject
                }
                val room = fields.room.text.toString().trim().takeIf(String::isNotBlank)
                    ?.let { " — Кабинет $it" }.orEmpty()
                appendLine(
                    "${fields.start.text.toString().trim()}-${fields.end.text.toString().trim()} — " +
                        "$displayedSubject$number$status$room",
                )
            }
        }
    }.trimEnd()

    private fun save() {
        if (!isTextMode) {
            val invalidEntry = lessonsByDay.values.flatten().firstOrNull { fields ->
                val start = parseTime(fields.start.text.toString())
                val end = parseTime(fields.end.text.toString())
                val number = fields.number.text.toString().trim()
                (fields.subject.text.toString().isBlank() &&
                    fields.status.selectedItemPosition != CANCELLED_STATUS_INDEX) ||
                    start == null ||
                    end == null ||
                    !end.isAfter(start) ||
                    (number.isNotEmpty() && (number.toIntOrNull()?.let { it < 1 } != false))
            }
            val invalidDuration = lessonsByDay.values.flatten().any { fields ->
                val start = parseTime(fields.start.text.toString())
                val end = parseTime(fields.end.text.toString())
                start != null && end != null && !end.isAfter(start)
            }
            if (invalidEntry != null) {
                tableValidation.text = when {
                    invalidDuration -> "Окончание урока должно быть позже начала; уроки через полночь не поддерживаются."
                    else -> "Для каждого урока нужны корректное время и название."
                }
                tableValidation.setTextColor(uiError())
                return
            }
        }
        val text = if (isTextMode) input.text.toString() else serializeWeek()
        val result = if (isTextMode) {
            ScheduleParser.parse(text)
        } else {
            ParseResult(
                days.associateWith { day ->
                    lessonsByDay.getValue(day).mapNotNull(::lessonFromFields)
                },
                emptyList(),
            )
        }
        if (result.errors.isNotEmpty() || result.lessonCount == 0) {
            errorView.text = if (result.errors.isNotEmpty()) {
                result.errors.take(8).joinToString("\n") +
                    if (result.errors.size > 8) "\n…и ещё ${result.errors.size - 8}" else ""
            } else {
                "Добавь хотя бы один урок, прежде чем сохранять расписание."
            }
            if (!isTextMode) {
                setMode(textMode = true)
                input.setText(text)
            }
            return
        }
        if (SchoolCalendar.hasWeekendLessons(result.week)) {
            if (!isTextMode) setMode(textMode = true)
            errorView.text = "Суббота и воскресенье - выходные, добавь уроки только в будние дни."
            return
        }
        val conflicts = ScheduleConflictValidator.findConflicts(
            result.week,
            Store.events(this, classId),
            Store.dailySchedules(this, classId),
        )
        val orderIssues = ScheduleConflictValidator.findLessonOrderIssues(result.week)
        val plan = LocalSchedulePlan.fromWeek(result.week, classId)
        plan.validationError()?.let {
            errorView.text = it
            return
        }
        val candidate = ClassScheduleRepository.schedule(this, classId).copy(plan = plan)
        val roomConflicts = Store.roomConflicts(this, candidate)
        if (conflicts.isNotEmpty() || roomConflicts.isNotEmpty() || orderIssues.isNotEmpty()) {
            val warning = buildList {
                if (conflicts.isNotEmpty()) {
                    add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
                }
                if (roomConflicts.isNotEmpty()) {
                    add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(roomConflicts)}")
                }
                if (orderIssues.isNotEmpty()) {
                    add("Проверь порядок уроков:\n${orderIssues.joinToString("\n")}")
                }
            }.joinToString("\n\n")
            AlertDialog.Builder(this)
                .setTitle("Есть конфликты")
                .setMessage("$warning\n\nСохранить расписание несмотря на конфликт?")
                .setPositiveButton("Сохранить") { _, _ -> persistSchedule(text, result.week, plan) }
                .setNegativeButton("Проверить", null)
                .show()
            return
        }
        persistSchedule(text, result.week, plan)
    }

    private fun persistSchedule(
        text: String,
        week: Map<DayOfWeek, List<Lesson>>,
        plan: LocalSchedulePlan,
    ) {
        if (isTextMode) {
            Store.saveScheduleText(this, text, classId)
        } else {
            Store.saveLocalSchedulePlan(this, plan, classId)
        }
        requestWidgetRefresh(this)
        ReminderScheduler.scheduleNext(this)
        val savedCount = week.values.sumOf { it.size }
        Toast.makeText(this, "Сохранено уроков: $savedCount", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun lessonFromFields(fields: LessonFields): Lesson? {
        val start = parseTime(fields.start.text.toString()) ?: return null
        val end = parseTime(fields.end.text.toString()) ?: return null
        val number = fields.number.text.toString().trim().takeIf(String::isNotEmpty)?.toIntOrNull()
        val isNumbered = fields.numbered.isChecked
        return Lesson(
            subject = fields.subject.text.toString().trim(),
            start = start,
            end = end,
            isNumberedLesson = isNumbered,
            lessonNumber = number?.takeIf { isNumbered },
            id = fields.id,
            room = fields.room.text.toString().trim().takeIf(String::isNotEmpty),
            status = LessonStatus.entries.getOrElse(fields.status.selectedItemPosition) {
                LessonStatus.SCHEDULED
            },
        )
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "text/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(intent, REQUEST_FILE)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FILE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            if (text != null) loadText(text.removePrefix(0xFEFF.toChar().toString()))
        } catch (e: Exception) {
            errorView.text = getString(R.string.file_read_error, e.message ?: getString(R.string.unknown_error))
            setMode(textMode = true)
        }
    }

    companion object {
        private const val REQUEST_FILE = 1001
        private const val CANCELLED_STATUS_INDEX = 2
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.SCHEDULE_EDIT_CLASS_ID"
    }
}
