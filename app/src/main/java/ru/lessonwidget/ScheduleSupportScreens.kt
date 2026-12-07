package ru.lessonwidget

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import ru.lessonwidget.ui.LessonlySpacing
import ru.lessonwidget.ui.LessonlyAlertDialog
import ru.lessonwidget.ui.SubjectIcon

private val scheduleDays = DayOfWeek.entries
private val ruLocale = Locale.forLanguageTag("ru")
private fun DayOfWeek.ruName() = getDisplayName(TextStyle.FULL_STANDALONE, ruLocale)
    .replaceFirstChar { it.titlecase(ruLocale) }
private fun LocalDate.ruDayLabel() = format(DateTimeFormatter.ofPattern("d MMMM yyyy", ruLocale))
private fun LocalDate.toPickerMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
private fun pickerMillisDate(millis: Long) = java.time.Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun SupportPage(title: String, subtitle: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.regular),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Назад") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

@Composable
private fun SupportCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            Modifier.padding(LessonlySpacing.regular),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            content = content,
        )
    }
}

@Composable
private fun SupportButton(text: String, onClick: () -> Unit) = SupportButton(text, onClick, Modifier)

@Composable
private fun SupportButton(text: String, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.fillMaxWidth()) { Text(text) }
}

@Composable
private fun SupportInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    multiline: Boolean = false,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        minLines = if (multiline) 5 else 1,
        maxLines = if (multiline) 16 else 1,
        enabled = enabled,
    )
}

@Composable
private fun SupportChoice(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(options.getOrNull(selected).orEmpty(), modifier = Modifier.weight(1f))
            Text("⌄")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.medium,
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    expanded = false
                    onSelect(index)
                })
            }
        }
    }
}

