package ru.lessonwidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import ru.lessonwidget.CustomEvent
import ru.lessonwidget.EventRepeatFrequency
import ru.lessonwidget.EventsPicker
import ru.lessonwidget.EventsUiState
import ru.lessonwidget.formatTime
import ru.lessonwidget.uiSuccess
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val eventDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val eventRussian = Locale.forLanguageTag("ru")
private val repeatOptions = listOf(
    EventRepeatFrequency.ONCE to "Один раз",
    EventRepeatFrequency.DAILY to "Каждый день",
    EventRepeatFrequency.WEEKLY to "По дням недели",
    EventRepeatFrequency.MONTHLY to "Ежемесячно",
)

@Composable
fun EventsScreen(
    state: EventsUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onDateClick: () -> Unit,
    onStartClick: () -> Unit,
    onEndClick: () -> Unit,
    onRepeatUntilClick: () -> Unit,
    onFrequencyChange: (EventRepeatFrequency) -> Unit,
    onWeekdayToggle: (DayOfWeek) -> Unit,
    onExcludedDatesChange: (String) -> Unit,
    onToggleEditor: () -> Unit,
    onSave: () -> Unit,
    onDismissMessage: () -> Unit,
    onEdit: (CustomEvent) -> Unit,
    onDelete: (CustomEvent, Boolean) -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmConflict: () -> Unit,
    onCancelConflict: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onTimeSelected: (LocalTime) -> Unit,
    onDismissPicker: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.medium),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = onBack)
            Column(modifier = Modifier.weight(1f)) {
                Text("Дополнительные занятия", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (state.className.isBlank()) "События и консультации по датам"
                    else "Класс ${state.className} · события и консультации по датам",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.isLoading) LoadingState("Загружаем события…")
        state.errorMessage?.let { message ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = LessonlySpacing.regular,
                        vertical = LessonlySpacing.small,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        message,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = onDismissMessage) { Text("Закрыть") }
                }
            }
        }

        if (!state.isLoading) {
            EventLists(state = state, onEdit = onEdit, onDelete = onDelete)
            Button(
                onClick = onToggleEditor,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(if (state.editorExpanded) "Скрыть форму" else "＋ Добавить событие")
            }
            if (state.editorExpanded) {
                EventEditor(
                    state = state,
                    onTitleChange = onTitleChange,
                    onDateClick = onDateClick,
                    onStartClick = onStartClick,
                    onEndClick = onEndClick,
                    onRepeatUntilClick = onRepeatUntilClick,
                    onFrequencyChange = onFrequencyChange,
                    onWeekdayToggle = onWeekdayToggle,
                    onExcludedDatesChange = onExcludedDatesChange,
                    onSave = onSave,
                )
            }
        }
    }

    state.pendingConflictMessage?.let { message ->
        LessonlyAlertDialog(
            onDismissRequest = onCancelConflict,
            title = { Text("Есть пересечение по времени") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = onConfirmConflict) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = onCancelConflict) { Text("Проверить") }
            },
        )
    }
    state.deleteConfirmation?.let { event ->
        LessonlyAlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text("Удалить событие?") },
            text = { Text(event.title) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) { Text("Отмена") }
            },
        )
    }

    EventPickerDialogs(
        state = state,
        onDateSelected = onDateSelected,
        onTimeSelected = onTimeSelected,
        onDismiss = onDismissPicker,
    )
}

@Composable
private fun EventLists(
    state: EventsUiState,
    onEdit: (CustomEvent) -> Unit,
    onDelete: (CustomEvent, Boolean) -> Unit,
) {
    if (state.events.isEmpty()) {
        EmptyState(
            "Событий пока нет",
            "Добавь занятие ниже — оно появится в расписании по дате.",
        )
        return
    }

    val today = LocalDate.now()
    val nowTime = LocalTime.now()
    val upcoming = (0L..60L).asSequence()
        .map(today::plusDays)
        .flatMap { day ->
            state.events.asSequence()
                .filter { it.occursOn(day) && (day != today || it.end.isAfter(nowTime)) }
                .map { day to it }
        }
        .take(24)
        .toList()

    if (upcoming.isEmpty()) {
        EmptyState("Ближайших событий нет", "Добавленные события будут сгруппированы по дате.")
    } else {
        upcoming.groupBy { it.first }.forEach { (date, entries) ->
            val label = when (date) {
                today -> "Сегодня"
                today.plusDays(1) -> "Завтра"
                else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", eventRussian))
                    .replaceFirstChar { it.titlecase(eventRussian) }
            }
            SectionHeader(label)
            entries.forEach { (eventDate, event) ->
                TimelineEventRow(
                    eventDate = eventDate,
                    event = event,
                    today = today,
                    onEdit = { onEdit(event) },
                    onDelete = { onDelete(event, true) },
                )
            }
        }
    }

    val pastEvents = state.events.filter {
        it.repeatFrequency == EventRepeatFrequency.ONCE &&
            it.date != null && it.date.isBefore(today)
    }
    if (pastEvents.isNotEmpty()) {
        SectionHeader("Прошедшие события")
        pastEvents.forEach { event ->
            ManagedEventRow(event, onEdit = { onEdit(event) }, onDelete = { onDelete(event, false) })
        }
    }

    val listedIds = upcoming.mapTo(mutableSetOf()) { it.second.id } + pastEvents.map { it.id }
    val otherEvents = state.events.filter { it.id !in listedIds }
    if (otherEvents.isNotEmpty()) {
        SectionHeader("Другие события")
        otherEvents.forEach { event ->
            ManagedEventRow(event, onEdit = { onEdit(event) }, onDelete = { onDelete(event, false) })
        }
    }
}

