package ru.lessonwidget

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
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

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val initialText = Store.scheduleText(this)
        val parsed = ScheduleParser.parse(initialText)

        showScreen { root ->
            root.addView(
                screenHeader(
                    "Обычное расписание",
                    "Настрой уроки на неделю или отредактируй расписание текстом.",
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
            input = EditText(this).apply {
                gravity = Gravity.TOP or Gravity.START
                minLines = 12
                textSize = 14f
                typeface = Typeface.MONOSPACE
                setTextColor(uiText())
                setHintTextColor(uiMutedText())
                backgroundTintList = ColorStateList.valueOf(uiAccent())
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            }
            textCard.addView(input)
            errorView = label("", 13f, topDp = 8).apply { setTextColor(0xFFFF9AA8.toInt()) }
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
        dayLessons.forEachIndexed { index, fields ->
            fields.container.apply {
                val heading = findViewWithTag<TextView>("lesson_number")
                heading?.text = getString(R.string.lesson_number, index + 1)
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

        val subject = EditText(this).apply {
            hint = "Название предмета"
            setText(lesson?.subject.orEmpty())
            textSize = 15f
            setTextColor(uiText())
            setHintTextColor(uiMutedText())
            backgroundTintList = ColorStateList.valueOf(uiAccent())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        row.addView(subject)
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
        val fields = LessonFields(start, end, subject, row)
        listOf(start, end, subject).forEach { edit ->
            edit.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateTableValidation()
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        return fields
    }

    private fun timeInput(value: String) = EditText(this).apply {
        hint = "чч:мм"
        setText(value)
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(uiText())
        setHintTextColor(uiMutedText())
        backgroundTintList = ColorStateList.valueOf(uiAccent())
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
                        Lesson(fields.subject.text.toString(), start, end)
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
        tableValidation.setTextColor(if (issues.isNotEmpty()) 0xFFFF9AA8.toInt() else uiMutedText())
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
                appendLine(
                    "${fields.start.text.toString().trim()}-${fields.end.text.toString().trim()} — " +
                        fields.subject.text.toString().trim(),
                )
            }
        }
    }.trimEnd()

    private fun save() {
        if (!isTextMode) {
            val invalidEntry = lessonsByDay.values.flatten().firstOrNull { fields ->
                val start = parseTime(fields.start.text.toString())
                val end = parseTime(fields.end.text.toString())
                fields.subject.text.toString().isBlank() ||
                    start == null ||
                    end == null ||
                    !end.isAfter(start)
            }
            val invalidDuration = lessonsByDay.values.flatten().any { fields ->
                val start = parseTime(fields.start.text.toString())
                val end = parseTime(fields.end.text.toString())
                start != null && end != null && !end.isAfter(start)
            }
            val overlaps = lessonsByDay.values.any { entries ->
                val times = entries.mapNotNull { fields ->
                    val start = parseTime(fields.start.text.toString()) ?: return@mapNotNull null
                    val end = parseTime(fields.end.text.toString()) ?: return@mapNotNull null
                    start to end
                }.sortedBy { it.first }
                times.zipWithNext().any { (current, next) -> next.first.isBefore(current.second) }
            }
            if (invalidEntry != null || overlaps) {
                tableValidation.text = when {
                    overlaps -> "Сначала исправь пересекающиеся уроки."
                    invalidDuration -> "Окончание урока должно быть позже начала; уроки через полночь не поддерживаются."
                    else -> "Для каждого урока нужны корректное время и название."
                }
                tableValidation.setTextColor(0xFFFF9AA8.toInt())
                return
            }
        }
        val text = if (isTextMode) input.text.toString() else serializeWeek()
        val result = ScheduleParser.parse(text)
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
            Store.events(this),
            Store.dailySchedules(this),
        )
        if (conflicts.isNotEmpty()) {
            if (!isTextMode) setMode(textMode = true)
            errorView.text = "Расписание пересекается с другими уроками или событиями:\n" +
                ScheduleConflictValidator.describe(conflicts)
            return
        }
        Store.saveScheduleText(this, text)
        Toast.makeText(this, "Сохранено уроков: ${result.lessonCount}", Toast.LENGTH_SHORT).show()
        finish()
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

    private companion object {
        const val REQUEST_FILE = 1001
    }
}
