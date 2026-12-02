package ru.lessonwidget

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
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
    private lateinit var titleInput: EditText
    private lateinit var dateButton: Button
    private lateinit var startButton: Button
    private lateinit var endButton: Button
    private lateinit var saveButton: Button
    private lateinit var weeklyBox: CheckBox
    private var editingEventId: String? = null

    private var date: LocalDate = LocalDate.now()
    private var start: LocalTime = LocalTime.of(15, 0)
    private var end: LocalTime = LocalTime.of(15, 40)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showScreen { root ->
            root.addView(
                screenHeader(
                    "Дополнительные занятия",
                    "Консультации и события появятся в виджете рядом с уроками.",
                ),
            )

            listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            root.addView(listContainer)

            val editor = card()
            editor.addView(label("Дополнительное занятие", 18f, bold = true))

            titleInput = EditText(this).apply {
                hint = "Название, например «Консультация по алгебре»"
                setTextColor(uiText())
                setHintTextColor(uiMutedText())
                backgroundTintList = ColorStateList.valueOf(uiAccent())
            }
            editor.addView(titleInput)

            dateButton = actionButton("") { pickDate() }
            startButton = actionButton("") { pickTime(isStart = true) }
            endButton = actionButton("") { pickTime(isStart = false) }
            editor.addView(dateButton)
            editor.addView(startButton)
            editor.addView(endButton)

            weeklyBox = CheckBox(this).apply { text = "Повторять каждую неделю в этот день недели" }
            editor.addView(weeklyBox)

            saveButton = actionButton("Добавить занятие") { saveEvent() }
            editor.addView(saveButton)
            root.addView(editor)
        }

        updateButtons()
        renderList()
    }

    private fun updateButtons() {
        dateButton.text = getString(R.string.event_date, date.format(dateFormat), weekdayName(date))
        startButton.text = getString(R.string.event_start, formatTime(start))
        endButton.text = getString(R.string.event_end, formatTime(end))
    }

    private fun weekdayName(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, ru)

    private fun pickDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                date = LocalDate.of(year, month + 1, day)
                updateButtons()
            },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth,
        ).show()
    }

    private fun pickTime(isStart: Boolean) {
        val initial = if (isStart) start else end
        TimePickerDialog(
            this,
            { _, hour, minute ->
                if (isStart) start = LocalTime.of(hour, minute) else end = LocalTime.of(hour, minute)
                updateButtons()
            },
            initial.hour,
            initial.minute,
            true,
        ).show()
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
        val weekly = weeklyBox.isChecked
        val event = CustomEvent(
            id = editingEventId ?: UUID.randomUUID().toString(),
            title = title,
            start = start,
            end = end,
            date = if (weekly) null else date,
            weekday = if (weekly) date.dayOfWeek else null,
        )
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
            AlertDialog.Builder(this)
                .setTitle("Есть пересечение по времени")
                .setMessage(ScheduleConflictValidator.describe(conflicts))
                .setPositiveButton("Понятно", null)
                .show()
            return
        }
        Store.saveEvents(this, updated)
        requestWidgetRefresh(this)
        titleInput.setText("")
        editingEventId = null
        saveButton.text = "Добавить занятие"
        renderList()
    }

    private fun editEvent(event: CustomEvent) {
        editingEventId = event.id
        titleInput.setText(event.title)
        date = event.date ?: event.weekday?.let {
            LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(it))
        } ?: LocalDate.now()
        start = event.start
        end = event.end
        weeklyBox.isChecked = event.weekday != null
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
            saveButton.text = "Добавить занятие"
        }
        renderList()
    }

    private fun describe(e: CustomEvent): String {
        val time = "${formatTime(e.start)} – ${formatTime(e.end)}"
        return if (e.date != null) {
            "${e.date.format(dateFormat)} (${weekdayName(e.date)}), $time"
        } else {
            "каждую неделю: ${e.weekday!!.getDisplayName(TextStyle.FULL_STANDALONE, ru)}, $time"
        }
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
            listContainer.addView(label("Событий пока нет.", 14f, topDp = 12))
            return
        }
        events.forEach { e ->
            val item = card()
            item.addView(label(e.title, 16f, bold = true))
            item.addView(label(describe(e), 13f, topDp = 4))
            item.addView(actionButton("Изменить") { editEvent(e) })
            item.addView(actionButton("Удалить") { deleteEvent(e.id) })
            listContainer.addView(item)
        }
    }
}
