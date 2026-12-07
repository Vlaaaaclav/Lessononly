package ru.lessonwidget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Duration
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

data class ScheduleEditUiState(
    val loading: Boolean = true,
    val classId: String = "",
    val className: String = "",
    val text: String = "",
    val week: Map<DayOfWeek, List<Lesson>> = DayOfWeek.entries.associateWith { emptyList() },
    val day: DayOfWeek = DayOfWeek.MONDAY,
    val textMode: Boolean = false,
    val error: String = "",
    val validation: String = "",
    val invalidTimes: Set<String> = emptySet(),
    val invalidNumbers: Set<String> = emptySet(),
    val confirmation: String? = null,
    val saved: Boolean = false,
    val importStrategy: ScheduleImportStrategy = ScheduleImportStrategy.REPLACE,
    val importPreview: String = "",
)

class ScheduleEditViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ScheduleEditUiState())
    val state = _state.asStateFlow()
    private var pendingSave: Triple<String, Map<DayOfWeek, List<Lesson>>, LocalSchedulePlan>? = null

    fun load(requestedClassId: String?) {
        if (requestedClassId != null && _state.value.classId == requestedClassId && !_state.value.loading) return
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val classId = requestedClassId ?: Store.selectedClassId(context)
                    val schoolClass = Store.schoolClasses(context).first { it.id == classId }
                    val text = Store.scheduleText(context, classId)
                    val parsed = ScheduleParser.parse(text)
                    EditData(classId, schoolClass.name, text, parsed)
                }
                val state = if (data.parsed.errors.isEmpty() && data.parsed.lessonCount > 0) {
                    ScheduleEditUiState(
                        loading = false,
                        classId = data.classId,
                        className = data.className,
                        text = data.text,
                        week = withStableIds(data.parsed.week),
                    )
                } else {
                    ScheduleEditUiState(
                        loading = false,
                        classId = data.classId,
                        className = data.className,
                        text = data.text,
                        textMode = true,
                    )
                }
                _state.value = state
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.message ?: "Не удалось загрузить расписание.") }
            }
        }
    }

    fun changeText(value: String) {
        _state.update { it.copy(text = value, error = "", importPreview = "") }
        val current = _state.value
        viewModelScope.launch {
            val preview = withContext(Dispatchers.IO) {
                try {
                    val context = getApplication<Application>()
                    val candidate = ScheduleImportEngine.candidateFromText(
                        value,
                        current.classId,
                        ScheduleImportSource.TEXT,
                    )
                    ScheduleImportEngine.preview(
                        ClassScheduleRepository.schedule(context, current.classId),
                        candidate,
                        current.importStrategy,
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (_state.value.text != value) return@launch
            val summary = preview?.let {
                buildList {
                    if (it.duplicateIssues.isNotEmpty()) add("Дубликаты: ${it.duplicateIssues.joinToString("; ")}")
                    if (it.conflictIssues.isNotEmpty()) add("Пересечения: ${it.conflictIssues.joinToString("; ")}")
                    if (it.orderIssues.isNotEmpty()) add("Порядок: ${it.orderIssues.joinToString("; ")}")
                    it.validationIssue?.let(::add)
                }.joinToString("\n").ifBlank { "Предварительная проверка пройдена." }
            }.orEmpty()
            _state.update { it.copy(importPreview = summary) }
        }
    }
    fun selectDay(day: DayOfWeek) = _state.update { it.copy(day = day) }
    fun setError(message: String) = _state.update { it.copy(error = message) }
    fun setImportStrategy(strategy: ScheduleImportStrategy) {
        _state.update { it.copy(importStrategy = strategy) }
        changeText(_state.value.text)
    }

    fun setTextMode(enabled: Boolean) {
        val current = _state.value
        if (enabled == current.textMode) return
        if (enabled) {
            _state.value = current.copy(textMode = true, text = serialize(current.week), invalidTimes = emptySet(), invalidNumbers = emptySet(), validation = "")
        } else {
            val parsed = ScheduleParser.parse(current.text)
            if (parsed.errors.isNotEmpty() || parsed.lessonCount == 0) {
                _state.value = current.copy(
                    textMode = true,
                    error = parsed.errors.take(8).joinToString("\n").ifBlank {
                        "Сначала добавь хотя бы один урок в текстовом расписании."
                    },
                )
                return
            }
            _state.value = current.copy(textMode = false, week = withStableIds(parsed.week), error = "")
        }
    }

    fun loadText(text: String) {
        val parsed = ScheduleParser.parse(text)
        _state.update {
            if (parsed.errors.isEmpty() && parsed.lessonCount > 0) {
                it.copy(text = text, week = withStableIds(parsed.week), textMode = false, error = "", invalidTimes = emptySet(), invalidNumbers = emptySet())
            } else {
                it.copy(text = text, textMode = true, error = parsed.errors.take(8).joinToString("\n"), invalidTimes = emptySet(), invalidNumbers = emptySet())
            }
        }
    }

    fun updateLesson(day: DayOfWeek, index: Int, lesson: Lesson) {
        _state.update { state ->
            val lessons = state.week[day].orEmpty().toMutableList()
            if (index in lessons.indices) lessons[index] = lesson
            state.copy(week = state.week + (day to lessons), validation = validateDay(lessons))
        }
    }

    fun updateLessonNumber(day: DayOfWeek, index: Int, raw: String) {
        val lesson = _state.value.week[day].orEmpty().getOrNull(index) ?: return
        val key = lesson.id
        val number = raw.toIntOrNull()
        val invalid = raw.isNotBlank() && (number == null || number < 1)
        _state.update { current ->
            val invalidNumbers = current.invalidNumbers.toMutableSet()
            if (invalid) invalidNumbers += key else invalidNumbers -= key
            val lessons = current.week[day].orEmpty().toMutableList()
            lessons[index] = lesson.copy(lessonNumber = number)
            current.copy(
                week = current.week + (day to lessons),
                invalidNumbers = invalidNumbers,
                validation = if (invalid) "Номер урока должен быть положительным числом." else validateDay(lessons),
            )
        }
    }

    fun editLessonTime(day: DayOfWeek, index: Int, startField: Boolean, raw: String) {
        val lessonId = _state.value.week[day].orEmpty().getOrNull(index)?.id ?: "$day:$index"
        val key = "$lessonId:${if (startField) "start" else "end"}"
        val parsed = raw.toLocalTimeOrNull()
        if (parsed == null) {
            _state.update {
                it.copy(
                    validation = "Некорректное время. Используй формат чч:мм.",
                    invalidTimes = it.invalidTimes + key,
                )
            }
            return
        }
        val lesson = _state.value.week[day].orEmpty().getOrNull(index) ?: return
        val updated = if (startField) lesson.copy(start = parsed) else lesson.copy(end = parsed)
        val lessons = _state.value.week[day].orEmpty().toMutableList()
        lessons[index] = updated
        _state.update {
            it.copy(
                week = it.week + (day to lessons),
                invalidTimes = it.invalidTimes - key,
                validation = if (updated.end <= updated.start) {
                    "Окончание урока должно быть позже начала; уроки через полночь не поддерживаются."
                } else validateDay(lessons),
            )
        }
    }

    fun adjustLessonTime(day: DayOfWeek, index: Int, startField: Boolean, minutes: Long) {
        val lesson = _state.value.week[day].orEmpty().getOrNull(index) ?: return
        val time = if (startField) lesson.start else lesson.end
        editLessonTime(day, index, startField, formatTime(time.plusMinutes(minutes)))
    }

    fun setLessonDuration(day: DayOfWeek, index: Int, durationMinutes: Long) {
        _state.update { state ->
            val lessons = state.week[day].orEmpty().toMutableList()
            val lesson = lessons.getOrNull(index) ?: return@update state
            val oldDuration = Duration.between(lesson.start, lesson.end).toMinutes()
            val delta = durationMinutes - oldDuration
            lessons[index] = lesson.copy(end = lesson.start.plusMinutes(durationMinutes))
            if (delta != 0L) {
                for (i in index + 1 until lessons.size) {
                    val shifted = lessons[i]
                    lessons[i] = shifted.copy(
                        start = shifted.start.plusMinutes(delta),
                        end = shifted.end.plusMinutes(delta),
                    )
                }
            }
            state.copy(
                week = state.week + (day to lessons),
                validation = validateDay(lessons),
            )
        }
    }

    fun addLesson(afterIndex: Int? = null) {
        _state.update { state ->
            val lessons = state.week[state.day].orEmpty().toMutableList()
            val insertAt = afterIndex?.plus(1)?.coerceIn(0, lessons.size) ?: lessons.size
            val previous = lessons.getOrNull(insertAt - 1)
            val next = lessons.getOrNull(insertAt)
            val start = previous?.end?.plusMinutes(10)
                ?: next?.start?.minusMinutes(50)
                ?: LocalTime.of(8, 0)
            val end = start.plusMinutes(40)
            lessons.add(insertAt, Lesson("", start, end, id = UUID.randomUUID().toString()))
            state.copy(week = state.week + (state.day to lessons))
        }
    }

    fun duplicateLesson(day: DayOfWeek, index: Int) {
        _state.update { state ->
            val lessons = state.week[day].orEmpty().toMutableList()
            val source = lessons.getOrNull(index) ?: return@update state
            val duration = Duration.between(source.start, source.end).toMinutes()
            val copy = source.copy(
                id = UUID.randomUUID().toString(),
                start = source.end.plusMinutes(10),
                end = source.end.plusMinutes(10 + duration),
            )
            lessons.add(index + 1, copy)
            state.copy(
                week = state.week + (day to lessons),
                validation = validateDay(lessons),
            )
        }
    }

    fun removeLesson(day: DayOfWeek, index: Int) = _state.update { state ->
        val lessons = state.week[day].orEmpty().toMutableList()
        val removedId = lessons.getOrNull(index)?.id
        if (index in lessons.indices) lessons.removeAt(index)
        state.copy(
            week = state.week + (day to lessons),
            validation = validateDay(lessons),
            invalidTimes = state.invalidTimes.filterNot { it.startsWith("$removedId:") }.toSet(),
            invalidNumbers = removedId?.let { state.invalidNumbers - it } ?: state.invalidNumbers,
        )
    }

    fun moveLesson(day: DayOfWeek, index: Int, direction: Int) = _state.update { state ->
        val lessons = state.week[day].orEmpty().toMutableList()
        val target = index + direction
        if (index !in lessons.indices || target !in lessons.indices) return@update state
        val lesson = lessons.removeAt(index)
        lessons.add(target, lesson)
        state.copy(week = state.week + (day to lessons), validation = validateDay(lessons))
    }

    fun copyDay(source: DayOfWeek) {
        _state.update { state ->
            val sourceIds = state.week[source].orEmpty().map(Lesson::id)
            if (state.invalidTimes.any { key -> sourceIds.any { key.startsWith("$it:") } }) {
                return@update state.copy(error = "Сначала исправь время уроков в исходном дне.")
            }
            val copies = state.week[source].orEmpty().map { it.copy(id = UUID.randomUUID().toString()) }
            val oldIds = state.week[state.day].orEmpty().map(Lesson::id).toSet()
            state.copy(
                week = state.week + (state.day to copies),
                invalidTimes = state.invalidTimes.filterNot { key -> oldIds.any { key.startsWith("$it:") } }.toSet(),
                invalidNumbers = state.invalidNumbers - oldIds,
                error = "",
            )
        }
    }

    fun save() {
        viewModelScope.launch {
            val current = _state.value
            if (current.invalidTimes.isNotEmpty()) {
                _state.update { it.copy(validation = "Некорректное время. Используй формат чч:мм.") }
                return@launch
            }
            if (current.invalidNumbers.isNotEmpty()) {
                _state.update { it.copy(validation = "Номер урока должен быть положительным числом.") }
                return@launch
            }
            val text = if (current.textMode) current.text else serialize(current.week)
            val parsed = if (current.textMode) ScheduleParser.parse(text) else ParseResult(current.week, emptyList())
            if (!current.textMode) {
                val invalid = current.week.values.flatten().firstOrNull { lesson ->
                    lesson.subject.isBlank() && lesson.status != LessonStatus.CANCELLED ||
                        !lesson.end.isAfter(lesson.start) || lesson.lessonNumber?.let { it < 1 } == true
                }
                if (invalid != null) {
                    _state.update { it.copy(validation = "Для каждого урока нужны корректное время и название.") }
                    return@launch
                }
            }
            if (parsed.errors.isNotEmpty() || parsed.lessonCount == 0) {
                _state.update { it.copy(error = parsed.errors.take(8).joinToString("\n").ifBlank {
                    "Добавь хотя бы один урок, прежде чем сохранять расписание."
                }) }
                return@launch
            }
            if (SchoolCalendar.hasWeekendLessons(parsed.week)) {
                _state.update { it.copy(error = "Суббота и воскресенье - выходные, добавь уроки только в будние дни.") }
                return@launch
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val conflicts: List<ScheduleConflict>
                    val orderIssues: List<String>
                    val plan: LocalSchedulePlan
                    if (current.textMode) {
                        val candidate = ScheduleImportEngine.candidateFromText(
                            text,
                            current.classId,
                            ScheduleImportSource.TEXT,
                        )
                        val importPreview = ScheduleImportEngine.preview(
                            ClassScheduleRepository.schedule(context, current.classId),
                            candidate,
                            current.importStrategy,
                        )
                        importPreview.validationIssue?.let { return@withContext SaveWarning(it, null) }
                        plan = ScheduleImportEngine.apply(
                            ClassScheduleRepository.schedule(context, current.classId),
                            importPreview,
                            current.importStrategy,
                        ).plan
                        conflicts = ScheduleConflictValidator.findConflicts(
                            DayOfWeek.entries.associateWith(plan::weekLessons),
                            Store.events(context, current.classId),
                            Store.dailySchedules(context, current.classId),
                        )
                        orderIssues = importPreview.orderIssues
                    } else {
                        conflicts = ScheduleConflictValidator.findConflicts(
                            parsed.week,
                            Store.events(context, current.classId),
                            Store.dailySchedules(context, current.classId),
                        )
                        orderIssues = ScheduleConflictValidator.findLessonOrderIssues(parsed.week)
                        plan = LocalSchedulePlan.fromWeek(parsed.week, current.classId)
                    }
                    plan.validationError()?.let { return@withContext SaveWarning(it, null) }
                    val candidate = ClassScheduleRepository.schedule(context, current.classId).copy(plan = plan)
                    val rooms = Store.roomConflicts(context, candidate)
                    val warnings = buildList {
                        if (conflicts.isNotEmpty()) add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
                        if (rooms.isNotEmpty()) add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(rooms)}")
                        if (orderIssues.isNotEmpty()) add("Проверь порядок уроков:\n${orderIssues.joinToString("\n")}")
                    }
                    SaveWarning(warnings.joinToString("\n\n").ifBlank { null }, Triple(text, parsed.week, plan))
                }
                if (result.plan == null) {
                    _state.update { it.copy(error = result.message.orEmpty()) }
                } else if (result.message != null) {
                    pendingSave = result.plan
                    _state.update { it.copy(confirmation = "${result.message}\n\nСохранить расписание несмотря на конфликт?") }
                } else {
                    persist(result.plan)
                }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Не удалось сохранить расписание.") }
            }
        }
    }

    fun confirmSave() {
        val value = pendingSave ?: return
        pendingSave = null
        _state.update { it.copy(confirmation = null) }
        persist(value)
    }

    fun dismissConfirmation() {
        pendingSave = null
        _state.update { it.copy(confirmation = null) }
    }

    private fun persist(value: Triple<String, Map<DayOfWeek, List<Lesson>>, LocalSchedulePlan>) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    Store.saveLocalSchedulePlan(context, value.third, _state.value.classId)
                    requestWidgetRefresh(context)
                    ReminderScheduler.scheduleNext(context)
                }
                _state.update { it.copy(saved = true) }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Не удалось сохранить расписание.") }
            }
        }
    }

    private fun serialize(week: Map<DayOfWeek, List<Lesson>>): String = buildString {
        appendLine("Расписание")
        DayOfWeek.entries.forEach { day ->
            val lessons = week[day].orEmpty()
            if (lessons.isEmpty()) return@forEach
            appendLine(dayName(day))
            lessons.forEach { lesson ->
                val displayedSubject = if (!lesson.isNumberedLesson && lesson.subject.isNotBlank() &&
                    !lesson.subject.equals("Линейка", true) && !lesson.subject.startsWith("0.")
                ) "0. ${lesson.subject}" else lesson.subject
                val number = lesson.lessonNumber?.takeIf { lesson.isNumberedLesson }?.let { " [№$it]" }.orEmpty()
                val status = when (lesson.status) {
                    LessonStatus.SCHEDULED -> ""
                    LessonStatus.REPLACED -> " [Заменён]"
                    LessonStatus.CANCELLED -> " [Отменён]"
                }
                val room = lesson.room?.takeIf(String::isNotBlank)?.let { " — Кабинет $it" }.orEmpty()
                appendLine("${formatTime(lesson.start)}-${formatTime(lesson.end)} — $displayedSubject$number$status$room")
            }
        }
    }.trimEnd()

    private fun validateDay(lessons: List<Lesson>): String {
        val sorted = lessons.sortedBy { it.start }
        val overlap = sorted.zipWithNext().firstOrNull { (a, b) -> b.start < a.end }
        return overlap?.let { "Время уроков пересекается около ${formatTime(it.second.start)}." }
            ?: "Время уроков не пересекается."
    }

    private fun withStableIds(week: Map<DayOfWeek, List<Lesson>>) = week.mapValues { (_, lessons) ->
        lessons.map { lesson -> if (lesson.id.isBlank()) lesson.copy(id = UUID.randomUUID().toString()) else lesson }
    }

    private data class SaveWarning(
        val message: String?,
        val plan: Triple<String, Map<DayOfWeek, List<Lesson>>, LocalSchedulePlan>?,
    )

    private data class EditData(
        val classId: String,
        val className: String,
        val text: String,
        val parsed: ParseResult,
    )
}