@Composable
private fun SupportConfirm(message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    LessonlyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Подтверждение") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Продолжить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun ScheduleEditScreen(
    state: ScheduleEditUiState,
    viewModel: ScheduleEditViewModel,
    onBack: () -> Unit,
    onPickFile: () -> Unit,
    onPickImage: () -> Unit,
) {
    var copyDaySource by remember { mutableStateOf<DayOfWeek?>(null) }
    var showOcrConsent by remember { mutableStateOf(false) }
    var deleteLesson by remember { mutableStateOf<Pair<DayOfWeek, Int>?>(null) }
    if (state.saved) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
    }
    SupportPage(
        "Обычное расписание",
        if (state.loading) "Загрузка…" else "Класс ${state.className} · настрой уроки и кабинеты или отредактируй расписание текстом.",
        onBack,
    ) {
        if (!state.loading) {
            SupportCard {
                Text(if (state.textMode) "Режим: исходный текст" else "Режим: по дням", fontWeight = FontWeight.SemiBold)
                SupportButton("Редактировать текстом") { viewModel.setTextMode(true) }
                SupportButton("Редактировать по дням") { viewModel.setTextMode(false) }
            }
            if (state.textMode) {
                SupportCard {
                    Text("Формат: заголовок дня, затем строки «8:00-8:40 — Предмет».")
                    SupportInput(state.text, viewModel::changeText, "Текст расписания", multiline = true)
                    SupportChoice(
                        "Стратегия импорта",
                        listOf("Замена", "Объединение", "Добавить отсутствующие"),
                        state.importStrategy.ordinal,
                    ) { selected ->
                        viewModel.setImportStrategy(ScheduleImportStrategy.entries[selected])
                    }
                    if (state.importPreview.isNotBlank()) {
                        Text(
                            state.importPreview,
                            color = if (state.importPreview.contains("Предварительная проверка пройдена")) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                    SupportButton("Загрузить из файла (.txt)", onPickFile)
                    SupportButton("Распознать с фото или скриншота") { showOcrConsent = true }
                }
            } else {
                SupportCard {
                    SupportChoice("День недели", scheduleDays.map(DayOfWeek::ruName), scheduleDays.indexOf(state.day), { viewModel.selectDay(scheduleDays[it]) })
                }
                val lessons = state.week[state.day].orEmpty()
                if (lessons.isEmpty()) {
                    SupportCard {
                        Text("На этот день уроков пока нет.")
                        Text("Нажми «+ Добавить урок», чтобы начать.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                lessons.forEachIndexed { index, lesson ->
                    key(lesson.id) {
                    SupportCard {
                        val numberedPosition = lessons.take(index + 1).count { it.isNumberedLesson }
                        Text(
                            when {
                                lesson.subject.equals("Линейка", true) -> "Линейка"
                                lesson.subject.startsWith("0.") -> "Нулевой урок"
                                !lesson.isNumberedLesson -> "Дополнительный интервал"
                                else -> "Урок ${lesson.lessonNumber ?: numberedPosition}"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeInput(lesson.start.toString(), "Начало") { raw ->
                                viewModel.editLessonTime(state.day, index, true, raw)
                            }
                            TimeInput(lesson.end.toString(), "Окончание") { raw ->
                                viewModel.editLessonTime(state.day, index, false, raw)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickTimeControls(
                                onMinus = { viewModel.adjustLessonTime(state.day, index, true, -5) },
                                onPlus = { viewModel.adjustLessonTime(state.day, index, true, 5) },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickTimeControls(
                                onMinus = { viewModel.adjustLessonTime(state.day, index, false, -5) },
                                onPlus = { viewModel.adjustLessonTime(state.day, index, false, 5) },
                            )
                        }
                        Text("Быстрая продолжительность", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(35L, 40L, 45L).forEach { duration ->
                                SupportButton("${duration} мин", {
                                    viewModel.setLessonDuration(state.day, index, duration)
                                }, Modifier.weight(1f))
                            }
                        }
                        SupportInput(lesson.subject, { viewModel.updateLesson(state.day, index, lesson.copy(subject = it)) }, "Название предмета")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DraftInput(
                                identity = "${lesson.id}-number",
                                initial = lesson.lessonNumber?.toString().orEmpty(),
                                label = "№ урока",
                                modifier = Modifier.weight(1f),
                            ) { viewModel.updateLessonNumber(state.day, index, it) }
                            SupportInput(lesson.room.orEmpty(), {
                                viewModel.updateLesson(state.day, index, lesson.copy(room = it.takeIf(String::isNotBlank)))
                            }, "Кабинет", Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(lesson.isNumberedLesson, { viewModel.updateLesson(state.day, index, lesson.copy(isNumberedLesson = it)) })
                            Text("Учитывать как урок")
                        }
                        SupportChoice("Статус урока", listOf("Обычный", "Заменён", "Отменён"), lesson.status.ordinal, {
                            viewModel.updateLesson(state.day, index, lesson.copy(status = LessonStatus.entries[it]))
                        })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SupportButton("↑ Выше", { viewModel.moveLesson(state.day, index, -1) }, Modifier.weight(1f))
                            SupportButton("↓ Ниже", { viewModel.moveLesson(state.day, index, 1) }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SupportButton("Вставить ниже", { viewModel.addLesson(index) }, Modifier.weight(1f))
                            SupportButton("Дублировать", { viewModel.duplicateLesson(state.day, index) }, Modifier.weight(1f))
                        }
                        SupportButton("Удалить урок") { deleteLesson = state.day to index }
                    }
                    }
                }
                if (state.validation.isNotBlank()) Text(state.validation, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SupportButton("+ Добавить урок", viewModel::addLesson)
                var showCopyDay by remember { mutableStateOf(false) }
                SupportButton("Скопировать расписание из другого дня") { showCopyDay = true }
                if (showCopyDay) {
                    LessonlyAlertDialog(
                        onDismissRequest = { showCopyDay = false },
                        title = { Text("Скопировать уроки из") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                scheduleDays.filterNot { it == state.day }.forEach { source ->
                                    TextButton(onClick = {
                                        copyDaySource = source
                                        showCopyDay = false
                                    }) { Text(source.ruName()) }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { showCopyDay = false }) { Text("Отмена") } },
                    )
                }
                copyDaySource?.let { source ->
                    SupportConfirm(
                        "Заменить уроки на ${state.day.ruName()} расписанием из ${source.ruName()}?",
                        {
                            viewModel.copyDay(source)
                            copyDaySource = null
                        },
                        { copyDaySource = null },
                    )
                }
            }
            if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error)
            SupportButton("Сохранить расписание", viewModel::save)
            SupportButton("Вернуть исходное расписание") { viewModel.loadText(Schedule.DEFAULT_TEXT) }
        } else Text("Загрузка расписания…")
    }
    state.confirmation?.let { SupportConfirm(it, viewModel::confirmSave, viewModel::dismissConfirmation) }
    deleteLesson?.let { (day, index) ->
        SupportConfirm(
            "Удалить урок «${state.week[day]?.getOrNull(index)?.displayName ?: "без названия"}»?",
            {
                viewModel.removeLesson(day, index)
                deleteLesson = null
            },
            { deleteLesson = null },
        )
    }
    if (showOcrConsent) {
        LessonlyAlertDialog(
            onDismissRequest = { showOcrConsent = false },
            title = { Text("Локальное распознавание текста") },
            text = {
                Text(
                    "Фото останется на устройстве. При первом запуске Lessonly может загрузить " +
                        "русский OCR-модуль с сервера, затем распознавание будет локальным.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showOcrConsent = false
                    onPickImage()
                }) { Text("Выбрать фото") }
            },
            dismissButton = {
                TextButton(onClick = { showOcrConsent = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun TimeInput(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(value) }
    LaunchedEffect(value) { draft = value }
    SupportInput(draft, onValueChange = {
        draft = it
        onChange(it)
    }, label = label, modifier = modifier)
}

@Composable
private fun QuickTimeControls(
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SupportButton("−5 мин", onMinus, Modifier.weight(1f))
        SupportButton("+5 мин", onPlus, Modifier.weight(1f))
    }
}

@Composable
private fun DraftInput(
    identity: String,
    initial: String,
    label: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    var draft by remember(identity) { mutableStateOf(initial) }
    SupportInput(draft, {
        draft = it
        onChange(it)
    }, label, modifier)
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun ScheduleProfilesScreen(
    state: ProfilesUiState,
    viewModel: ScheduleProfilesViewModel,
    onBack: () -> Unit,
) {
    val plan = state.plan
    var selectedDay by remember { mutableStateOf(DayOfWeek.MONDAY) }
    var profileDialog by remember { mutableStateOf<String?>(null) }
    var profileName by remember { mutableStateOf("") }
    var profileNameError by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var deleteBell by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var deleteSubject by remember { mutableStateOf<Pair<DayOfWeek, Int>?>(null) }
    var selectedProfileId by remember { mutableStateOf("") }
    SupportPage("Расписания и звонки", "Класс ${state.className} · звонки задают время, предметы и кабинеты хранятся по дням.", onBack) {
        if (plan == null) {
            Text(if (state.loading) "Загрузка…" else state.error)
        } else {
            SupportCard {
                Text("Расписание по умолчанию", fontWeight = FontWeight.SemiBold)
                SupportChoice("Профиль", plan.schedules.map { it.name }, plan.schedules.indexOfFirst { it.id == plan.defaultScheduleId }.coerceAtLeast(0)) { position ->
                    viewModel.updatePlan { current -> current.copy(defaultScheduleId = current.schedules[position].id) }
                }
                val today = LocalDate.now()
                val todayOptions = listOf("По расписанию недели") + plan.schedules.map { it.name }
                val todayIndex = plan.dateScheduleIds[today]?.let { id -> plan.schedules.indexOfFirst { it.id == id } + 1 } ?: 0
                SupportChoice("Расписание на сегодня", todayOptions, todayIndex) { position ->
                    viewModel.updatePlan { current ->
                        val assignments = current.dateScheduleIds.toMutableMap()
                        if (position == 0) assignments.remove(today) else assignments[today] = current.schedules[position - 1].id
                        current.copy(dateScheduleIds = assignments)
                    }
                }
            }
            Text("Профили звонков", style = MaterialTheme.typography.titleMedium)
            val selectedProfileIdResolved = plan.schedules
                .firstOrNull { it.id == selectedProfileId }
                ?.id
                ?: plan.defaultScheduleId
            SupportCard {
                SupportChoice(
                    "Редактируемый профиль",
                    plan.schedules.map { it.name },
                    plan.schedules.indexOfFirst { it.id == selectedProfileIdResolved }.coerceAtLeast(0),
                ) { position ->
                    selectedProfileId = plan.schedules[position].id
                }
            }
            plan.schedules.filter { it.id == selectedProfileIdResolved }.forEach { profile ->
                SupportCard {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SupportButton("По умолчанию", {
                            viewModel.updatePlan { it.copy(defaultScheduleId = profile.id) }
                        }, Modifier.weight(1f))
                        SupportButton("Переименовать", {
                            profileDialog = profile.id
                            profileName = profile.name
                            profileNameError = ""
                        }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SupportButton("Дублировать", { viewModel.duplicateProfile(profile.id) }, Modifier.weight(1f))
                        SupportButton("Удалить", { deleteId = profile.id; viewModel.requestDeleteProfile(profile.id) }, Modifier.weight(1f))
                    }
                    profile.bells.forEachIndexed { index, bell ->
                        Text("Урок ${index + 1}", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeInput(bell.start.toString(), "Начало") { viewModel.updateBell(profile.id, index, start = it) }
                            TimeInput(bell.end.toString(), "Окончание") { viewModel.updateBell(profile.id, index, end = it) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickTimeControls(
                                onMinus = { viewModel.adjustBellTime(profile.id, index, true, -5) },
                                onPlus = { viewModel.adjustBellTime(profile.id, index, true, 5) },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickTimeControls(
                                onMinus = { viewModel.adjustBellTime(profile.id, index, false, -5) },
                                onPlus = { viewModel.adjustBellTime(profile.id, index, false, 5) },
                            )
                        }
                        Text("Продолжительность", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(35L, 40L, 45L).forEach { duration ->
                                SupportButton("${duration} мин", {
                                    viewModel.setBellDuration(profile.id, index, duration)
                                }, Modifier.weight(1f))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(bell.isNumberedLesson, { viewModel.updateBell(profile.id, index, numbered = it) })
                            Text("Считать номер урока")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SupportButton("↑", { viewModel.moveBell(profile.id, index, -1) }, Modifier.weight(1f))
                            SupportButton("↓", { viewModel.moveBell(profile.id, index, 1) }, Modifier.weight(1f))
                        }
                        SupportButton("Вставить интервал ниже") { viewModel.addBell(profile.id, index) }
                        SupportButton("Удалить урок ${index + 1}") { deleteBell = profile.id to index }
                    }
                    SupportButton("+ Добавить урок") { viewModel.addBell(profile.id) }
                }
            }
            SupportButton("+ Создать расписание звонков") {
                profileDialog = ""
                profileName = ""
                profileNameError = ""
            }
            Text("Расписание по дням недели", style = MaterialTheme.typography.titleMedium)
            scheduleDays.forEach { day ->
                val choices = listOf("По умолчанию") + plan.schedules.map { it.name }
                val id = plan.weekdayScheduleIds[day]
                val selected = if (id == null) 0 else plan.schedules.indexOfFirst { it.id == id }.coerceAtLeast(0) + 1
                SupportCard {
                    SupportChoice(day.ruName(), choices, selected) { value ->
                        viewModel.updatePlan { current ->
                            val assignments = current.weekdayScheduleIds.toMutableMap()
                            if (value == 0) assignments.remove(day) else assignments[day] = current.schedules[value - 1].id
                            current.copy(weekdayScheduleIds = assignments)
                        }
                    }
                }
            }
            Text("Предметы по дням", style = MaterialTheme.typography.titleMedium)
            SupportCard {
                SupportChoice("День недели", scheduleDays.map(DayOfWeek::ruName), scheduleDays.indexOf(selectedDay)) {
                    selectedDay = scheduleDays[it]
                }
                val schedule = plan.scheduleFor(LocalDate.now().with(selectedDay))
                val subjects = plan.subjectsByDay[selectedDay].orEmpty()
                val details = plan.lessonDetailsByDay[selectedDay].orEmpty()
                val count = maxOf(schedule.bells.size, subjects.size)
                LaunchedEffect(selectedDay, count, subjects.size, details.size) {
                    viewModel.ensureSubjectRows(selectedDay, count)
                }
                var lessonNumber = 0
                repeat(count) { index ->
                    val bell = schedule.bells.getOrNull(index)
                    val detail = details.getOrNull(index) ?: LessonDetails("draft-$index")
                    if (bell?.isNumberedLesson != false) lessonNumber++
                    val defaultLessonNumber = lessonNumber.takeIf { bell == null || bell.isNumberedLesson }
                    Text("Урок ${index + 1}${bell?.let { " · ${formatTime(it.start)}–${formatTime(it.end)}" }.orEmpty()}", fontWeight = FontWeight.SemiBold)
                    SupportInput(subjects.getOrNull(index).orEmpty(), { viewModel.updateSubject(selectedDay, index, it) }, if (bell == null) "Предмет без звонка" else "Предмет")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubjectDetailInput(
                            key = "$selectedDay-${detail.id}-number",
                            initial = (detail.lessonNumber ?: defaultLessonNumber)?.toString().orEmpty(),
                            label = "№ урока",
                            modifier = Modifier.weight(1f),
                            enabled = bell?.isNumberedLesson != false,
                            onChange = { value ->
                                viewModel.updateLessonDetail(selectedDay, index) { d -> d.copy(lessonNumber = value.toIntOrNull()) }
                            },
                        )
                        SubjectDetailInput(
                            key = "$selectedDay-${detail.id}-room",
                            initial = detail.room.orEmpty(),
                            label = "Кабинет",
                            modifier = Modifier.weight(1f),
                            onChange = { value ->
                                viewModel.updateLessonDetail(selectedDay, index) { d -> d.copy(room = value.takeIf(String::isNotBlank)) }
                            },
                        )
                    }
                    SupportChoice("Статус урока", listOf("Обычный", "Замена", "Отменён"), detail.status.ordinal) {
                        viewModel.updateLessonDetail(selectedDay, index) { d -> d.copy(status = LessonStatus.entries[it]) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SupportButton("↑", { viewModel.moveSubject(selectedDay, index, index - 1) }, Modifier.weight(1f))
                        SupportButton("↓", { viewModel.moveSubject(selectedDay, index, index + 1) }, Modifier.weight(1f))
                        SupportButton("Удалить", { deleteSubject = selectedDay to index }, Modifier.weight(1f))
                    }
                }
                val overflow = (subjects.size - schedule.bells.size).coerceAtLeast(0)
                if (overflow > 0) Text("Предметов больше, чем звонков: $overflow предмет(а) без временного интервала.", color = MaterialTheme.colorScheme.error)
                SupportButton("+ Добавить предмет") { viewModel.addSubject(selectedDay) }
            }
            if (state.error.isNotBlank()) Text(state.error, color = if (state.error == "Расписания сохранены") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            SupportButton("Сохранить расписания", viewModel::save)
        }
    }
    profileDialog?.let { id ->
        LessonlyAlertDialog(
            onDismissRequest = { profileDialog = null },
            title = { Text(if (id.isEmpty()) "Новое расписание звонков" else "Переименовать расписание") },
            text = {
                Column {
                    SupportInput(profileName, { profileName = it; profileNameError = "" }, "Название расписания")
                    if (profileNameError.isNotBlank()) Text(profileNameError, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = profileName.trim()
                    val unique = name.isNotEmpty() && plan?.schedules?.none {
                        it.id != id && it.name.trim().equals(name, true)
                    } == true
                    if (unique) {
                        if (id.isEmpty()) viewModel.addProfile(name) else viewModel.renameProfile(id, name)
                        profileDialog = null
                    } else profileNameError = "Название должно быть непустым и уникальным."
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { profileDialog = null }) { Text("Отмена") } },
        )
    }
    state.confirmation?.let { message ->
        SupportConfirm(message, {
            if (deleteId != null) viewModel.confirmDeleteProfile(deleteId!!) else viewModel.confirmSave()
            deleteId = null
        }, { deleteId = null; viewModel.dismissConfirmation() })
    }
    deleteBell?.let { (profileId, index) ->
        SupportConfirm(
            "Удалить временный интервал ${index + 1}?",
            {
                viewModel.removeBell(profileId, index)
                deleteBell = null
            },
            { deleteBell = null },
        )
    }
    deleteSubject?.let { (day, index) ->
        SupportConfirm(
            "Удалить предмет из расписания на ${day.ruName()}?",
            {
                viewModel.removeSubject(day, index)
                deleteSubject = null
            },
            { deleteSubject = null },
        )
    }
}

@Composable
private fun SubjectDetailInput(
    key: String,
    initial: String,
    label: String,
    modifier: Modifier,
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    var value by remember(key) { mutableStateOf(initial) }
    SupportInput(value, {
        value = it
        onChange(it)
    }, label, modifier, enabled = enabled)
}

@Composable
fun ScheduleCopyScreen(state: ScheduleCopyUiState, viewModel: ScheduleCopyViewModel, onBack: () -> Unit) {
    SupportPage("Копирование расписания", "Копируются уроки, звонки, кабинеты и статусы. События и разовые изменения целевого класса сохраняются.", onBack) {
        if (state.loading) Text("Загрузка классов…") else {
            val names = state.classes.map(SchoolClass::name)
            SupportCard {
                SupportChoice("Копировать из класса", names, state.source, viewModel::chooseSource)
                SupportChoice("В класс", names, state.target, viewModel::chooseTarget)
            }
            if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error)
            SupportButton("Копировать расписание", viewModel::requestCopy)
        }
    }
    state.confirmation?.let { SupportConfirm(it, viewModel::confirmCopy, viewModel::dismissConfirmation) }
}

@Composable
fun DailyScheduleScreen(
    state: DailyScheduleUiState,
    viewModel: DailyScheduleViewModel,
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    SupportPage("Изменения на один день · ${state.className}", "Укажи только изменения на эту дату. Остальные уроки останутся по обычному расписанию.", onBack) {
        SupportCard {
            SupportInput(state.input, viewModel::changeInput, "Среда 02.12.26\n1. Нет\n2. Нет\n3. Физика", multiline = true)
            SupportButton("Вставить расписание из буфера обмена") {
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (text.isNullOrBlank()) {
                    viewModel.clipboardEmpty()
                } else viewModel.changeInput(text)
            }
            if (state.feedback.isNotBlank()) {
                Text(state.feedback, color = if (state.feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SupportButton("Сохранить изменения на эту дату", viewModel::save)
        Text("Разовые изменения", style = MaterialTheme.typography.titleMedium)
        if (state.saved.isEmpty()) Text("Пока нет изменений расписания.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.saved.sortedBy { it.date }.forEach { schedule ->
            SupportCard {
                val dateTitle = "${schedule.date.dayOfWeek.ruName()}, ${schedule.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
                Text(dateTitle, style = MaterialTheme.typography.titleMedium)
                Text(schedule.slots.joinToString("  ·  ") { slot ->
                    "${slot.number}: ${slot.subject ?: "нет"}" + (slot.room?.let { " · Каб. $it" } ?: "")
                })
                SupportButton("Загрузить для изменения") { viewModel.loadForEdit(schedule) }
                SupportButton("Открыть расписание дня") { onOpenDay(schedule.date) }
                SupportButton("Удалить изменения") { viewModel.requestDelete(schedule.date) }
            }
        }
    }
    state.confirmation?.let { SupportConfirm(it, {
        if (it.contains("Удалить")) viewModel.confirmDelete() else viewModel.confirmSave()
    }, viewModel::dismissConfirmation) }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun DayScheduleScreen(
    state: DayScheduleUiState,
    onBack: () -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onEditDaily: () -> Unit,
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val date = state.date
    val now = state.now
    val dateLabel = date.ruDayLabel()
    SupportPage(
        date.dayOfWeek.ruName(),
        "$dateLabel · ${state.className}",
        onBack,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SupportButton("‹", { onDateChange(date.minusDays(1)) }, Modifier.width(56.dp))
            SupportButton(dateLabel, { showDatePicker = true }, Modifier.weight(1f))
            SupportButton("›", { onDateChange(date.plusDays(1)) }, Modifier.width(56.dp))
        }
        if (date != LocalDate.now()) SupportButton("Перейти к сегодня") { onDateChange(LocalDate.now()) }
        SupportButton("Изменить разовое расписание") { onEditDaily() }
        state.dailyChanges?.let { changes ->
            SupportCard {
                Text("Разовые изменения на этот день", fontWeight = FontWeight.SemiBold)
                changes.slots.forEach { slot ->
                    Text(
                        "${slot.number}. ${slot.subject ?: "Урока нет"} · ${formatTime(slot.start)}–${formatTime(slot.end)}" +
                            (slot.room?.let { " · Каб. $it" } ?: ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text("Расписание дня", style = MaterialTheme.typography.titleMedium)
        if (state.loading) Text("Загрузка…")
        else if (state.lessons.isEmpty() && state.dailyChanges == null) {
            val reason = SchoolCalendar.breakOn(date)?.name ?: if (date.dayOfWeek.value >= 6) "Выходной" else "На этот день занятий нет."
            Text(reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val entries = buildDayEntries(state.lessons, date)
            SupportCard {
                entries.forEach { entry ->
                    val current = date == now.toLocalDate() && entry.status != LessonStatus.CANCELLED &&
                        now.toLocalTime() >= entry.start && now.toLocalTime() < entry.end
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.large,
                        ) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                Text(if (entry.isBreak) "·" else entry.number?.toString() ?: "•")
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        if (!entry.isBreak) SubjectIcon(entry.title, size = 20.dp)
                        Column(Modifier.weight(1f)) {
                            Text("${formatTime(entry.start)}–${formatTime(entry.end)}" + if (current) " · СЕЙЧАС" else "", color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(entry.title, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    entry.status == LessonStatus.CANCELLED -> MaterialTheme.colorScheme.error
                                    entry.isBreak && !entry.isLunchBreak -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.onSurface
                                })
                            entry.room?.takeIf(String::isNotBlank)?.let { Text("Кабинет $it", style = MaterialTheme.typography.bodySmall) }
                            if (entry.status != LessonStatus.SCHEDULED) {
                                Text(if (entry.status == LessonStatus.CANCELLED) "Отменён" else "Заменён",
                                    color = if (entry.status == LessonStatus.CANCELLED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onDateChange(pickerMillisDate(it)) }
                    showDatePicker = false
                }) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } },
        ) { DatePicker(state = pickerState) }
    }
}

private data class TimelineEntry(
    val start: LocalTime,
    val end: LocalTime,
    val title: String,
    val isBreak: Boolean = false,
    val isLunchBreak: Boolean = false,
    val isNumberedLesson: Boolean = false,
    val number: Int? = null,
    val room: String? = null,
    val status: LessonStatus = LessonStatus.SCHEDULED,
)

private fun buildDayEntries(lessons: List<Lesson>, date: LocalDate): List<TimelineEntry> {
    val sorted = lessons.map {
        TimelineEntry(it.start, it.end, it.displayName, isNumberedLesson = it.isNumberedLesson, number = it.lessonNumber, room = it.room, status = it.status)
    }.sortedBy { it.start }
    val result = mutableListOf<TimelineEntry>()
    var previousEnd: LocalTime? = null
    var numberedPassed = 0
    var lastNumberedEnd: LocalTime? = null
    val lunchAfter = if (date.dayOfWeek == DayOfWeek.MONDAY || date.dayOfWeek == DayOfWeek.THURSDAY) 3 else 4
    sorted.forEach { entry ->
        previousEnd?.takeIf { it.isBefore(entry.start) }?.let { end ->
            val lunch = numberedPassed == lunchAfter && lastNumberedEnd == end && entry.isNumberedLesson
            result += TimelineEntry(end, entry.start, if (lunch) "Столовая · перемена" else "Перемена", true, lunch)
        }
        result += entry
        if (entry.isNumberedLesson && entry.status != LessonStatus.CANCELLED) {
            numberedPassed++
            lastNumberedEnd = entry.end
        }
        previousEnd = maxOf(previousEnd ?: entry.end, entry.end)
    }
    return result
}