@Composable
private fun TimelineEventRow(
    eventDate: LocalDate,
    event: CustomEvent,
    today: LocalDate,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(24.dp).padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier = Modifier.size(9.dp),
                shape = CircleShape,
                color = if (eventDate == today) MaterialTheme.colorScheme.primary
                else Color(context.uiSuccess()),
            ) {}
            Spacer(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .width(1.dp)
                    .height(42.dp)
                    .background(MaterialTheme.colorScheme.outline),
            )
        }
        ManagedEventRow(
            event = event,
            eventDate = eventDate,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ManagedEventRow(
    event: CustomEvent,
    eventDate: LocalDate? = null,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember(event.id) { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    event.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (eventDate != null) {
                    BoxMenu(
                        expanded = menuExpanded,
                        onExpand = { menuExpanded = true },
                        onDismiss = { menuExpanded = false },
                        onEdit = onEdit,
                        onDelete = onDelete,
                    )
                }
            }
            Text(
                text = if (eventDate != null) {
                    buildString {
                        append("${formatTime(event.start)}–${formatTime(event.end)}")
                        if (event.repeatFrequency != EventRepeatFrequency.ONCE) {
                            append(" · ${repeatSummary(event)}")
                        }
                    }
                } else describeEvent(event),
                modifier = Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (eventDate == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onEdit) { Text("Изменить") }
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Удалить") }
                }
            }
        }
    }
}