data class ProfilesUiState(
    val loading: Boolean = true,
    val plan: LocalSchedulePlan? = null,
    val className: String = "",
    val error: String = "",
    val confirmation: String? = null,
    val invalidBellTimes: Set<String> = emptySet(),
)

class ScheduleProfilesViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ProfilesUiState())
    val state = _state.asStateFlow()

    fun load() {
        if (!_state.value.loading) return
        viewModelScope.launch {
            try {
                val (plan, name) = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val plan = Store.localSchedulePlan(context)
                    plan to Store.schoolClasses(context).first { it.id == plan.classId }.name
                }
                _state.value = ProfilesUiState(loading = false, plan = plan, className = name)
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.message ?: "Не удалось загрузить расписания.") }
            }
        }
    }

    fun updatePlan(transform: (LocalSchedulePlan) -> LocalSchedulePlan) = _state.update { current ->
        current.copy(
            plan = current.plan?.let(transform),
            error = if (current.invalidBellTimes.isNotEmpty()) current.error else "",
        )
    }

    fun updateBell(profileId: String, index: Int, start: String? = null, end: String? = null, numbered: Boolean? = null) {
        val keys = listOfNotNull(
            start?.let { Triple("$profileId:$index:start", it.toLocalTimeOrNull() != null, it) },
            end?.let { Triple("$profileId:$index:end", it.toLocalTimeOrNull() != null, it) },
        )
        _state.update { current ->
            val invalid = current.invalidBellTimes.toMutableSet()
            keys.forEach { (key, valid, _) -> if (valid) invalid.remove(key) else invalid += key }
            current.copy(
                invalidBellTimes = invalid,
                error = if (invalid.isNotEmpty()) "Время звонка введено неверно. Используй формат чч:мм."
                else if (current.error.startsWith("Время звонка")) "" else current.error,
            )
        }
        if (keys.any { !it.second }) return
        updatePlan { plan ->
            plan.copy(schedules = plan.schedules.map { profile ->
                if (profile.id != profileId) profile else {
                    val oldBell = profile.bells.getOrNull(index) ?: return@map profile
                    val newStart = start?.toLocalTimeOrNull()
                    val newEnd = end?.toLocalTimeOrNull()
                    val startShift = newStart?.let { Duration.between(oldBell.start, it).toMinutes() } ?: 0L
                    val endShift = newEnd?.let { Duration.between(oldBell.end, it).toMinutes() } ?: 0L
                    profile.copy(bells = profile.bells.mapIndexed { i, bell ->
                        if (i < index) bell
                        else if (i == index) bell.copy(
                            start = newStart ?: bell.start,
                            end = newEnd ?: if (newStart != null) bell.end.plusMinutes(startShift) else bell.end,
                            isNumberedLesson = numbered ?: bell.isNumberedLesson,
                        )
                        else if (newStart != null) bell.shift(startShift)
                        else if (newEnd != null) bell.shift(endShift)
                        else bell
                    })
                }
            })
        }
        _state.update { current ->
            val validation = current.plan?.validationError()
            current.copy(error = validation ?: "")
        }
    }

    fun adjustBellTime(profileId: String, index: Int, startField: Boolean, minutes: Long) {
        val plan = _state.value.plan ?: return
        val bell = plan.schedules.firstOrNull { it.id == profileId }?.bells?.getOrNull(index) ?: return
        val time = if (startField) bell.start else bell.end
        updateBell(
            profileId,
            index,
            start = if (startField) formatTime(time.plusMinutes(minutes)) else null,
            end = if (!startField) formatTime(time.plusMinutes(minutes)) else null,
        )
    }

    fun setBellDuration(profileId: String, index: Int, durationMinutes: Long) {
        updatePlan { plan ->
            plan.copy(schedules = plan.schedules.map { profile ->
                if (profile.id != profileId) profile else {
                    val bells = profile.bells.toMutableList()
                    val bell = bells.getOrNull(index) ?: return@map profile
                    val oldDuration = Duration.between(bell.start, bell.end).toMinutes()
                    val delta = durationMinutes - oldDuration
                    bells[index] = bell.copy(end = bell.start.plusMinutes(durationMinutes))
                    if (delta != 0L) {
                        for (i in index + 1 until bells.size) {
                            bells[i] = bells[i].shift(delta)
                        }
                    }
                    profile.copy(bells = bells)
                }
            })
        }
        _state.update { current ->
            current.copy(error = current.plan?.validationError() ?: "")
        }
    }

    fun moveBell(profileId: String, index: Int, direction: Int) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            plan.copy(schedules = plan.schedules.map { profile ->
                if (profile.id != profileId) profile else {
                    val bells = profile.bells.toMutableList()
                    val target = index + direction
                    if (index !in bells.indices || target !in bells.indices) profile
                    else {
                        val bell = bells.removeAt(index)
                        bells.add(target, bell)
                        profile.copy(bells = bells)
                    }
                }
            })
        }
    }

    fun addBell(profileId: String, afterIndex: Int? = null) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            plan.copy(schedules = plan.schedules.map { profile ->
                if (profile.id != profileId) profile else {
                    val bells = profile.bells.toMutableList()
                    val insertAt = afterIndex?.plus(1)?.coerceIn(0, bells.size) ?: bells.size
                    val previous = bells.getOrNull(insertAt - 1)
                    val next = bells.getOrNull(insertAt)
                    val start = previous?.end?.plusMinutes(10)
                        ?: next?.start?.minusMinutes(50)
                        ?: LocalTime.of(8, 0)
                    bells.add(insertAt, LessonBell(start, start.plusMinutes(40)))
                    profile.copy(bells = bells)
                }
            })
        }
    }

    fun removeBell(profileId: String, index: Int) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            plan.copy(schedules = plan.schedules.map { profile ->
                if (profile.id == profileId) profile.copy(bells = profile.bells.filterIndexed { i, _ -> i != index }) else profile
            })
        }
    }

    fun addProfile(name: String) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            val template = plan.schedules.first { it.id == plan.defaultScheduleId }
            plan.copy(schedules = plan.schedules + template.copy(id = UUID.randomUUID().toString(), name = name.trim()))
        }
    }

    fun renameProfile(id: String, name: String) {
        if (!profileEditsAllowed()) return
        updatePlan { plan -> plan.copy(schedules = plan.schedules.map { if (it.id == id) it.copy(name = name.trim()) else it }) }
    }

    fun duplicateProfile(id: String) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            val source = plan.schedules.first { it.id == id }
            val base = "${source.name} (копия)"
            var name = base
            var suffix = 2
            while (plan.schedules.any { it.name.equals(name, true) }) name = "$base ${suffix++}"
            plan.copy(schedules = plan.schedules + source.copy(id = UUID.randomUUID().toString(), name = name))
        }
    }

    fun requestDeleteProfile(id: String) {
        if (!profileEditsAllowed()) return
        val profile = _state.value.plan?.schedules?.firstOrNull { it.id == id } ?: return
        if ((_state.value.plan?.schedules?.size ?: 0) < 2) {
            _state.update { it.copy(error = "Нельзя удалить последнее расписание.") }
        } else {
            _state.update { it.copy(confirmation = "Удалить расписание «${profile.name}»?") }
        }
    }

    fun confirmDeleteProfile(id: String) {
        if (!profileEditsAllowed()) return
        updatePlan { plan ->
            val fallback = if (id == plan.defaultScheduleId) plan.schedules.first { it.id != id }.id else plan.defaultScheduleId
            plan.copy(
                schedules = plan.schedules.filterNot { it.id == id },
                defaultScheduleId = fallback,
                weekdayScheduleIds = plan.weekdayScheduleIds.mapValues { if (it.value == id) fallback else it.value },
                dateScheduleIds = plan.dateScheduleIds.filterValues { it != id },
            )
        }
        dismissConfirmation()
    }

    fun dismissConfirmation() = _state.update { it.copy(confirmation = null) }

    private fun profileEditsAllowed(): Boolean {
        if (_state.value.invalidBellTimes.isEmpty()) return true
        _state.update { it.copy(error = "Время звонка введено неверно. Исправь его перед изменением профиля.") }
        return false
    }

    fun moveSubject(day: DayOfWeek, from: Int, to: Int) = updatePlan { plan ->
        val subjects = plan.subjectsByDay[day].orEmpty().toMutableList()
        if (from !in subjects.indices || to !in subjects.indices) return@updatePlan plan
        val details = plan.lessonDetailsByDay[day].orEmpty().toMutableList()
        if (details.size < subjects.size) {
            while (details.size < subjects.size) details += LessonDetails(UUID.randomUUID().toString())
        }
        subjects.add(to, subjects.removeAt(from))
        details.add(to, details.removeAt(from))
        plan.copy(
            subjectsByDay = plan.subjectsByDay + (day to subjects),
            lessonDetailsByDay = plan.lessonDetailsByDay + (day to details),
        )
    }

    fun addSubject(day: DayOfWeek) = updatePlan { plan ->
        val subjects = plan.subjectsByDay[day].orEmpty() + ""
        val details = plan.lessonDetailsByDay[day].orEmpty() + LessonDetails(UUID.randomUUID().toString())
        plan.copy(subjectsByDay = plan.subjectsByDay + (day to subjects), lessonDetailsByDay = plan.lessonDetailsByDay + (day to details))
    }

    fun ensureSubjectRows(day: DayOfWeek, count: Int) = updatePlan { plan ->
        val subjects = plan.subjectsByDay[day].orEmpty().toMutableList()
        val details = plan.lessonDetailsByDay[day].orEmpty().toMutableList()
        while (subjects.size < count) subjects += ""
        while (details.size < count) details += LessonDetails(UUID.randomUUID().toString())
        val bells = plan.scheduleFor(LocalDate.now().with(day)).bells
        bells.forEachIndexed { index, bell ->
            if (!bell.isNumberedLesson && details.getOrNull(index)?.lessonNumber != null) {
                details[index] = details[index].copy(lessonNumber = null)
            }
        }
        if (subjects == plan.subjectsByDay[day].orEmpty() && details == plan.lessonDetailsByDay[day].orEmpty()) {
            plan
        } else {
            plan.copy(
                subjectsByDay = plan.subjectsByDay + (day to subjects),
                lessonDetailsByDay = plan.lessonDetailsByDay + (day to details),
            )
        }
    }

    fun setError(message: String) = _state.update { it.copy(error = message) }

    fun removeSubject(day: DayOfWeek, index: Int) = updatePlan { plan ->
        val subjects = plan.subjectsByDay[day].orEmpty().toMutableList()
        if (index !in subjects.indices) return@updatePlan plan
        subjects.removeAt(index)
        val details = plan.lessonDetailsByDay[day].orEmpty().toMutableList()
        if (index in details.indices) details.removeAt(index)
        plan.copy(subjectsByDay = plan.subjectsByDay + (day to subjects), lessonDetailsByDay = plan.lessonDetailsByDay + (day to details))
    }

    fun updateSubject(day: DayOfWeek, index: Int, value: String) = updatePlan { plan ->
        val subjects = plan.subjectsByDay[day].orEmpty().toMutableList()
        while (subjects.size <= index) subjects += ""
        subjects[index] = value
        plan.copy(subjectsByDay = plan.subjectsByDay + (day to subjects))
    }

    fun updateLessonDetail(day: DayOfWeek, index: Int, update: (LessonDetails) -> LessonDetails) = updatePlan { plan ->
        val details = plan.lessonDetailsByDay[day].orEmpty().toMutableList()
        while (details.size <= index) details += LessonDetails(UUID.randomUUID().toString())
        details[index] = update(details[index])
        plan.copy(lessonDetailsByDay = plan.lessonDetailsByDay + (day to details))
    }

    fun save() {
        val plan = _state.value.plan ?: return
        if (_state.value.invalidBellTimes.isNotEmpty()) return
        plan.validationError()?.let { _state.update { s -> s.copy(error = it) }; return }
        viewModelScope.launch {
            try {
                val warning = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val week = DayOfWeek.entries.associateWith(plan::weekLessons)
                    val conflicts = ScheduleConflictValidator.findConflicts(week, Store.events(context, plan.classId), Store.dailySchedules(context, plan.classId))
                    val orderIssues = ScheduleConflictValidator.findLessonOrderIssues(week)
                    val candidate = ClassScheduleRepository.schedule(context, plan.classId).copy(plan = plan)
                    val rooms = Store.roomConflicts(context, candidate)
                    val message = buildList {
                        if (conflicts.isNotEmpty()) add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
                        if (rooms.isNotEmpty()) add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(rooms)}")
                        if (orderIssues.isNotEmpty()) add("Проверь порядок уроков:\n${orderIssues.joinToString("\n")}")
                        if (DayOfWeek.entries.any { d ->
                            val profile = plan.schedules.firstOrNull { it.id == (plan.weekdayScheduleIds[d] ?: plan.defaultScheduleId) }
                            plan.subjectsByDay[d].orEmpty().count(String::isNotBlank) > (profile?.bells?.size ?: 0)
                        }) add("Есть предметы без соответствующего звонка.")
                    }
                    message.joinToString("\n\n").ifBlank { null }
                }
                if (warning != null) {
                    _state.update { it.copy(confirmation = "$warning\n\nСохранить всё равно?") }
                } else persist(plan)
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Не удалось проверить расписание.") }
            }
        }
    }

    fun confirmSave() {
        dismissConfirmation()
        _state.value.plan?.let(::persist)
    }

    private fun persist(plan: LocalSchedulePlan) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    Store.saveLocalSchedulePlan(context, plan)
                    requestWidgetRefresh(context)
                    ReminderScheduler.scheduleNext(context)
                }
                _state.update { it.copy(error = "Расписания сохранены") }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Не удалось сохранить расписания.") }
            }
        }
    }
}

