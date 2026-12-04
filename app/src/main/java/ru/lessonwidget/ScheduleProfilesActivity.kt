package ru.lessonwidget

import android.animation.LayoutTransition
import android.app.AlertDialog
import android.content.ClipData
import android.os.Bundle
import android.view.DragEvent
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
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

class ScheduleProfilesActivity : ThemedActivity() {
    private data class BellEditor(
        val start: EditText,
        val end: EditText,
        val numbered: CheckBox,
    )

    private val russian = Locale.forLanguageTag("ru")
    private val days = DayOfWeek.entries
    private lateinit var plan: LocalSchedulePlan
    private lateinit var profilesContainer: LinearLayout
    private lateinit var assignmentsContainer: LinearLayout
    private lateinit var subjectsContainer: LinearLayout
    private lateinit var dayPicker: Spinner
    private lateinit var todaySchedulePicker: Spinner
    private lateinit var defaultSchedulePicker: Spinner
    private lateinit var feedback: TextView
    private val bellEditors = mutableMapOf<String, MutableList<BellEditor>>()
    private val assignmentSpinners = mutableMapOf<DayOfWeek, Spinner>()
    private var renderingSpinners = false
    private var selectedSubjectDay = DayOfWeek.MONDAY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        plan = Store.localSchedulePlan(this)
        val schoolClass = Store.schoolClasses(this).first { it.id == plan.classId }
        showScreen(selectedSection = MainSection.SCHEDULE) { root ->
            root.addView(
                screenHeader(
                    "Расписания и звонки",
                    "Класс ${schoolClass.name} · звонки задают время, предметы и кабинеты хранятся по дням.",
                ),
            )

            val defaultCard = card()
            defaultCard.addView(label("Расписание по умолчанию", 15f, bold = true))
            defaultSchedulePicker = Spinner(this)
            defaultCard.addView(defaultSchedulePicker)
            defaultCard.addView(label("Расписание на сегодня", 14f, bold = true, topDp = 10))
            todaySchedulePicker = Spinner(this)
            defaultCard.addView(todaySchedulePicker)
            root.addView(defaultCard)

            root.addView(label("Профили звонков", 19f, bold = true, topDp = 14))
            profilesContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            root.addView(profilesContainer)
            root.addView(actionButton("+ Создать расписание звонков") { addProfile() })

            root.addView(label("Расписание по дням недели", 19f, bold = true, topDp = 14))
            assignmentsContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            root.addView(assignmentsContainer)

            root.addView(label("Предметы по дням", 19f, bold = true, topDp = 14))
            val subjectsCard = card()
            dayPicker = Spinner(this)
            subjectsCard.addView(dayPicker)
            subjectsContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutTransition = LayoutTransition().apply {
                    enableTransitionType(LayoutTransition.CHANGING)
                }
            }
            subjectsCard.addView(subjectsContainer)
            subjectsCard.addView(actionButton("+ Добавить предмет") { addSubject() })
            root.addView(subjectsCard)

