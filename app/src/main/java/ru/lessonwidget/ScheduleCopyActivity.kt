package ru.lessonwidget

import android.app.AlertDialog
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast

class ScheduleCopyActivity : ThemedActivity() {
    private lateinit var sourcePicker: Spinner
    private lateinit var targetPicker: Spinner
    private lateinit var classes: List<SchoolClass>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        classes = Store.schoolClasses(this)
        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Копирование расписания",
                    "Копируются уроки, звонки, кабинеты и статусы. События и разовые изменения целевого класса сохраняются.",
                ),
            )
            val card = card()
            card.addView(label("Копировать из класса", 14f, bold = true))
            sourcePicker = picker()
            card.addView(sourcePicker)
            card.addView(label("В класс", 14f, bold = true, topDp = 12))
            targetPicker = picker()
            card.addView(targetPicker)
            root.addView(card)
            root.addView(actionButton("Копировать расписание") { confirmCopy() })
        }

        val classNames = classes.map(SchoolClass::name)
        sourcePicker.adapter = adapter(classNames)
        targetPicker.adapter = adapter(classNames)
        val selected = classes.indexOfFirst { it.id == Store.selectedClassId(this) }.coerceAtLeast(0)
        sourcePicker.setSelection(selected)
        targetPicker.setSelection(classes.indices.firstOrNull { it != selected } ?: selected)
    }

    private fun confirmCopy() {
        val source = classes[sourcePicker.selectedItemPosition]
        val target = classes[targetPicker.selectedItemPosition]
        if (source.id == target.id) {
            Toast.makeText(this, "Выбери разные классы.", Toast.LENGTH_SHORT).show()
            return
        }
        val sourceData = ClassScheduleRepository.schedule(this, source.id)
        val targetData = ClassScheduleRepository.schedule(this, target.id)
        val preview = targetData.copy(
            plan = sourceData.plan.independentCopyForClass(target.id),
        )
        val conflicts = Store.roomConflicts(this, preview)
        val message = buildString {
            append("Заменить недельное расписание класса ${target.name} расписанием ${source.name}?")
            if (conflicts.isNotEmpty()) {
                append("\n\n")
                append(ClassScheduleConflictValidator.describeRoomConflicts(conflicts))
                append("\n\nСохранить несмотря на конфликт кабинетов?")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(if (conflicts.isEmpty()) "Подтвердить копирование" else "Есть конфликт кабинета")
            .setMessage(message)
            .setPositiveButton("Копировать") { _, _ ->
                Store.copyWeeklySchedule(this, source.id, target.id)
                Toast.makeText(this, "Расписание скопировано в ${target.name}.", Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun picker() = Spinner(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    private fun adapter(entries: List<String>) = ArrayAdapter(
        this,
        android.R.layout.simple_spinner_dropdown_item,
        entries,
    )
}