data class ScheduleCopyUiState(
    val loading: Boolean = true,
    val classes: List<SchoolClass> = emptyList(),
    val source: Int = 0,
    val target: Int = 1,
    val confirmation: String? = null,
    val error: String = "",
    val copied: Boolean = false,
)

class ScheduleCopyViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ScheduleCopyUiState())
    val state = _state.asStateFlow()
    private var pendingCopy = false

    fun load() {
        if (!_state.value.loading) return
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                val classes = Store.schoolClasses(context)
                val source = classes.indexOfFirst { it.id == Store.selectedClassId(context) }.coerceAtLeast(0)
                Triple(classes, source, classes.indices.firstOrNull { it != source } ?: source)
            }
            _state.value = ScheduleCopyUiState(false, data.first, data.second, data.third)
        }
    }

    fun chooseSource(index: Int) = _state.update { it.copy(source = index, error = "") }
    fun chooseTarget(index: Int) = _state.update { it.copy(target = index, error = "") }

    fun requestCopy() {
        val current = _state.value
        val source = current.classes.getOrNull(current.source) ?: return
        val target = current.classes.getOrNull(current.target) ?: return
        if (source.id == target.id) {
            _state.update { it.copy(error = "Выбери разные классы.") }
            return
        }
        viewModelScope.launch {
            val warning = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                val sourceData = ClassScheduleRepository.schedule(context, source.id)
                val targetData = ClassScheduleRepository.schedule(context, target.id)
                val conflicts = Store.roomConflicts(context, targetData.copy(plan = sourceData.plan.independentCopyForClass(target.id)))
                if (conflicts.isEmpty()) null else
                    "${ClassScheduleConflictValidator.describeRoomConflicts(conflicts)}\n\nСохранить несмотря на конфликт кабинетов?"
            }
            pendingCopy = true
            _state.update { it.copy(confirmation = buildString {
                append("Заменить недельное расписание класса ${target.name} расписанием ${source.name}?")
                if (warning != null) append("\n\n").append(warning)
            }) }
        }
    }

    fun confirmCopy() {
        if (!pendingCopy) return
        pendingCopy = false
        val current = _state.value
        val source = current.classes[current.source]
        val target = current.classes[current.target]
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Store.copyWeeklySchedule(getApplication<Application>(), source.id, target.id) }
                _state.update { it.copy(confirmation = null, copied = true) }
            } catch (error: Exception) {
                _state.update { it.copy(confirmation = null, error = error.message ?: "Не удалось скопировать расписание.") }
            }
        }
    }

    fun dismissConfirmation() {
        pendingCopy = false
        _state.update { it.copy(confirmation = null) }
    }
}

