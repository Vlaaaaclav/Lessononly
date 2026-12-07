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
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

enum class EventsPicker {
    EVENT_DATE,
    START_TIME,
    END_TIME,
    REPEAT_UNTIL,
}

data class EventsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val className: String = "",
    val events: List<CustomEvent> = emptyList(),
    val title: String = "",
    val date: LocalDate = LocalDate.now(),
    val start: LocalTime = LocalTime.of(15, 0),
    val end: LocalTime = LocalTime.of(15, 40),
    val frequency: EventRepeatFrequency = EventRepeatFrequency.ONCE,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val repeatUntil: LocalDate? = null,
    val excludedDates: String = "",
    val editorExpanded: Boolean = false,
    val editingEventId: String? = null,
    val picker: EventsPicker? = null,
    val errorMessage: String? = null,
    val pendingConflictMessage: String? = null,
    val pendingEvents: List<CustomEvent>? = null,
    val deleteConfirmation: CustomEvent? = null,
)

class EventsViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(EventsUiState())
    val uiState = _uiState.asStateFlow()
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val classes = Store.schoolClasses(context)
                    val selectedClassId = Store.selectedClassId(context)
                    val schoolClass = classes.firstOrNull { it.id == selectedClassId }
                    Pair(
                        schoolClass?.name.orEmpty(),
                        Store.events(context),
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        className = data.first,
                        events = sortEvents(data.second),
                        errorMessage = null,
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Не удалось загрузить события.",
                    )
                }
            }
        }
    }

    fun setTitle(value: String) = _uiState.update { it.copy(title = value) }

    fun setExcludedDates(value: String) = _uiState.update { it.copy(excludedDates = value) }

    fun setFrequency(value: EventRepeatFrequency) =
        _uiState.update { it.copy(frequency = value) }

    fun toggleWeekday(day: DayOfWeek) = _uiState.update { state ->
        state.copy(
            weekdays = if (day in state.weekdays) state.weekdays - day else state.weekdays + day,
        )
    }

    fun toggleEditor() = _uiState.update { it.copy(editorExpanded = !it.editorExpanded) }

    fun showDatePicker() = _uiState.update { it.copy(picker = EventsPicker.EVENT_DATE) }

    fun showStartPicker() = _uiState.update { it.copy(picker = EventsPicker.START_TIME) }

    fun showEndPicker() = _uiState.update { it.copy(picker = EventsPicker.END_TIME) }

    fun showRepeatUntilPicker() = _uiState.update { it.copy(picker = EventsPicker.REPEAT_UNTIL) }

    fun dismissPicker() = _uiState.update { it.copy(picker = null) }

    fun setDate(value: LocalDate) = _uiState.update { state ->
        when (state.picker) {
            EventsPicker.EVENT_DATE -> state.copy(date = value, picker = null)
            EventsPicker.REPEAT_UNTIL -> state.copy(repeatUntil = value, picker = null)
            else -> state.copy(picker = null)
        }
    }

    fun setTime(value: LocalTime) = _uiState.update { state ->
        when (state.picker) {
            EventsPicker.START_TIME -> state.copy(start = value, picker = null)
            EventsPicker.END_TIME -> state.copy(end = value, picker = null)
            else -> state.copy(picker = null)
        }
    }

    fun saveEvent() {
        val state = _uiState.value
        if (state.isSaving) return
        val title = state.title.trim()
        if (title.isEmpty()) {
            showError("Введи название")
            return
        }
        if (!state.end.isAfter(state.start)) {
            showError("Конец должен быть позже начала")
            return
        }
        val selectedWeekdays = DayOfWeek.entries.filterTo(linkedSetOf()) { it in state.weekdays }
        if (state.frequency == EventRepeatFrequency.WEEKLY && selectedWeekdays.isEmpty()) {
            showError("Выбери хотя бы один день недели")
            return
        }
        val excludedDates = try {
            state.excludedDates
                .split(',', ';', '\n')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .map { LocalDate.parse(it, dateFormat) }
                .toSet()
        } catch (_: DateTimeParseException) {
            showError("Проверь формат исключений: дд.мм.гггг")
            return
        }
        val event = CustomEvent(
            id = state.editingEventId ?: UUID.randomUUID().toString(),
            title = title,
            start = state.start,
            end = state.end,
            date = state.date.takeIf { state.frequency == EventRepeatFrequency.ONCE },
            weekday = if (state.frequency == EventRepeatFrequency.WEEKLY) selectedWeekdays.first() else null,
            repeatFrequency = state.frequency,
            repeatWeekdays = selectedWeekdays,
            repeatFrom = state.date.takeUnless { state.frequency == EventRepeatFrequency.ONCE },
            repeatUntil = state.repeatUntil.takeUnless { state.frequency == EventRepeatFrequency.ONCE },
            excludedDates = excludedDates,
        )
        val validationError = event.validationError()
        if (validationError != null) {
            showError(validationError)
            return
        }

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val (updated, conflicts) = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val oldEvents = Store.events(context)
                    val updatedEvents = if (state.editingEventId == null) {
                        oldEvents + event
                    } else {
                        oldEvents.map { old ->
                            if (old.id == state.editingEventId) {
                                event.copy(
                                    source = old.source,
                                    externalId = old.externalId,
                                    profileId = old.profileId,
                                    syncedAtMillis = old.syncedAtMillis,
                                    teacherNames = old.teacherNames,
                                    lessonTheme = old.lessonTheme,
                                    subjectId = old.subjectId,
                                    assignmentIds = old.assignmentIds,
                                    lessonNumber = old.lessonNumber,
                                    userModified = old.source == EventSource.NETSCHOOL,
                                )
                            } else old
                        }
                    }
                    val conflicts = ScheduleConflictValidator.findConflicts(
                        Store.scheduleWeek(context),
                        updatedEvents,
                        Store.dailySchedules(context),
                    )
                    updatedEvents to conflicts
                }
                if (conflicts.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            pendingEvents = updated,
                            pendingConflictMessage = ScheduleConflictValidator.describe(conflicts),
                        )
                    }
                } else {
                    persist(updated)
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = error.message ?: "Не удалось сохранить событие.",
                    )
                }
            }
        }
    }

    fun confirmConflictSave() {
        val events = _uiState.value.pendingEvents ?: return
        _uiState.update { it.copy(pendingEvents = null, pendingConflictMessage = null, isSaving = true) }
        persist(events)
    }

    fun cancelConflictSave() {
        _uiState.update {
            it.copy(pendingEvents = null, pendingConflictMessage = null, isSaving = false)
        }
    }

    fun editEvent(event: CustomEvent) {
        val date = event.date ?: event.repeatFrom ?: event.weekday?.let {
            LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(it))
        } ?: LocalDate.now()
        _uiState.update {
            it.copy(
                title = event.title,
                date = date,
                start = event.start,
                end = event.end,
                frequency = event.repeatFrequency,
                weekdays = event.repeatWeekdays.ifEmpty {
                    setOfNotNull(event.weekday)
                },
                repeatUntil = event.repeatUntil,
                excludedDates = event.excludedDates.sorted().joinToString(", ") {
                    it.format(dateFormat)
                },
                editorExpanded = true,
                editingEventId = event.id,
                errorMessage = null,
            )
        }
    }

    fun deleteEvent(event: CustomEvent, requireConfirmation: Boolean) {
        if (requireConfirmation) {
            _uiState.update { it.copy(deleteConfirmation = event) }
        } else {
            removeEvent(event.id)
        }
    }

    fun confirmDelete() {
        val id = _uiState.value.deleteConfirmation?.id ?: return
        _uiState.update { it.copy(deleteConfirmation = null) }
        removeEvent(id)
    }

    fun cancelDelete() = _uiState.update { it.copy(deleteConfirmation = null) }

    fun dismissMessage() = _uiState.update { it.copy(errorMessage = null) }

    private fun removeEvent(id: String) {
        viewModelScope.launch {
            try {
                val events = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    Store.events(context).filterNot { it.id == id }.also { Store.saveEvents(context, it) }
                }
                _uiState.update { state ->
                    val editingDeleted = state.editingEventId == id
                    state.copy(
                        events = sortEvents(events),
                        title = if (editingDeleted) "" else state.title,
                        frequency = if (editingDeleted) EventRepeatFrequency.ONCE else state.frequency,
                        repeatUntil = if (editingDeleted) null else state.repeatUntil,
                        excludedDates = if (editingDeleted) "" else state.excludedDates,
                        editingEventId = if (editingDeleted) null else state.editingEventId,
                        editorExpanded = if (editingDeleted) false else state.editorExpanded,
                        errorMessage = null,
                    )
                }
            } catch (error: Exception) {
                showError(error.message ?: "Не удалось удалить событие.")
            }
        }
    }

    private fun persist(events: List<CustomEvent>) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.saveEvents(getApplication<Application>(), events)
                }
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        isSaving = false,
                        events = sortEvents(events),
                        title = "",
                        frequency = EventRepeatFrequency.ONCE,
                        repeatUntil = null,
                        excludedDates = "",
                        editingEventId = null,
                        editorExpanded = false,
                        pendingEvents = null,
                        pendingConflictMessage = null,
                        errorMessage = null,
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = error.message ?: "Не удалось сохранить событие.",
                    )
                }
            }
        }
    }

    private fun showError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    private fun sortEvents(events: List<CustomEvent>) = events.sortedWith(
        compareBy<CustomEvent>(
            { it.date == null },
            { it.date ?: LocalDate.MAX },
            { it.weekday?.value ?: 0 },
            { it.start },
        ),
    )
}
