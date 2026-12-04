package ru.lessonwidget

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class DailyScheduleActivity : ThemedActivity() {

    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val russian = Locale.forLanguageTag("ru")
    private lateinit var input: EditText
    private lateinit var feedback: TextView
    private lateinit var savedSchedules: LinearLayout
    private lateinit var classId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        classId = intent.getStringExtra(EXTRA_CLASS_ID) ?: Store.selectedClassId(this)
        val schoolClass = Store.schoolClasses(this).first { it.id == classId }
        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Изменения на один день · ${schoolClass.name}",
                    "Укажи только изменения на эту дату. Остальные уроки останутся по обычному расписанию.",
                ),
            )

            val editor = card()
            input = inputField(
                "Среда 02.12.26\n1. Нет\n2. Нет\n3. Физика",
                multiline = true,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                minLines = 9
                textSize = 15f
                setPadding(dp(12), dp(12), dp(12), dp(12))
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            editor.addView(input)
            editor.addView(actionButton("Вставить расписание из буфера обмена") { pasteFromClipboard() })
            feedback = label("", 13f, topDp = 8)
            editor.addView(feedback)
            root.addView(editor)
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = preview()
                override fun afterTextChanged(s: Editable?) = Unit
            })

            root.addView(actionButton("Сохранить изменения на эту дату") { save() })
            root.addView(label("Разовые изменения", 20f, bold = true, topDp = 18))
            savedSchedules = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            root.addView(savedSchedules)
        }
        renderSaved()
    }

    private fun preview() {
        val parsed = DailyScheduleParser.parse(input.text.toString(), Store.scheduleWeek(this, classId))
        val schedule = parsed.schedule
        if (schedule == null) {
            feedback.text = parsed.errors.firstOrNull().orEmpty()
            feedback.setTextColor(uiError())
            return
        }
        val weekday = schedule.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, russian)
            .replaceFirstChar { it.titlecase(russian) }
        feedback.text = buildString {
            appendLine("$weekday · ${schedule.date.format(dateFormat)}")
            schedule.slots.forEach { slot ->
                val room = slot.room?.let { " · Кабинет $it" }.orEmpty()
                appendLine(
                    "${slot.number}. ${formatTime(slot.start)}–${formatTime(slot.end)}  " +
                        "${slot.subject ?: "Урока нет"}$room",
                )
            }
        }
        feedback.setTextColor(uiMutedText())
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) {
            feedback.text = "В буфере обмена нет текста."
            feedback.setTextColor(uiError())
            return
        }
        input.setText(text)
        input.setSelection(input.text.length)
    }

    private fun save() {
        val result = DailyScheduleParser.parse(input.text.toString(), Store.scheduleWeek(this, classId))
        val schedule = result.schedule
        if (schedule == null) {
            feedback.text = result.errors.joinToString("\n")
            feedback.setTextColor(uiError())
            return
        }
        val dailySchedules = Store.dailySchedules(this, classId)
            .filterNot { it.date == schedule.date } + schedule
        val candidateData = ClassScheduleRepository.schedule(this, classId)
            .copy(dailySchedules = dailySchedules)
        val conflicts = ScheduleConflictValidator.findConflicts(
            DayOfWeek.entries.associateWith(candidateData.plan::weekLessons),
            candidateData.events,
            dailySchedules,
        )
        val roomConflicts = Store.roomConflicts(this, candidateData)
        if (conflicts.isNotEmpty() || roomConflicts.isNotEmpty()) {
            val warning = buildList {
                if (conflicts.isNotEmpty()) {
                    add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
                }
                if (roomConflicts.isNotEmpty()) {
                    add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(roomConflicts)}")
                }
            }.joinToString("\n\n")
            AlertDialog.Builder(this)
                .setTitle("Есть конфликты")
                .setMessage("$warning\n\nСохранить расписание несмотря на конфликт?")
                .setPositiveButton("Сохранить") { _, _ -> persist(schedule) }
                .setNegativeButton("Проверить", null)
                .show()
            return
        }
        persist(schedule)
    }

    private fun persist(schedule: DailySchedule) {
        Store.saveDailySchedule(this, schedule, classId)
        input.text.clear()
        feedback.text = ""
        renderSaved()
        Toast.makeText(this, "Расписание сохранено на ${schedule.date.format(dateFormat)}", Toast.LENGTH_SHORT).show()
    }

    private fun renderSaved() {
        savedSchedules.removeAllViews()
        val schedules = Store.dailySchedules(this, classId).sortedBy { it.date }
        if (schedules.isEmpty()) {
            savedSchedules.addView(label("Пока нет изменений расписания.", 14f, topDp = 8))
            return
        }
        schedules.forEach { schedule ->
            val item = card()
            val weekday = schedule.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, russian)
            item.addView(label("${weekday.replaceFirstChar { it.titlecase(russian) }}, ${schedule.date.format(dateFormat)}", 16f, bold = true))
            item.addView(
                label(
                    schedule.slots.joinToString("  ·  ") { slot ->
                        "${slot.number}: ${slot.subject ?: "нет"}" +
                            (slot.room?.let { " · Каб. $it" } ?: "")
                    },
                    13f,
                    topDp = 6,
                ),
            )
            item.addView(actionButton("Загрузить для изменения") {
                input.setText(buildString {
                    appendLine("${weekday.replaceFirstChar { it.titlecase(russian) }} ${schedule.date.format(DateTimeFormatter.ofPattern("dd.MM.yy"))}")
                    schedule.slots.forEach { slot ->
                        val room = slot.room?.let { " — Кабинет $it" }.orEmpty()
                        appendLine("${slot.number}. ${slot.subject ?: "Нет"}$room")
                    }
                }.trimEnd())
            })
            item.addView(actionButton("Удалить изменения") {
                Store.deleteDailySchedule(this, schedule.date, classId)
                renderSaved()
            })
            savedSchedules.addView(item)
        }
    }

    companion object {
        const val EXTRA_CLASS_ID = "ru.lessonwidget.extra.DAILY_SCHEDULE_CLASS_ID"
    }
}