data class DailyScheduleUiState(
    val loading: Boolean = true,
    val classId: String = "",
    val className: String = "",
    val input: String = "",
    val feedback: String = "",
    val feedbackIsError: Boolean = false,
    val preview: DailySchedule? = null,
    val saved: List<DailySchedule> = emptyList(),
    val confirmation: String? = null,
)

class DailyScheduleViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(DailyScheduleUiState())
    val state = _state.asStateFlow()
    private var pendingSave: DailySchedule? = null
    private var pendingDelete: LocalDate? = null
    private var baseWeek: Map<DayOfWeek, List<Lesson>> = emptyMap()

    fun load(requestedClassId: String?) {
        if (requestedClassId != null && _state.value.classId == requestedClassId && !_state.value.loading) return
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val classId = requestedClassId ?: Store.selectedClassId(context)
                    val schoolClass = Store.schoolClasses(context).first { it.id == classId }
                    DailyData(classId, schoolClass.name, Store.scheduleWeek(context, classId), Store.dailySchedules(context, classId))
                }
                baseWeek = data.week
                _state.value = DailyScheduleUiState(false, data.classId, data.className, saved = data.saved)
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, feedback = error.message ?: "Не удалось загрузить изменения.", feedbackIsError = true) }
            }
        }
    }

    fun changeInput(value: String) {
        _state.update { it.copy(input = value) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                DailyScheduleParser.parse(value, baseWeek)
            }
            if (_state.value.input != value) return@launch
            if (result.schedule == null) {
                _state.update { it.copy(preview = null, feedback = result.errors.firstOrNull().orEmpty(), feedbackIsError = true) }
            } else {
                val schedule = result.schedule
                val weekday = dayName(schedule.date.dayOfWeek)
                val preview = buildString {
                    appendLine("$weekday · ${schedule.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
                    schedule.slots.forEach { slot ->
                        appendLine("${slot.number}. ${formatTime(slot.start)}–${formatTime(slot.end)}  ${slot.subject ?: "Урока нет"}" +
                            (slot.room?.let { " · Кабинет $it" } ?: ""))
                    }
                }.trimEnd()
                _state.update { it.copy(preview = schedule, feedback = preview, feedbackIsError = false) }
            }
        }
    }

    fun clipboardEmpty() = _state.update { it.copy(feedback = "В буфере обмена нет текста.", feedbackIsError = true) }

    fun save() {
        val current = _state.value
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                DailyScheduleParser.parse(current.input, baseWeek)
            }
            val schedule = parsed.schedule
            if (schedule == null) {
                _state.update { it.copy(feedback = parsed.errors.joinToString("\n"), feedbackIsError = true) }
                return@launch
            }
            val warning = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                val schedules = Store.dailySchedules(context, current.classId).filterNot { it.date == schedule.date } + schedule
                val candidate = ClassScheduleRepository.schedule(context, current.classId).copy(dailySchedules = schedules)
                val conflicts = ScheduleConflictValidator.findConflicts(
                    DayOfWeek.entries.associateWith(candidate.plan::weekLessons), candidate.events, schedules,
                )
                val rooms = Store.roomConflicts(context, candidate)
                buildList {
                    if (conflicts.isNotEmpty()) add("Пересечения в расписании:\n${ScheduleConflictValidator.describe(conflicts)}")
                    if (rooms.isNotEmpty()) add("Конфликт кабинета:\n${ClassScheduleConflictValidator.describeRoomConflicts(rooms)}")
                }.joinToString("\n\n").ifBlank { null }
            }
            if (warning != null) {
                pendingSave = schedule
                _state.update { it.copy(confirmation = "$warning\n\nСохранить расписание несмотря на конфликт?") }
            } else persist(schedule)
        }
    }

    fun confirmSave() {
        val schedule = pendingSave ?: return
        pendingSave = null
        _state.update { it.copy(confirmation = null) }
        persist(schedule)
    }

    fun requestDelete(date: LocalDate) {
        pendingDelete = date
        _state.update { it.copy(confirmation = "Удалить разовые изменения на ${date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))}?") }
    }

    fun confirmDelete() {
        val date = pendingDelete ?: return
        pendingDelete = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Store.deleteDailySchedule(getApplication<Application>(), date, _state.value.classId) }
            reloadSaved()
            _state.update { it.copy(confirmation = null) }
        }
    }

    fun dismissConfirmation() {
        pendingSave = null
        pendingDelete = null
        _state.update { it.copy(confirmation = null) }
    }

    fun loadForEdit(schedule: DailySchedule) {
        val weekday = dayName(schedule.date.dayOfWeek)
        val text = buildString {
            appendLine("$weekday ${schedule.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy"))}")
            schedule.slots.forEach { slot ->
                appendLine("${slot.number}. ${slot.subject ?: "Нет"}" + (slot.room?.let { " — Кабинет $it" } ?: ""))
            }
        }.trimEnd()
        changeInput(text)
    }

    private fun persist(schedule: DailySchedule) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Store.saveDailySchedule(getApplication<Application>(), schedule, _state.value.classId) }
                reloadSaved()
                _state.update { it.copy(input = "", feedback = "Расписание сохранено на ${schedule.date}", feedbackIsError = false) }
            } catch (error: Exception) {
                _state.update { it.copy(feedback = error.message ?: "Не удалось сохранить расписание.", feedbackIsError = true) }
            }
        }
    }

    private suspend fun reloadSaved() {
        val schedules = withContext(Dispatchers.IO) { Store.dailySchedules(getApplication<Application>(), _state.value.classId) }
        _state.update { it.copy(saved = schedules) }
    }

    private data class DailyData(
        val classId: String,
        val className: String,
        val week: Map<DayOfWeek, List<Lesson>>,
        val saved: List<DailySchedule>,
    )
}

