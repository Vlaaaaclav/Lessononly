package ru.lessonwidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.lessonwidget.Lesson
import ru.lessonwidget.LessonStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ScheduleScreen(
    onOpenClassPicker: () -> Unit,
    onOpenProfileBellEditor: (classId: String) -> Unit,
    onOpenWeeklyEditor: (classId: String) -> Unit,
    onCopyWeeklySchedule: () -> Unit,
    onOpenDailyOverrides: (classId: String, date: LocalDate) -> Unit,
    onOpenDayDetail: (classId: String, date: LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScheduleScreenViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val russian = Locale.forLanguageTag("ru")
    val selectedDate = state.selectedDate
    val weekStart = selectedDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
    val monthLabel = selectedDate.format(DateTimeFormatter.ofPattern("LLLL yyyy", russian))
        .replaceFirstChar { it.titlecase(russian) }
    val fullDate = selectedDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", russian))
        .replaceFirstChar { it.titlecase(russian) }
    val classId = state.schoolClass?.id.orEmpty()
    val numberedCount = state.lessons.count {
        !it.isEvent && it.isNumberedLesson && it.status != LessonStatus.CANCELLED
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = LessonlySpacing.medium,
            vertical = LessonlySpacing.medium,
        ),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Расписание", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Выбери день и посмотри занятия",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            ScreenActionCard(
                marker = "▦",
                title = "Класс ${state.schoolClass?.name ?: "…"}",
                subtitle = "Нажми, чтобы выбрать другой класс",
                onClick = onOpenClassPicker,
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                IconButton(
                    onClick = viewModel::showPreviousDay,
                    modifier = Modifier.semantics { contentDescription = "Предыдущий день" },
                ) {
                    CenteredGlyph("‹")
                }
                Text(monthLabel, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = viewModel::showToday) { Text("Сегодня") }
                IconButton(
                    onClick = viewModel::showNextDay,
                    modifier = Modifier.semantics { contentDescription = "Следующий день" },
                ) {
                    CenteredGlyph("›")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                (0..6).forEach { index ->
                    val date = weekStart.plusDays(index.toLong())
                    val selected = date == selectedDate
                    Card(
                        onClick = { viewModel.selectDate(date) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surface,
                        ),
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                date.dayOfWeek.getDisplayName(TextStyle.SHORT, russian)
                                    .removeSuffix(".").replaceFirstChar { it.titlecase(russian) },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoading && state.planner == null) item { LoadingState("Загружаем расписание") }
        state.error?.let { message -> item { ErrorState(message) } }

        if (state.dailySchedules.any { it.date == selectedDate }) {
            item {
                Text(
                    "Разовое расписание на этот день",
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fullDate, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    "${numberedCount} ${lessonCountNoun(numberedCount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.lessons.isEmpty() && state.planner != null) {
            item {
                EmptyState(
                    "◷ ${state.emptyReasonTitle}",
                    state.emptyReasonDescription,
                )
            }
        } else {
            itemsIndexed(state.lessons, key = { index, lesson -> "${lesson.id}-$index" }) { _, lesson ->
                val isCurrent = selectedDate == state.now.toLocalDate() &&
                    lesson.status != LessonStatus.CANCELLED &&
                    state.now.toLocalTime() >= lesson.start && state.now.toLocalTime() < lesson.end
                ScheduleLessonRow(lesson, isCurrent)
            }
        }

        item {
            Text("Управление расписанием", style = MaterialTheme.typography.titleMedium)
        }
        item {
            ScreenActionCard(
                marker = "◷",
                title = "Звонки и предметы",
                subtitle = "Профили, уроки и предметы по дням",
                onClick = { if (classId.isNotBlank()) onOpenProfileBellEditor(classId) },
            )
        }
        item {
            ScreenActionCard(
                marker = "↻",
                title = "Изменить расписание",
                subtitle = "Шаблон и разовые изменения",
                onClick = { if (classId.isNotBlank()) onOpenWeeklyEditor(classId) },
            )
        }
        item {
            ScreenActionCard(
                marker = "⇄",
                title = "Копировать между классами",
                subtitle = "Создать независимую копию недельного расписания",
                onClick = onCopyWeeklySchedule,
            )
        }
        item {
            ScreenActionCard(
                marker = "＋",
                title = "Разовые изменения",
                subtitle = "Замены и отмены на выбранную дату",
                onClick = { if (classId.isNotBlank()) onOpenDailyOverrides(classId, selectedDate) },
            )
        }
        item {
            ScreenActionCard(
                marker = "▦",
                title = "Подробно за день",
                subtitle = "Перерывы и изменения расписания",
                onClick = { if (classId.isNotBlank()) onOpenDayDetail(classId, selectedDate) },
            )
        }
    }
}

@Composable
private fun ScheduleLessonRow(lesson: Lesson, isCurrent: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            if (isCurrent) 2.dp else 1.dp,
            if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.size(30.dp),
                shape = MaterialTheme.shapes.small,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Text(
                        lesson.lessonNumber?.toString() ?: if (lesson.isEvent) "•" else "—",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            SubjectIcon(lesson.displayName.removePrefix("★ "), size = 20.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    lesson.displayName.removePrefix("★ "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    ),
                )
                Text(
                    lesson.timeRange,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                lesson.room?.takeIf(String::isNotBlank)?.let {
                    Text("Кабинет $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when (lesson.status) {
                    LessonStatus.SCHEDULED -> Unit
                    LessonStatus.REPLACED -> Text(
                        "Заменён",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    LessonStatus.CANCELLED -> Text(
                        "Отменён",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (isCurrent) {
                Text(
                    "Сейчас",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun lessonCountNoun(count: Int): String {
    val lastTwo = count % 100
    val last = count % 10
    return when {
        lastTwo in 11..14 -> "уроков"
        last == 1 -> "урок"
        last in 2..4 -> "урока"
        else -> "уроков"
    }
}