            feedback = label("", 13f, topDp = 8).apply { setTextColor(uiError()) }
            root.addView(feedback)
            root.addView(actionButton("Сохранить расписания") { save() })
        }
        bindPickers()
        renderProfiles()
        renderAssignments()
        renderSubjects()
    }

    private fun bindPickers() {
        renderingSpinners = true
        val dayNames = days.map { dayName(it) }
        dayPicker.adapter = adapter(dayNames)
        dayPicker.setSelection(days.indexOf(selectedSubjectDay))
        dayPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedSubjectDay = days[position]
                renderSubjects()
            }
        }
        renderingSpinners = false
        refreshProfilePickers()
    }

    private fun refreshProfilePickers() {
        renderingSpinners = true
        val profiles = plan.schedules
        defaultSchedulePicker.adapter = adapter(profiles.map { it.name })
        defaultSchedulePicker.setSelection(
            profiles.indexOfFirst { it.id == plan.defaultScheduleId }.coerceAtLeast(0),
        )
        defaultSchedulePicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!renderingSpinners) {
                    plan = plan.copy(defaultScheduleId = plan.schedules[position].id)
                    renderAssignments()
                    renderSubjects()
                }
            }
        }
        val today = LocalDate.now()
        val todayOptions = listOf("По расписанию недели") + profiles.map { it.name }
        todaySchedulePicker.adapter = adapter(todayOptions)
        val todayId = plan.dateScheduleIds[today]
        todaySchedulePicker.setSelection(
            if (todayId == null) 0 else {
                profiles.indexOfFirst { it.id == todayId }.takeIf { it >= 0 }?.plus(1) ?: 0
            },
        )
        todaySchedulePicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (renderingSpinners) return
                val overrides = plan.dateScheduleIds.toMutableMap()
                if (position == 0) overrides.remove(today)
                else overrides[today] = plan.schedules[position - 1].id
                plan = plan.copy(dateScheduleIds = overrides)
            }
        }
        renderingSpinners = false
    }

    private fun renderProfiles() {
        profilesContainer.removeAllViews()
        bellEditors.clear()
        plan.schedules.forEach { schedule ->
            val profileCard = card()
            profileCard.addView(label(schedule.name, 16f, bold = true))
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            actions.addView(actionButton("По умолчанию") {
                plan = plan.copy(defaultScheduleId = schedule.id)
                refreshProfilePickers()
                renderAssignments()
                renderSubjects()
            }, weighted())
            actions.addView(actionButton("Переименовать") { renameProfile(schedule.id) }, weighted())
            actions.addView(actionButton("Дублировать") { duplicateProfile(schedule.id) }, weighted())
            actions.addView(actionButton("Удалить") { deleteProfile(schedule.id) }, weighted())
            profileCard.addView(actions)

            val editors = mutableListOf<BellEditor>()
            schedule.bells.forEachIndexed { index, bell ->
                val bellRow = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                bellRow.addView(label("Урок ${index + 1}", 13f, bold = true))
                val timeRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val start = timeInput(formatTime(bell.start))
                val end = timeInput(formatTime(bell.end))
                timeRow.addView(start, weighted())
                timeRow.addView(label("—", 14f).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(26), ViewGroup.LayoutParams.WRAP_CONTENT)
                })
                timeRow.addView(end, weighted())
                bellRow.addView(timeRow)
                val numbered = CheckBox(this).apply {
                    text = "Считать номер урока"
                    setTextColor(uiText())
                    isChecked = bell.isNumberedLesson
                }
                bellRow.addView(numbered)
                bellRow.addView(actionButton("Удалить урок ${index + 1}") {
                    changeBellCount(schedule.id, index)
                })
                profileCard.addView(bellRow)
                editors += BellEditor(start, end, numbered)
            }
            bellEditors[schedule.id] = editors
            profileCard.addView(actionButton("+ Добавить урок") {
                appendBell(schedule.id)
            })
            profilesContainer.addView(profileCard)
        }
    }

    private fun renderAssignments() {
        assignmentsContainer.removeAllViews()
        assignmentSpinners.clear()
        renderingSpinners = true
        days.forEach { day ->
            val assignmentCard = card()
            assignmentCard.addView(label(dayName(day), 14f, bold = true))
            val choices = listOf("По умолчанию") + plan.schedules.map { it.name }
            val picker = Spinner(this).apply { adapter = adapter(choices) }
            val currentId = plan.weekdayScheduleIds[day]
            picker.setSelection(
                if (currentId == null) 0 else {
                    plan.schedules.indexOfFirst { it.id == currentId }.takeIf { it >= 0 }?.plus(1) ?: 0
                },
            )
            picker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (renderingSpinners) return
                    val assignments = plan.weekdayScheduleIds.toMutableMap()
                    if (position == 0) assignments.remove(day)
                    else assignments[day] = plan.schedules[position - 1].id
                    plan = plan.copy(weekdayScheduleIds = assignments)
                    renderSubjects()
                }
            }
            assignmentSpinners[day] = picker
            assignmentCard.addView(picker)
            assignmentsContainer.addView(assignmentCard)
        }
        renderingSpinners = false
    }

    private fun renderSubjects() {
        if (!::subjectsContainer.isInitialized) return
        subjectsContainer.removeAllViews()
        val profile = plan.scheduleFor(LocalDate.now().with(selectedSubjectDay))
        val subjects = plan.subjectsByDay[selectedSubjectDay].orEmpty()
        val rowCount = maxOf(profile.bells.size, subjects.size)
        var lessonNumber = 0
        val updatedSubjects = subjects.toMutableList()
        while (updatedSubjects.size < rowCount) updatedSubjects += ""
        val updatedDetails = plan.lessonDetailsByDay[selectedSubjectDay].orEmpty().toMutableList()
        while (updatedDetails.size < rowCount) {
            updatedDetails += LessonDetails(UUID.randomUUID().toString())
        }
        profile.bells.forEachIndexed { index, bell ->
            if (!bell.isNumberedLesson && updatedDetails[index].lessonNumber != null) {
                updatedDetails[index] = updatedDetails[index].copy(lessonNumber = null)
            }
        }
        if (updatedSubjects != subjects || updatedDetails != plan.lessonDetailsByDay[selectedSubjectDay]) {
            plan = plan.copy(
                subjectsByDay = plan.subjectsByDay + (selectedSubjectDay to updatedSubjects),
                lessonDetailsByDay = plan.lessonDetailsByDay + (selectedSubjectDay to updatedDetails),
            )
        }
        repeat(rowCount) { index ->
            val bell = profile.bells.getOrNull(index)
            if (bell?.isNumberedLesson != false) lessonNumber++
            val row = card()
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val handle = label("☰", 20f, bold = true).apply {
                contentDescription = "Удерживайте, чтобы переместить предмет"
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(48))
                setOnLongClickListener {
                    val clip = ClipData.newPlainText("subject-row", index.toString())
                    it.startDragAndDrop(clip, View.DragShadowBuilder(it), it, 0)
                }
            }
            row.addView(handle)
            val subject = inputField(if (bell == null) "Предмет без звонка" else "Предмет").apply {
                id = android.R.id.edit
                setText(updatedSubjects[index])
                textSize = 14f
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            subject.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateSubject(index, s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            row.addView(subject)
            val detail = updatedDetails[index]
            val metadataRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val number = inputField("№ урока").apply {
                setText(detail.lessonNumber?.toString() ?: lessonNumber.takeIf {
                    bell == null || bell.isNumberedLesson
                }?.toString().orEmpty())
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                isEnabled = bell == null || bell.isNumberedLesson
                layoutParams = weighted()
            }
            number.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val value = s?.toString()?.toIntOrNull()
                    updateLessonDetail(index) { it.copy(lessonNumber = value) }
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            metadataRow.addView(number)
            val room = inputField("Кабинет").apply {
                setText(detail.room.orEmpty())
                layoutParams = weighted()
            }
            room.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateLessonDetail(index) {
                        it.copy(room = s?.toString()?.trim()?.takeIf(String::isNotEmpty))
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
            metadataRow.addView(room)
            val status = Spinner(this).apply {
                adapter = adapter(listOf("Обычный", "Замена", "Отменён"))
                setSelection(
                    when (detail.status) {
                        LessonStatus.SCHEDULED -> 0
                        LessonStatus.REPLACED -> 1
                        LessonStatus.CANCELLED -> 2
                    },
                )
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    override fun onItemSelected(
                        parent: AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long,
                    ) {
                        updateLessonDetail(index) {
                            it.copy(status = LessonStatus.entries[position])
                        }
                    }
                }
            }
            metadataRow.addView(status, weighted())
            row.addView(metadataRow)
            row.addView(actionButton("×") { removeSubject(index) })
            row.setOnDragListener { view, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> event.clipDescription?.label == "subject-row"
                    DragEvent.ACTION_DRAG_ENTERED -> {
                        view.alpha = 0.65f
                        true
                    }
                    DragEvent.ACTION_DRAG_EXITED -> {
                        view.alpha = 1f
                        true
                    }
                    DragEvent.ACTION_DROP -> {
                        view.alpha = 1f
                        val from = event.clipData.getItemAt(0).text?.toString()?.toIntOrNull()
                        if (from != null) moveSubject(from, index)
                        true
                    }
                    DragEvent.ACTION_DRAG_ENDED -> {
                        view.alpha = 1f
                        true
                    }
                    else -> false
                }
            }
            subjectsContainer.addView(row)
        }
        val overflow = (updatedSubjects.size - profile.bells.size).coerceAtLeast(0)
        if (overflow > 0) {
            subjectsContainer.addView(
                label(
                    "Предметов больше, чем звонков: $overflow предмет(а) без временного интервала.",
                    12f,
                    topDp = 4,
                ).apply { setTextColor(uiWarning()) },
            )
        }
    }

    private fun updateSubject(index: Int, value: String) {
        val subjects = plan.subjectsByDay[selectedSubjectDay].orEmpty().toMutableList()
        while (subjects.size <= index) subjects += ""
        subjects[index] = value
        plan = plan.copy(subjectsByDay = plan.subjectsByDay + (selectedSubjectDay to subjects))
    }

    private fun updateLessonDetail(index: Int, update: (LessonDetails) -> LessonDetails) {
        val details = plan.lessonDetailsByDay[selectedSubjectDay].orEmpty().toMutableList()
        while (details.size <= index) details += LessonDetails(UUID.randomUUID().toString())
        details[index] = update(details[index])
        plan = plan.copy(
            lessonDetailsByDay = plan.lessonDetailsByDay + (selectedSubjectDay to details),
        )
    }

    private fun addSubject() {
        val subjects = plan.subjectsByDay[selectedSubjectDay].orEmpty().toMutableList()
        subjects += ""
        val details = plan.lessonDetailsByDay[selectedSubjectDay].orEmpty().toMutableList()
        details += LessonDetails(UUID.randomUUID().toString())
        plan = plan.copy(
            subjectsByDay = plan.subjectsByDay + (selectedSubjectDay to subjects),
            lessonDetailsByDay = plan.lessonDetailsByDay + (selectedSubjectDay to details),
        )
        renderSubjects()
        subjectsContainer.post {
            (subjectsContainer.getChildAt(subjectsContainer.childCount - 1) as? ViewGroup)
                ?.findViewById<EditText>(android.R.id.edit)
                ?.requestFocus()
        }
    }

    private fun removeSubject(index: Int) {
        val subjects = plan.subjectsByDay[selectedSubjectDay].orEmpty().toMutableList()
        if (index !in subjects.indices) return
        subjects.removeAt(index)
        val details = plan.lessonDetailsByDay[selectedSubjectDay].orEmpty().toMutableList()
        if (index in details.indices) details.removeAt(index)
        plan = plan.copy(
            subjectsByDay = plan.subjectsByDay + (selectedSubjectDay to subjects),
            lessonDetailsByDay = plan.lessonDetailsByDay + (selectedSubjectDay to details),
        )
        renderSubjects()
    }

    private fun moveSubject(from: Int, to: Int) {
        val subjects = plan.subjectsByDay[selectedSubjectDay].orEmpty().toMutableList()
        if (from !in subjects.indices || to !in subjects.indices || from == to) return
        val reordered = reorderSubjects(subjects, from, to)
        val details = plan.lessonDetailsByDay[selectedSubjectDay].orEmpty()
        val reorderedDetails = if (details.size == subjects.size) {
            details.toMutableList().apply {
                add(to, removeAt(from))
            }
        } else {
            details
        }
        plan = plan.copy(
            subjectsByDay = plan.subjectsByDay + (selectedSubjectDay to reordered),
            lessonDetailsByDay = plan.lessonDetailsByDay + (selectedSubjectDay to reorderedDetails),
        )
        renderSubjects()
    }

    private fun addProfile() {
        if (!captureBellEditors()) return
        val nameInput = inputField("Название расписания")
        AlertDialog.Builder(this)
            .setTitle("Новое расписание звонков")
            .setView(nameInput)
            .setPositiveButton("Создать") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (!uniqueName(name)) {
                    showError("Название должно быть непустым и уникальным.")
                    return@setPositiveButton
                }
                val template = plan.schedules.first { it.id == plan.defaultScheduleId }
                val created = template.copy(id = UUID.randomUUID().toString(), name = name)
                plan = plan.copy(schedules = plan.schedules + created)
                refreshProfilePickers()
                renderProfiles()
                renderAssignments()
                renderSubjects()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun renameProfile(id: String) {
        if (!captureBellEditors()) return
        val profile = plan.schedules.first { it.id == id }
        val nameInput = inputField("Название расписания").apply { setText(profile.name) }
        AlertDialog.Builder(this)
            .setTitle("Переименовать расписание")
            .setView(nameInput)
            .setPositiveButton("Сохранить") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (!uniqueName(name, id)) {
                    showError("Название должно быть непустым и уникальным.")
                    return@setPositiveButton
                }
                plan = plan.copy(schedules = plan.schedules.map {
                    if (it.id == id) it.copy(name = name) else it
                })
                refreshProfilePickers()
                renderProfiles()
                renderAssignments()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun duplicateProfile(id: String) {
        if (!captureBellEditors()) return
        val source = plan.schedules.first { it.id == id }
        val base = "${source.name} (копия)"
        var name = base
        var suffix = 2
        while (!uniqueName(name)) name = "$base $suffix".also { suffix++ }
        plan = plan.copy(
            schedules = plan.schedules + source.copy(id = UUID.randomUUID().toString(), name = name),
        )
        refreshProfilePickers()
        renderProfiles()
        renderAssignments()
    }

    private fun deleteProfile(id: String) {
        if (plan.schedules.size < 2) {
            showError("Нельзя удалить последнее расписание.")
            return
        }
        if (!captureBellEditors()) return
        AlertDialog.Builder(this)
            .setMessage("Удалить расписание «${plan.schedules.first { it.id == id }.name}»?")
            .setPositiveButton("Удалить") { _, _ ->
                val fallback = if (id == plan.defaultScheduleId) {
                    plan.schedules.first { it.id != id }.id
                } else {
                    plan.defaultScheduleId
                }
                val newSchedules = plan.schedules.filterNot { it.id == id }
                plan = plan.copy(
                    schedules = newSchedules,
                    defaultScheduleId = fallback,
                    weekdayScheduleIds = plan.weekdayScheduleIds.mapValues { (_, value) ->
                        if (value == id) fallback else value
                    },
                    dateScheduleIds = plan.dateScheduleIds.filterValues { it != id },
                )
                refreshProfilePickers()
                renderProfiles()
                renderAssignments()
                renderSubjects()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun appendBell(profileId: String) {
        if (!captureBellEditors()) return
        val profile = plan.schedules.first { it.id == profileId }
        val start = profile.bells.lastOrNull()?.end?.plusMinutes(10) ?: LocalTime.of(8, 0)
        val bell = LessonBell(start, start.plusMinutes(40))
        plan = plan.copy(schedules = plan.schedules.map {
            if (it.id == profileId) it.copy(bells = it.bells + bell) else it
        })
        renderProfiles()
        renderSubjects()
    }

    private fun changeBellCount(profileId: String, bellIndex: Int) {
        if (!captureBellEditors()) return
        plan = plan.copy(schedules = plan.schedules.map { profile ->
            if (profile.id == profileId) {
                profile.copy(bells = profile.bells.filterIndexed { index, _ -> index != bellIndex })
            } else {
                profile
            }
        })
        renderProfiles()
        renderSubjects()
    }

    private fun captureBellEditors(): Boolean {
        val changedProfiles = plan.schedules.map { profile ->
            val editors = bellEditors[profile.id].orEmpty()
            if (editors.size != profile.bells.size) return false
            val bells = editors.mapIndexed { index, editor ->
                val start = parseTime(editor.start.text.toString())
                val end = parseTime(editor.end.text.toString())
                if (start == null || end == null) {
                    showError("${profile.name}, урок ${index + 1}: введи время в формате чч:мм.")
                    return false
                }
                LessonBell(start, end, editor.numbered.isChecked)
            }
            profile.copy(bells = bells)
        }
        plan = plan.copy(schedules = changedProfiles)
        return true
    }

    private fun save() {
        if (!captureBellEditors()) return
        plan.validationError()?.let {
            showError(it)
            return
        }
        val week = days.associateWith(plan::weekLessons)
        val conflicts = ScheduleConflictValidator.findConflicts(
            week,
            Store.events(this),
            Store.dailySchedules(this),
        )
        val orderIssues = ScheduleConflictValidator.findLessonOrderIssues(week)
        val candidate = ClassScheduleRepository.schedule(this, plan.classId).copy(plan = plan)
        val roomConflicts = Store.roomConflicts(this, candidate)
        val warnings = buildList {
            if (conflicts.isNotEmpty()) {
                add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
            }
            if (roomConflicts.isNotEmpty()) {
                add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(roomConflicts)}")
            }
            if (orderIssues.isNotEmpty()) {
                add("Проверь порядок уроков:\n${orderIssues.joinToString("\n")}")
            }
        }
        val tooManySubjects = days.any { day ->
            val profile = plan.schedules.firstOrNull {
                it.id == (plan.weekdayScheduleIds[day] ?: plan.defaultScheduleId)
            } ?: return@any false
            plan.subjectsByDay[day].orEmpty().count { it.isNotBlank() } > profile.bells.size
        }
        if (warnings.isNotEmpty() || tooManySubjects) {
            AlertDialog.Builder(this)
                .setTitle(if (warnings.isNotEmpty()) "Есть конфликты" else "Есть предметы без времени")
                .setMessage(buildString {
                    if (warnings.isNotEmpty()) append(warnings.joinToString("\n\n"))
                    if (tooManySubjects) {
                        if (isNotEmpty()) append("\n\n")
                        append("Есть предметы без соответствующего звонка. Они не будут участвовать в расчёте текущего урока.")
                    }
                    append("\n\nСохранить всё равно?")
                })
                .setPositiveButton("Сохранить") { _, _ -> persistPlan() }
                .setNegativeButton("Проверить", null)
                .show()
            return
        }
        persistPlan()
    }

    private fun persistPlan() {
        Store.saveLocalSchedulePlan(this, plan)
        feedback.text = ""
        Toast.makeText(this, "Расписания сохранены", Toast.LENGTH_SHORT).show()
    }

    private fun uniqueName(name: String, exceptId: String? = null): Boolean =
        name.isNotBlank() && plan.schedules.none {
            it.id != exceptId && it.name.trim().equals(name.trim(), ignoreCase = true)
        }

    private fun parseTime(value: String): LocalTime? {
        val parts = value.trim().split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    private fun timeInput(value: String) = inputField("чч:мм").apply {
        setText(value)
        gravity = Gravity.CENTER
        inputType = android.text.InputType.TYPE_CLASS_DATETIME or
            android.text.InputType.TYPE_DATETIME_VARIATION_TIME
        layoutParams = weighted()
    }

    private fun adapter(entries: List<String>) = ArrayAdapter(
        this,
        android.R.layout.simple_spinner_dropdown_item,
        entries,
    )

    private fun weighted() = LinearLayout.LayoutParams(
        0,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        1f,
    )

    private fun dayName(day: DayOfWeek): String =
        day.getDisplayName(TextStyle.FULL_STANDALONE, russian)
            .replaceFirstChar { it.titlecase(russian) }

    private fun showError(message: String) {
        feedback.text = message
        feedback.setTextColor(uiError())
    }
}
