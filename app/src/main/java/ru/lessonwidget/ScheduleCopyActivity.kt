package ru.lessonwidget

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast

class ScheduleCopyActivity : ThemedActivity() {
    private lateinit var sourcePicker: TextView
    private lateinit var targetPicker: TextView
    private lateinit var classes: List<SchoolClass>
    private var sourceIndex = 0
    private var targetIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        classes = Store.schoolClasses(this)
        val classNames = classes.map(SchoolClass::name)
        sourceIndex = classes.indexOfFirst { it.id == Store.selectedClassId(this) }.coerceAtLeast(0)
        targetIndex = classes.indices.firstOrNull { it != sourceIndex } ?: sourceIndex
        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Копирование расписания",
                    "Копируются уроки, звонки, кабинеты и статусы. События и разовые изменения целевого класса сохраняются.",
                ) { finish() },
            )
            val card = card()
            card.addView(label("Копировать из класса", 14f, bold = true))
            sourcePicker = LessonlyDialogs.selectionField(
                this,
                "Копировать из класса",
                classNames,
                sourceIndex,
            ) { sourceIndex = it }
            card.addView(sourcePicker)
            card.addView(label("В класс", 14f, bold = true, topDp = 12))
            targetPicker = LessonlyDialogs.selectionField(
                this,
                "В класс",
                classNames,
                targetIndex,
            ) { targetIndex = it }
            card.addView(targetPicker)
            root.addView(card)
            root.addView(actionButton("Копировать расписание") { confirmCopy() })
        }

    }

    private fun confirmCopy() {
        val source = classes[sourceIndex]
        val target = classes[targetIndex]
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
        LessonlyDialogs.confirm(
            this,
            if (conflicts.isEmpty()) "Подтвердить копирование" else "Есть конфликт кабинета",
            message,
            "Копировать",
        ) {
            Store.copyWeeklySchedule(this, source.id, target.id)
            Toast.makeText(this, "Расписание скопировано в ${target.name}.", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

}