data class DayScheduleUiState(
    val loading: Boolean = true,
    val classId: String = "",
    val className: String = "",
    val date: LocalDate = LocalDate.now(),
    val lessons: List<Lesson> = emptyList(),
    val dailyChanges: DailySchedule? = null,
    val now: LocalDateTime = LocalDateTime.now(),
)

class DayScheduleViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(DayScheduleUiState())
    val state = _state.asStateFlow()
    private var loadVersion = 0

    fun load(requestedClassId: String?, date: LocalDate) {
        val version = ++loadVersion
        _state.update { it.copy(date = date, loading = true) }
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                val classId = requestedClassId ?: Store.selectedClassId(context)
                val name = Store.schoolClasses(context).first { it.id == classId }.name
                val planner = Store.planner(context, classId)
                DayData(classId, name, planner.lessonsOn(date), Store.dailySchedules(context, classId).firstOrNull { it.date == date })
            }
            if (version != loadVersion) return@launch
            _state.value = DayScheduleUiState(false, data.classId, data.className, date, data.lessons, data.dailyChanges)
        }
    }

    fun selectDate(date: LocalDate) {
        val classId = _state.value.classId
        if (classId.isNotBlank()) load(classId, date)
    }

    private data class DayData(
        val classId: String,
        val className: String,
        val lessons: List<Lesson>,
        val dailyChanges: DailySchedule?,
    )
}

private fun String.toLocalTimeOrNull(): LocalTime? {
    val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(trim()) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return LocalTime.of(hour, minute)
}
private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("ru"))
    .replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }
