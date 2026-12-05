package ru.lessonwidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.lessonwidget.NetSchoolDashboard
import ru.lessonwidget.NetSchoolDashboardResult
import ru.lessonwidget.NetSchoolDiaryLogic
import ru.lessonwidget.NetSchoolHomeworkEntry
import ru.lessonwidget.NetSchoolInvalidSessionException
import ru.lessonwidget.NetSchoolNetworkException
import ru.lessonwidget.ScheduleImportStrategy

@Composable
fun DiaryRoute(
    onOpenNetSchoolAccount: () -> Unit,
    modifier: Modifier = Modifier,
    diaryViewModel: DiaryViewModel = viewModel(),
) {
    val state by diaryViewModel.state.collectAsStateWithLifecycle()
    BackHandler(
        enabled = state.selectedGrade != null || state.selectedSubjectId != null,
    ) {
        diaryViewModel.onEvent(DiaryEvent.Back)
    }
    val palette = androidx.compose.ui.platform.LocalContext.current.lessonlyPalette()
    LessonlyMaterialTheme(palette) {
        DiaryScreen(
            state = state,
            onEvent = diaryViewModel::onEvent,
            onOpenNetSchoolAccount = onOpenNetSchoolAccount,
            onImportSchedule = diaryViewModel::importScheduleFromNetSchool,
            modifier = modifier,
        )
    }
}
@Composable
fun DiaryScreen(
    state: DiaryUiState,
    onEvent: (DiaryEvent) -> Unit,
    onOpenNetSchoolAccount: () -> Unit,
    onImportSchedule: (ScheduleImportStrategy) -> Unit,
    modifier: Modifier = Modifier,
) {
    val result = state.result
    val data = result?.dashboard
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.regular),
        ) {
            Text("Дневник", style = MaterialTheme.typography.titleLarge)
            Text(
                "Электронный журнал",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { onImportSchedule(ScheduleImportStrategy.MERGE) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LessonlySpacing.small),
            ) {
                Text("Импортировать расписание из NetSchool")
            }
            state.scheduleImportStatus?.let { status ->
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LessonlySpacing.regular)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                DiaryTab.entries.forEach { tab ->
                    FilterChip(
                        selected = state.tab == tab,
                        onClick = { onEvent(DiaryEvent.SelectTab(tab)) },
                        label = { Text(tab.title) },
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LessonlySpacing.medium)
                .padding(bottom = LessonlySpacing.large),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            if (data == null) {
                when {
                    state.isLoading -> LoadingState("Загружаем оценки и задания из NetSchool.")
                    state.needsConnection -> {
                        EmptyState(
                            title = "Подключи NetSchool",
                            description = state.error
                                ?: "Войди через региональный портал, чтобы открыть электронный журнал.",
                        )
                        SettingsItem(
                            marker = "◉",
                            title = "Подключить NetSchool",
                            subtitle = "Войти в аккаунт и выбрать профиль ученика",
                            onClick = onOpenNetSchoolAccount,
                        )
                    }
                    else -> {
                        EmptyState(
                            title = if (state.error == null) "Нет данных" else "Ошибка загрузки",
                            description = state.error
                                ?: "Не удалось загрузить данные NetSchool.",
                        )
                        Button(
                            onClick = { onEvent(DiaryEvent.Refresh) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Повторить загрузку")
                        }
                    }
                }
            } else {
                DiarySyncStatus(
                    result = result,
                    isLoading = state.isLoading,
                    localStatusError = state.localStatusError,
                    onOpenAccount = onOpenNetSchoolAccount,
                )
                if (state.selectedGrade != null) {
                    GradeDetails(
                        grade = state.selectedGrade,
                        fromAllGrades = state.gradeDetailsFromAllGrades,
                        onBack = { onEvent(DiaryEvent.Back) },
                    )
                } else when (state.tab) {
                    DiaryTab.OVERVIEW -> {
                        when {
                            state.showingAllGrades -> AllGrades(
                                state = state,
                                data = data,
                                onEvent = onEvent,
                                onOpenGrade = { onEvent(DiaryEvent.SelectGrade(it)) },
                            )
                            else -> Overview(
                                state = state,
                                data = data,
                                onEvent = onEvent,
                                onOpenGrade = { onEvent(DiaryEvent.SelectGrade(it)) },
                            )
                        }
                    }
                    DiaryTab.RESULTS -> Results(
                        state = state,
                        data = data,
                        onEvent = onEvent,
                    )
                    DiaryTab.HOMEWORK -> Homework(
                        state = state,
                        data = data,
                        onEvent = onEvent,
                    )
                    DiaryTab.SUBJECTS -> {
                        val selectedSubject = state.selectedSubjectId
                        if (selectedSubject == null) {
                            Subjects(
                                state = state,
                                data = data,
                                onEvent = onEvent,
                            )
                        } else {
                            SubjectDetails(
                                state = state,
                                data = data,
                                subjectId = selectedSubject,
                                onEvent = onEvent,
                                onOpenGrade = { onEvent(DiaryEvent.SelectGrade(it)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiarySyncStatus(
    result: NetSchoolDashboardResult,
    isLoading: Boolean,
    localStatusError: String?,
    onOpenAccount: () -> Unit,
) {
    val status = when {
        isLoading -> "Синхронизация NetSchool…"
        result.failure is NetSchoolInvalidSessionException ->
            "Сессия истекла · показываем сохранённые данные"
        result.failure is NetSchoolNetworkException ->
            "Нет соединения · показываем сохранённые данные"
        result.failure != null -> "Ошибка NetSchool · показываем сохранённые данные"
        result.isFromCache -> "Показываем сохранённые данные"
        else -> "Подключено к NetSchool"
    }
    val statusColor = when {
        isLoading -> MaterialTheme.colorScheme.primary
        result.isFromCache -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    DiaryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(9.dp),
                shape = CircleShape,
                color = statusColor,
            ) {}
            Text(
                text = status,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = LessonlySpacing.regular),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            if (result.failure is NetSchoolInvalidSessionException) {
                TextButton(onClick = onOpenAccount) { Text("Войти") }
            }
        }
        Text(
            "Последняя синхронизация: ${formatSyncTime(result.updatedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        result.warning?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(top = LessonlySpacing.small),
            )
        }
        localStatusError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = LessonlySpacing.small),
            )
        }
    }
}

@Composable
private fun PeriodControls(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
) {
    var picker by remember { mutableStateOf<PeriodPicker?>(null) }
    val year = data.schoolYears.firstOrNull { it.id == state.schoolYearId }
    val term = data.terms.firstOrNull { it.id == state.termId }
    Row(horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small)) {
        OutlinedButton(
            onClick = { picker = PeriodPicker.YEAR },
            enabled = !state.isLoading,
            modifier = Modifier.weight(1f),
        ) {
            Text(year?.name ?: "Учебный год", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { picker = PeriodPicker.TERM },
            modifier = Modifier.weight(1f),
        ) {
            Text(term?.name ?: "Все периоды", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { onEvent(DiaryEvent.Refresh) },
            enabled = !state.isLoading,
            modifier = Modifier.size(52.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Text(if (state.isLoading) "…" else "↻", style = MaterialTheme.typography.titleLarge)
        }
    }

    when (picker) {
        PeriodPicker.YEAR -> ChoiceDialog(
            title = "Учебный год",
            options = data.schoolYears.map { it.name },
            selectedIndex = data.schoolYears.indexOfFirst { it.id == state.schoolYearId },
            onDismiss = { picker = null },
            onSelect = { index ->
                picker = null
                data.schoolYears.getOrNull(index)?.let {
                    onEvent(DiaryEvent.SelectSchoolYear(it.id))
                }
            },
        )
        PeriodPicker.TERM -> {
            val options = listOf("Все периоды") + data.terms.map { it.name }
            val selectedIndex = data.terms.indexOfFirst { it.id == state.termId } + 1
            ChoiceDialog(
                title = "Период",
                options = options,
                selectedIndex = selectedIndex,
                onDismiss = { picker = null },
                onSelect = { index ->
                    picker = null
                    onEvent(DiaryEvent.SelectTerm(data.terms.getOrNull(index - 1)?.id))
                },
            )
        }
        null -> Unit
    }
}

private enum class PeriodPicker { YEAR, TERM }

@Composable
private fun Overview(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
    onOpenGrade: (DiaryGrade) -> Unit,
) {
    PeriodControls(state, data, onEvent)
    val selectedTerm = data.terms.firstOrNull { it.id == state.termId }
    val subjectMarks = data.subjectGrades.mapNotNull { subject ->
        subject.termMarks.firstOrNull { it.termId == selectedTerm?.id }
            ?.let { subject to it }
    }
    val averages = subjectMarks.mapNotNull { (_, mark) ->
        mark.averageMark?.takeIf { it.isFinite() }
    }
    val average = averages.takeIf { it.isNotEmpty() }?.average()
        ?.let(::formatDiaryMark) ?: "—"
    DiaryCard {
        Text("Средний балл", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(average, style = MaterialTheme.typography.headlineMedium)
        Text(
            selectedTerm?.name?.let { "По средним оценкам NetSchool · $it" }
                ?: "Выбери период, чтобы увидеть средний балл",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val subjects = diarySubjectOptions(data)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionHeader("Предметы", modifier = Modifier.weight(1f))
        TextButton(
            onClick = {
                onEvent(DiaryEvent.SelectTab(DiaryTab.SUBJECTS))
            },
        ) { Text("Все ›") }
    }
    if (subjects.isEmpty()) {
        MutedText("Предметов пока нет.")
    } else {
        DiaryCard {
            subjects.forEachIndexed { index, subject ->
                if (index > 0) DiaryDivider()
                val mark = subjectMarks.firstOrNull { it.first.subjectId == subject.id }?.second
                val numericAverage = mark?.averageMark?.takeIf { it.isFinite() }
                val displayedMark = mark?.mark?.takeIf(String::isNotBlank)
                    ?: numericAverage?.let(::formatDiaryMark) ?: "—"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = LessonlySpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        subject.name,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        displayedMark,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
                if (numericAverage != null) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (numericAverage / 5.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }
            }
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionHeader("Последние оценки", modifier = Modifier.weight(1f))
        TextButton(onClick = { onEvent(DiaryEvent.ShowAllGrades) }) { Text("Все ›") }
    }
    val recentGrades = gradesForSelectedPeriod(data, state.termId)
        .sortedByDescending(::gradeSortKey)
        .take(4)
    if (recentGrades.isEmpty()) {
        MutedText("Оценок за выбранный период нет.")
    } else {
        DiaryCard {
            recentGrades.forEachIndexed { index, grade ->
                if (index > 0) DiaryDivider()
                GradeEntryRow(grade = grade, onClick = { onOpenGrade(grade) })
            }
        }
    }
}

@Composable
private fun AllGrades(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
    onOpenGrade: (DiaryGrade) -> Unit,
) {
    TextButton(onClick = { onEvent(DiaryEvent.HideAllGrades) }) {
        Text("‹ Обзор оценок")
    }
    PeriodControls(state, data, onEvent)
    GradeFilters(state, data, onEvent)
    var grades = gradesForSelectedPeriod(data, state.termId)
    state.gradeSubjectId?.let { subjectId ->
        grades = grades.filter { it.lesson.subjectId == subjectId }
    }
    state.gradeType?.let { type ->
        grades = grades.filter { it.assignment.typeName.trim() == type }
    }
    grades = if (state.newestGradesFirst) {
        grades.sortedByDescending(::gradeSortKey)
    } else {
        grades.sortedBy(::gradeSortKey)
    }
    if (grades.isEmpty()) {
        val selectedTerm = data.terms.firstOrNull { it.id == state.termId }
        val periodUnspecified = selectedTerm != null &&
            NetSchoolDiaryLogic.grades(data).any {
                NetSchoolDiaryLogic.assignmentInTerm(
                    it,
                    selectedTerm,
                ) == null
            }
        if (periodUnspecified) {
            Text(
                "NetSchool не указал период для отдельных работ. Чтобы увидеть все оценки, выбери «Все периоды».",
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        EmptyState(
            "Оценок нет",
            if (state.gradeSubjectId != null || state.gradeType != null) {
                "Измени фильтры, чтобы показать другие оценки."
            } else {
                "За выбранный период в NetSchool нет оценок."
            },
        )
        return
    }
    grades.groupBy { it.lesson.subjectId to it.lesson.subjectName }
        .toSortedMap(
            compareBy<Pair<Int, String>> { it.second.lowercase(Locale.forLanguageTag("ru")) }
                .thenBy { it.first },
        )
        .forEach { (subject, entries) ->
            SectionHeader("${subject.second} · ${entries.size}")
            DiaryCard {
                entries.forEachIndexed { index, grade ->
                    if (index > 0) DiaryDivider()
                    GradeEntryRow(grade, onClick = { onOpenGrade(grade) })
                }
            }
        }
}

@Composable
private fun GradeFilters(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
) {
    var picker by remember { mutableStateOf<GradeFilterPicker?>(null) }
    val subjects = diarySubjectOptions(data)
    val types = NetSchoolDiaryLogic.grades(data)
        .map { it.assignment.typeName.trim() }
        .distinct()
        .sorted()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
    ) {
        FilterChip(
            selected = state.gradeSubjectId != null,
            onClick = { picker = GradeFilterPicker.SUBJECT },
            label = {
                Text(subjects.firstOrNull { it.id == state.gradeSubjectId }?.name ?: "Все предметы")
            },
        )
        FilterChip(
            selected = state.gradeType != null,
            onClick = { picker = GradeFilterPicker.TYPE },
            label = { Text(state.gradeType?.ifBlank { "Без типа" } ?: "Все типы") },
        )
        FilterChip(
            selected = false,
            onClick = { onEvent(DiaryEvent.ToggleGradeSort) },
            label = { Text(if (state.newestGradesFirst) "Сначала новые" else "Сначала старые") },
        )
    }
    when (picker) {
        GradeFilterPicker.SUBJECT -> ChoiceDialog(
            title = "Предмет",
            options = listOf("Все предметы") + subjects.map { it.name },
            selectedIndex = subjects.indexOfFirst { it.id == state.gradeSubjectId } + 1,
            onDismiss = { picker = null },
            onSelect = { index ->
                picker = null
                onEvent(DiaryEvent.SelectGradeSubject(subjects.getOrNull(index - 1)?.id))
            },
        )
        GradeFilterPicker.TYPE -> ChoiceDialog(
            title = "Тип работы",
            options = listOf("Все типы") + types.map { it.ifBlank { "Без типа" } },
            selectedIndex = types.indexOf(state.gradeType).let { if (it < 0) 0 else it + 1 },
            onDismiss = { picker = null },
            onSelect = { index ->
                picker = null
                onEvent(DiaryEvent.SelectGradeType(types.getOrNull(index - 1)))
            },
        )
        null -> Unit
    }
}

private enum class GradeFilterPicker { SUBJECT, TYPE }

@Composable
private fun Results(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
) {
    PeriodControls(state, data, onEvent)
    MutedText("Итоги показываются только в том виде, в котором их вернул NetSchool.")
    val results = data.subjectGrades.flatMap { subject ->
        subject.termMarks
            .filter { state.termId == null || it.termId == state.termId }
            .filter { it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank() }
            .map { subject to it }
    }.groupBy { (_, mark) -> mark.termId to mark.termName }
    if (results.isEmpty()) {
        EmptyState(
            "Итогов нет",
            "NetSchool не предоставил официальные результаты за выбранный период.",
        )
        return
    }
    results.entries.sortedBy { (period, _) ->
        data.terms.indexOfFirst { it.id == period.first }
            .let { if (it < 0) Int.MAX_VALUE else it }
    }.forEach { (period, subjectMarks) ->
        val periodName = data.terms.firstOrNull { it.id == period.first }?.name ?: period.second
        SectionHeader(periodName)
        DiaryCard {
            subjectMarks.sortedBy { it.first.subjectName.lowercase(Locale.forLanguageTag("ru")) }
                .forEachIndexed { index, (subject, mark) ->
                    if (index > 0) DiaryDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = LessonlySpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(subject.subjectName, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            val officialMark = mark.mark?.takeIf(String::isNotBlank)
                            val averageMark = mark.averageMark?.takeIf { it.isFinite() }
                                ?.let(::formatDiaryMark)
                            if (officialMark == null && averageMark != null) {
                                Text(
                                    "Средний",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                officialMark ?: averageMark ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (officialMark != null && averageMark != null) {
                                Text(
                                    "Средний: $averageMark",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun Homework(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
) {
    PeriodControls(state, data, onEvent)
    MutedText("Локальная отметка видна только на этом устройстве и не отправляется учителю.")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
    ) {
        DiaryHomeworkFilter.entries.forEach { filter ->
            FilterChip(
                selected = state.homeworkFilter == filter,
                onClick = { onEvent(DiaryEvent.SelectHomeworkFilter(filter)) },
                label = { Text(filter.title) },
            )
        }
    }

    val allHomework = homeworkForSelectedPeriod(data, state.termId)
    val today = LocalDate.now()
    val filtered = allHomework.filter { entry ->
        val completed = NetSchoolDiaryLogic.homeworkKey(
            NetSchoolHomeworkEntry(entry.lesson, entry.assignment),
        ) in state.completedHomeworkKeys
        val dueDate = homeworkDueDate(entry)
        when (state.homeworkFilter) {
            DiaryHomeworkFilter.ALL -> true
            DiaryHomeworkFilter.TODAY -> dueDate == today
            DiaryHomeworkFilter.UPCOMING -> !completed && dueDate?.isAfter(today) == true
            DiaryHomeworkFilter.OVERDUE -> !completed && dueDate?.isBefore(today) == true
            DiaryHomeworkFilter.COMPLETED -> completed
        }
    }.sortedWith(
        compareBy<DiaryHomework> { homeworkDueDate(it) ?: LocalDate.MAX }
            .thenBy { it.lesson.date },
    )
    if (filtered.isEmpty()) {
        val selectedTerm = data.terms.firstOrNull { it.id == state.termId }
        val missingPeriod = selectedTerm != null && allHomework.isEmpty() &&
            NetSchoolDiaryLogic.homework(data).any {
                NetSchoolDiaryLogic.homeworkInTerm(
                    it,
                    selectedTerm,
                ) == null
            }
        if (missingPeriod) {
            Text(
                "NetSchool не указал границы выбранного периода для заданий. Выбери «Все периоды», чтобы увидеть список за учебный год.",
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        EmptyState(
            when (state.homeworkFilter) {
                DiaryHomeworkFilter.TODAY -> "На сегодня заданий нет"
                DiaryHomeworkFilter.UPCOMING -> "Предстоящих заданий нет"
                DiaryHomeworkFilter.OVERDUE -> "Просроченных заданий нет"
                DiaryHomeworkFilter.COMPLETED -> "Выполненных заданий нет"
                DiaryHomeworkFilter.ALL -> "Домашних заданий нет"
            },
            "NetSchool не вернул задания для выбранного периода и фильтра.",
        )
        return
    }
    filtered.groupBy(::homeworkDueDate).forEach { (dueDate, entries) ->
        SectionHeader(dueDate?.let(::homeworkGroupTitle) ?: "Срок не указан")
        DiaryCard {
            entries.forEachIndexed { index, entry ->
                if (index > 0) DiaryDivider()
                HomeworkEntry(
                    entry = entry,
                    completed = NetSchoolDiaryLogic.homeworkKey(
                        NetSchoolHomeworkEntry(entry.lesson, entry.assignment),
                    ) in state.completedHomeworkKeys,
                    isUpdating = NetSchoolDiaryLogic.homeworkKey(
                        NetSchoolHomeworkEntry(entry.lesson, entry.assignment),
                    ) in state.updatingHomeworkKeys,
                    onCompletionChange = { done ->
                        onEvent(
                            DiaryEvent.SetHomeworkCompleted(
                                NetSchoolDiaryLogic.homeworkKey(
                                    NetSchoolHomeworkEntry(entry.lesson, entry.assignment),
                                ),
                                done,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun Subjects(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    onEvent: (DiaryEvent) -> Unit,
) {
    PeriodControls(state, data, onEvent)
    val subjects = diarySubjectOptions(data)
    if (subjects.isEmpty()) {
        EmptyState(
            "Предметов нет",
            "NetSchool не вернул список предметов за этот учебный год.",
        )
        return
    }
    val grades = gradesForSelectedPeriod(data, state.termId)
    DiaryCard {
        subjects.forEachIndexed { index, subject ->
            if (index > 0) DiaryDivider()
            val subjectGrades = grades.filter { it.lesson.subjectId == subject.id }
                .sortedByDescending(::gradeSortKey)
            val latest = subjectGrades.firstOrNull()
            val termMark = data.subjectGrades.firstOrNull { it.subjectId == subject.id }
                ?.termMarks?.firstOrNull { it.termId == state.termId }
            val officialMark = termMark?.mark?.takeIf(String::isNotBlank)
            val averageMark = termMark?.averageMark?.takeIf { it.isFinite() }
                ?.let(::formatDiaryMark)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEvent(DiaryEvent.SelectSubject(subject.id)) }
                    .padding(vertical = LessonlySpacing.regular),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SubjectIcon(subject.name, size = 20.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = LessonlySpacing.regular),
                ) {
                    Text(
                        subject.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                    val latestMark = latest?.assignment?.result
                        ?.takeIf { it.isFinite() }
                        ?.let(::formatDiaryMark)
                    Text(
                        listOfNotNull(
                            latestMark?.let { "Последняя: $it · ${formatDiaryDate(latest!!.lesson.date)}" },
                            gradeCountLabel(subjectGrades.size),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (officialMark == null && averageMark != null) {
                        Text(
                            "Средний",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        officialMark ?: averageMark ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectDetails(
    state: DiaryUiState,
    data: NetSchoolDashboard,
    subjectId: Int,
    onEvent: (DiaryEvent) -> Unit,
    onOpenGrade: (DiaryGrade) -> Unit,
) {
    val subject = diarySubjectOptions(data).firstOrNull { it.id == subjectId }
    if (subject == null) {
        TextButton(onClick = { onEvent(DiaryEvent.SelectSubject(null)) }) {
            Text("‹ Все предметы")
        }
        EmptyState("Предмет не найден", "Обнови данные дневника.")
        return
    }
    TextButton(onClick = { onEvent(DiaryEvent.SelectSubject(null)) }) {
        Text("‹ Все предметы")
    }
    val grades = gradesForSelectedPeriod(data, state.termId)
        .filter { it.lesson.subjectId == subjectId }
        .sortedByDescending(::gradeSortKey)
    val homework = homeworkForSelectedPeriod(data, state.termId)
        .filter { it.lesson.subjectId == subjectId }
        .sortedBy { homeworkDueDate(it) ?: LocalDate.MAX }
    val officialResults = data.subjectGrades.firstOrNull { it.subjectId == subjectId }
        ?.termMarks.orEmpty()
        .filter { state.termId == null || it.termId == state.termId }
        .filter { it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank() }
    val selectedTerm = data.terms.firstOrNull { it.id == state.termId }
    val selectedMark = data.subjectGrades.firstOrNull { it.subjectId == subjectId }
        ?.termMarks?.firstOrNull { it.termId == selectedTerm?.id }
    val average = selectedMark?.averageMark?.takeIf { it.isFinite() }
    val official = selectedMark?.mark?.takeIf(String::isNotBlank)
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = LessonlySpacing.regular),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(54.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                SubjectIcon(subject.name, size = 24.dp)
            }
        }
        Text(subject.name, style = MaterialTheme.typography.titleLarge)
        Text(
            average?.let(::formatDiaryMark) ?: official ?: "—",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = LessonlySpacing.small),
        )
        Text(
            when {
                average != null -> "Средний балл"
                official != null -> "Итоговая оценка"
                else -> "Оценки NetSchool"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            gradeCountLabel(grades.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PeriodControls(state, data, onEvent)
    DiaryCard {
        Text(
            "${selectedTerm?.name ?: "учебный год"} · ${gradeCountLabel(grades.size)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        grades.firstOrNull()?.let { latest ->
            val latestMark = latest.assignment.result?.takeIf { it.isFinite() }
                ?.let(::formatDiaryMark) ?: "—"
            Text(
                "Последняя оценка: $latestMark · ${formatDiaryDate(latest.lesson.date)}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
    SectionHeader("Итоги")
    if (officialResults.isEmpty()) {
        MutedText("Официальных итогов NetSchool не предоставил.")
    } else {
        DiaryCard {
            officialResults.forEachIndexed { index, result ->
                if (index > 0) DiaryDivider()
                val finalMark = result.mark?.takeIf(String::isNotBlank)
                val averageMark = result.averageMark?.takeIf { it.isFinite() }
                    ?.let(::formatDiaryMark)
                val text = when {
                    finalMark != null && averageMark != null ->
                        "${result.termName}: $finalMark · средний $averageMark"
                    finalMark != null -> "${result.termName}: $finalMark"
                    averageMark != null -> "Средний ${result.termName}: $averageMark"
                    else -> "${result.termName}: —"
                }
                Text(text, modifier = Modifier.padding(vertical = LessonlySpacing.small))
            }
        }
    }
    SectionHeader("История оценок")
    if (grades.isEmpty()) {
        MutedText("Оценок за работы пока нет.")
    } else {
        DiaryCard {
            grades.forEachIndexed { index, grade ->
                if (index > 0) DiaryDivider()
                GradeEntryRow(grade, onClick = { onOpenGrade(grade) })
            }
        }
    }
    SectionHeader("Домашние задания")
    if (homework.isEmpty()) {
        MutedText("Домашних заданий нет.")
    } else {
        homework.take(10).forEach { entry ->
            DiaryCard { HomeworkEntry(entry = entry, completed = false, onCompletionChange = null) }
        }
    }
}

@Composable
private fun GradeDetails(
    grade: DiaryGrade,
    fromAllGrades: Boolean,
    onBack: () -> Unit,
) {
    TextButton(onClick = onBack) {
        Text(if (fromAllGrades) "‹ Все оценки" else "‹ Обзор оценок")
    }
    Text(
        grade.assignment.title.ifBlank { "Оценка" },
        style = MaterialTheme.typography.titleLarge,
    )
    DiaryCard {
        Text("Оценка", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            grade.assignment.result?.takeIf { it.isFinite() }?.let(::formatDiaryMark) ?: "—",
            style = MaterialTheme.typography.headlineMedium,
        )
        DiaryDetail("Предмет", grade.lesson.subjectName)
        DiaryDetail("Дата", formatDiaryDate(grade.lesson.date))
        grade.assignment.typeName.takeIf(String::isNotBlank)
            ?.let { DiaryDetail("Тип работы", it) }
        grade.assignment.description.takeIf(String::isNotBlank)
            ?.let { DiaryDetail("Описание", it) }
        grade.lesson.lessonTheme.takeIf(String::isNotBlank)
            ?.let { DiaryDetail("Тема урока", it) }
        grade.lesson.teacherNames.joinToString().takeIf(String::isNotBlank)
            ?.let { DiaryDetail("Учитель", it) }
    }
}

@Composable
private fun GradeEntryRow(grade: DiaryGrade, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = LessonlySpacing.regular),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                grade.assignment.title.ifBlank { "Оценка" },
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            val type = grade.assignment.typeName.takeIf(String::isNotBlank)
                ?: "Тип работы не указан"
            Text(
                "${grade.lesson.subjectName} · ${formatDiaryDate(grade.lesson.date)} · $type",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(LessonlySpacing.regular))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    grade.assignment.result?.takeIf { it.isFinite() }
                        ?.let(::formatDiaryMark) ?: "—",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun HomeworkEntry(
    entry: DiaryHomework,
    completed: Boolean,
    isUpdating: Boolean = false,
    onCompletionChange: ((Boolean) -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = LessonlySpacing.small)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(30.dp),
                shape = RoundedCornerShape(LessonlyCorners.small),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SubjectIcon(entry.lesson.subjectName, size = 20.dp)
                }
            }
            Text(
                entry.lesson.subjectName,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = LessonlySpacing.regular),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            val dueDate = homeworkDueDate(entry)
            Text(
                dueDate?.let { "До ${formatDiaryDate(it.toString())}" } ?: "Срок не указан",
                style = MaterialTheme.typography.bodySmall,
                color = if (dueDate == null) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            entry.assignment.title.ifBlank { "Домашнее задание" },
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            "Урок: ${formatDiaryDate(entry.lesson.date)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp),
        )
        entry.lesson.lessonTheme.takeIf(String::isNotBlank)?.let {
            Text(
                "Тема: $it",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        entry.assignment.description.takeIf(String::isNotBlank)?.let {
            Text(it, modifier = Modifier.padding(top = LessonlySpacing.small))
        }
        onCompletionChange?.let { onChange ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = completed,
                    onCheckedChange = onChange,
                    enabled = !isUpdating,
                )
                Text(
                    if (isUpdating) "Сохраняем отметку…" else "Выполнено на устройстве",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    LessonlyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { index, option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = LessonlySpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == selectedIndex,
                            onClick = { onSelect(index) },
                        )
                        Text(option, modifier = Modifier.padding(start = LessonlySpacing.small))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}

@Composable
private fun DiaryCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(LessonlySpacing.medium),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = content,
        )
    }
}

@Composable
private fun DiaryDivider() {
    androidx.compose.material3.HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    )
}

@Composable
private fun MutedText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DiaryDetail(title: String, value: String) {
    Text(
        title,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = LessonlySpacing.regular),
    )
    Text(value, style = MaterialTheme.typography.bodyLarge)
}

private fun diarySubjectOptions(data: NetSchoolDashboard): List<DiarySubjectOption> {
    val names = linkedMapOf<Int, String>()
    fun addSubject(id: Int, rawName: String) {
        if (id <= 0) return
        val name = rawName.trim().replace(Regex("\\s+"), " ")
        if (name.isBlank()) return
        val previous = names[id]
        if (previous == null || previous == "Предмет $id" && name != previous) {
            names[id] = name
        }
    }
    data.subjectGrades.forEach { addSubject(it.subjectId, it.subjectName) }
    data.lessons.forEach { addSubject(it.subjectId, it.subjectName) }
    val gradedSubjectIds = NetSchoolDiaryLogic.grades(data)
        .mapTo(mutableSetOf()) { it.lesson.subjectId }
    val officiallyGradedSubjectIds = data.subjectGrades
        .filter { subject ->
            subject.termMarks.any {
                it.averageMark?.isFinite() == true || !it.mark.isNullOrBlank()
            }
        }
        .mapTo(mutableSetOf()) { it.subjectId }
    return names.map { (id, name) -> DiarySubjectOption(id, name) }
        .filter { option ->
            option.name != "Предмет ${option.id}" ||
                option.id in gradedSubjectIds || option.id in officiallyGradedSubjectIds
        }
        .sortedBy { it.name.lowercase(Locale.forLanguageTag("ru")) }
}

private data class DiarySubjectOption(val id: Int, val name: String)

private fun gradesForSelectedPeriod(data: NetSchoolDashboard, termId: Int?): List<DiaryGrade> {
    val selectedTerm = data.terms.firstOrNull { it.id == termId }
        ?: return NetSchoolDiaryLogic.grades(data).map { it.asDiaryGrade() }
    return NetSchoolDiaryLogic.grades(data)
        .filter {
            NetSchoolDiaryLogic.assignmentInTerm(
                it,
                selectedTerm,
            ) == true
        }
        .map { it.asDiaryGrade() }
}

private fun homeworkForSelectedPeriod(data: NetSchoolDashboard, termId: Int?): List<DiaryHomework> {
    val selectedTerm = data.terms.firstOrNull { it.id == termId }
        ?: return NetSchoolDiaryLogic.homework(data).map { it.asDiaryHomework() }
    return NetSchoolDiaryLogic.homework(data)
        .filter {
            NetSchoolDiaryLogic.homeworkInTerm(
                it,
                selectedTerm,
            ) == true
        }
        .map { it.asDiaryHomework() }
}

private fun gradeSortKey(entry: DiaryGrade): String =
    "${entry.lesson.date}T${entry.lesson.startTime}"

private fun homeworkDueDate(entry: DiaryHomework): LocalDate? =
    parseDiaryDate(entry.assignment.dueDate)

private fun homeworkGroupTitle(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Сегодня"
        today.plusDays(1) -> "Завтра"
        else -> {
            val formatted = date.format(
                DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")),
            ).replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }
            if (date.isBefore(today)) "Просрочено · $formatted" else formatted
        }
    }
}

private fun formatDiaryMark(value: Double): String =
    DecimalFormat("#.#", DecimalFormatSymbols(Locale.forLanguageTag("ru"))).format(value)

private fun formatSyncTime(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru")))

private fun gradeCountLabel(count: Int): String {
    val lastTwo = count % 100
    val last = count % 10
    val noun = when {
        lastTwo in 11..14 -> "оценок"
        last == 1 -> "оценка"
        last in 2..4 -> "оценки"
        else -> "оценок"
    }
    return "$count $noun"
}

private fun parseDiaryDate(value: String): LocalDate? = try {
    LocalDate.parse(value.take(10))
} catch (_: java.time.format.DateTimeParseException) {
    null
}

private fun formatDiaryDate(value: String): String {
    val date = parseDiaryDate(value) ?: return value
    return date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")))
}

private fun subjectGlyph(name: String): String {
    val normalized = name.lowercase(Locale.forLanguageTag("ru"))
    return when {
        "физ" in normalized -> "⚛"
        "математ" in normalized || "алгебр" in normalized || "геометр" in normalized -> "∑"
        "хими" in normalized -> "⚗"
        "биолог" in normalized -> "♧"
        else -> name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•"
    }
}