@Composable
private fun BoxMenu(
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    androidx.compose.foundation.layout.Box {
        TextButton(onClick = onExpand, modifier = Modifier.size(40.dp)) {
            Text("⋮", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.medium,
        ) {
            DropdownMenuItem(
                text = { Text("Изменить") },
                onClick = { onDismiss(); onEdit() },
            )
            DropdownMenuItem(
                text = { Text("Удалить") },
                onClick = { onDismiss(); onDelete() },
            )
        }
    }
}

@Composable
private fun EventEditor(
    state: EventsUiState,
    onTitleChange: (String) -> Unit,
    onDateClick: () -> Unit,
    onStartClick: () -> Unit,
    onEndClick: () -> Unit,
    onRepeatUntilClick: () -> Unit,
    onFrequencyChange: (EventRepeatFrequency) -> Unit,
    onWeekdayToggle: (DayOfWeek) -> Unit,
    onExcludedDatesChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            Text(
                if (state.editingEventId == null) "Дополнительное занятие" else "Изменить занятие",
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedTextField(
                value = state.title,
                onValueChange = onTitleChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Название") },
                placeholder = { Text("Например, консультация по алгебре") },
                minLines = 1,
                maxLines = 3,
            )
            OutlinedButton(onClick = onDateClick, modifier = Modifier.fillMaxWidth()) {
                Text("Дата: ${state.date.format(eventDateFormat)} (${weekdayName(state.date)})")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onStartClick, modifier = Modifier.weight(1f)) {
                    Text("Начало: ${formatTime(state.start)}")
                }
                OutlinedButton(onClick = onEndClick, modifier = Modifier.weight(1f)) {
                    Text("Конец: ${formatTime(state.end)}")
                }
            }
            Text("Повторение", style = MaterialTheme.typography.bodyMedium)
            RepeatFrequencyMenu(state.frequency, onFrequencyChange)
            if (state.frequency == EventRepeatFrequency.WEEKLY) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DayOfWeek.entries.chunked(2).forEach { days ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            days.forEach { day ->
                                FilterChip(
                                    selected = day in state.weekdays,
                                    onClick = { onWeekdayToggle(day) },
                                    label = {
                                        Text(
                                            day.getDisplayName(TextStyle.SHORT, eventRussian)
                                                .removeSuffix(".")
                                                .replaceFirstChar { it.titlecase(eventRussian) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (state.frequency != EventRepeatFrequency.ONCE) {
                OutlinedButton(onClick = onRepeatUntilClick, modifier = Modifier.fillMaxWidth()) {
                    Text(state.repeatUntil?.let { "Повторять до ${it.format(eventDateFormat)}" }
                        ?: "Без даты окончания")
                }
                OutlinedTextField(
                    value = state.excludedDates,
                    onValueChange = onExcludedDatesChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Исключить даты") },
                    placeholder = { Text("08.12.2026, 15.12.2026") },
                    minLines = 1,
                    maxLines = 3,
                )
            }
            Button(
                onClick = onSave,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        state.isSaving -> "Сохраняем…"
                        state.editingEventId == null -> "Добавить занятие"
                        else -> "Сохранить изменения"
                    },
                )
            }
        }
    }
}

@Composable
private fun RepeatFrequencyMenu(
    frequency: EventRepeatFrequency,
    onFrequencyChange: (EventRepeatFrequency) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(repeatOptions.first { it.first == frequency }.second)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.medium,
        ) {
            repeatOptions.forEach { (option, title) ->
                DropdownMenuItem(
                    text = { Text(title) },
                    onClick = {
                        expanded = false
                        onFrequencyChange(option)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventPickerDialogs(
    state: EventsUiState,
    onDateSelected: (LocalDate) -> Unit,
    onTimeSelected: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    when (state.picker) {
        EventsPicker.EVENT_DATE, EventsPicker.REPEAT_UNTIL -> {
            val picker = state.picker
            val initialDate = if (picker == EventsPicker.REPEAT_UNTIL) {
                state.repeatUntil ?: state.date.plusMonths(1)
            } else state.date
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onDateSelected(
                                Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate(),
                            )
                        } ?: onDismiss()
                    }) { Text("Выбрать") }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                },
            ) {
                Column {
                    Text(
                        if (picker == EventsPicker.REPEAT_UNTIL) "Повторять до" else "Дата события",
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    DatePicker(state = pickerState)
                }
            }
        }
        EventsPicker.START_TIME, EventsPicker.END_TIME -> {
            val initial = if (state.picker == EventsPicker.START_TIME) state.start else state.end
            val timePickerState = rememberTimePickerState(
                initialHour = initial.hour,
                initialMinute = initial.minute,
                is24Hour = true,
            )
            LessonlyAlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(if (state.picker == EventsPicker.START_TIME) "Начало события" else "Конец события")
                },
                text = { TimePicker(state = timePickerState) },
                confirmButton = {
                    TextButton(onClick = {
                        onTimeSelected(LocalTime.of(timePickerState.hour, timePickerState.minute))
                    }) { Text("Выбрать") }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
            )
        }
        null -> Unit
    }
}

@Composable
private fun LoadingState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Text(message, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun describeEvent(event: CustomEvent): String {
    val time = "${formatTime(event.start)} – ${formatTime(event.end)}"
    val repeatStart = event.repeatFrom?.format(eventDateFormat) ?: "без ограничения по началу"
    val recurrence = when (event.repeatFrequency) {
        EventRepeatFrequency.ONCE -> event.date?.let {
            "${it.format(eventDateFormat)} (${weekdayName(it)})"
        } ?: "Разовое событие"
        EventRepeatFrequency.DAILY -> "ежедневно с $repeatStart"
        EventRepeatFrequency.WEEKLY -> {
            val days = event.repeatWeekdays.ifEmpty { setOfNotNull(event.weekday) }
                .sortedBy { it.value }
                .joinToString(", ") { it.getDisplayName(TextStyle.FULL_STANDALONE, eventRussian) }
            "по дням: $days, с $repeatStart"
        }
        EventRepeatFrequency.MONTHLY -> "ежемесячно с $repeatStart"
    }
    val until = event.repeatUntil?.let { " до ${it.format(eventDateFormat)}" }.orEmpty()
    val exclusions = if (event.excludedDates.isEmpty()) "" else
        " · кроме ${event.excludedDates.sorted().joinToString { it.format(eventDateFormat) }}"
    return "$recurrence$until · $time$exclusions"
}

private fun repeatSummary(event: CustomEvent): String = when (event.repeatFrequency) {
    EventRepeatFrequency.ONCE -> "Разовое"
    EventRepeatFrequency.DAILY -> "Ежедневно"
    EventRepeatFrequency.WEEKLY -> event.repeatWeekdays.ifEmpty { setOfNotNull(event.weekday) }
        .sortedBy { it.value }
        .joinToString(", ") {
            it.getDisplayName(TextStyle.SHORT, eventRussian).removeSuffix(".")
        }
        .ifBlank { "Еженедельно" }
    EventRepeatFrequency.MONTHLY -> "Ежемесячно"
}

private fun weekdayName(date: LocalDate) =
    date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, eventRussian)
