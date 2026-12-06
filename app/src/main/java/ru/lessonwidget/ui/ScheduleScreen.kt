package ru.lessonwidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import java.time.LocalTime
import java.time.DayOfWeek
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color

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
    val dayName = selectedDate.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, russian)
        .replaceFirstChar { it.titlecase(russian) }
    val fullDate = selectedDate.format(DateTimeFormatter.ofPattern("d MMMM", russian))
        .replaceFirstChar { it.titlecase(russian) }
    val classId = state.schoolClass?.id.orEmpty()
    val numberedCount = state.lessons.count {
        !it.isEvent && it.isNumberedLesson && it.status != LessonStatus.CANCELLED
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = LessonlySpacing.medium,
            top = LessonlySpacing.small,
            end = LessonlySpacing.medium,
            bottom = 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        dayName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        "$fullDate · Класс ${state.schoolClass?.name ?: "…"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenClassPicker) {
                    Text("Класс", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = viewModel::showPreviousDay,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "Предыдущий день" },
                ) {
                    CenteredGlyph("‹")
                }
                Text(
                    monthLabel,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                if (selectedDate != LocalDate.now()) {
                    TextButton(
                        onClick = viewModel::showToday,
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text("Сегодня", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    ) {
                        Text(
                            "Сегодня",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = viewModel::showNextDay,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "Следующий день" },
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
                                .padding(vertical = 5.dp),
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
                Text("Занятия", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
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
            val entries = buildScheduleEntries(state.lessons, selectedDate)
            itemsIndexed(entries, key = { index, entry -> "${entry.key}-$index" }) { _, entry ->
                if (entry.isBreak) {
                    ScheduleBreakRow(entry)
                } else {
                    val isCurrent = selectedDate == state.now.toLocalDate() &&
                        entry.status != LessonStatus.CANCELLED &&
                        state.now.toLocalTime() >= entry.start && state.now.toLocalTime() < entry.end
                    ScheduleLessonRow(entry.lesson!!, isCurrent, entry.remainingMinutes(state.now.toLocalTime()))
                }
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { if (classId.isNotBlank()) onOpenDailyOverrides(classId, selectedDate) }) {
                            Text("✎  Разовое расписание", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { if (classId.isNotBlank()) onOpenDayDetail(classId, selectedDate) }) {
                            Text("Подробнее", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { if (classId.isNotBlank()) onOpenWeeklyEditor(classId) }) {
                            Text("Неделя", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { if (classId.isNotBlank()) onOpenProfileBellEditor(classId) }) {
                            Text("Звонки", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onCopyWeeklySchedule) {
                            Text("Копировать", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

private data class ScheduleEntry(
    val start: LocalTime,
    val end: LocalTime,
    val title: String,
    val isBreak: Boolean = false,
    val lesson: Lesson? = null,
    val status: LessonStatus = LessonStatus.SCHEDULED,
) {
    val key: String get() = if (lesson != null) lesson.id else "$title-$start"

    fun remainingMinutes(now: LocalTime): Long? =
        if (!isBreak && lesson != null && now >= start && now < end) {
            java.time.Duration.between(now, end).toMinutes().coerceAtLeast(0)
        } else null
}

private fun buildScheduleEntries(lessons: List<Lesson>, date: LocalDate): List<ScheduleEntry> {
    val sorted = lessons.sortedBy { it.start }
    val result = mutableListOf<ScheduleEntry>()
    var previousEnd: LocalTime? = null
    var numberedPassed = 0
    var lastNumberedEnd: LocalTime? = null
    val lunchAfter = if (date.dayOfWeek == DayOfWeek.MONDAY || date.dayOfWeek == DayOfWeek.THURSDAY) 3 else 4

    sorted.forEach { lesson ->
        previousEnd?.takeIf { it.isBefore(lesson.start) }?.let { breakEnd ->
            val isLunch = numberedPassed == lunchAfter && lastNumberedEnd == breakEnd
            result += ScheduleEntry(
                start = breakEnd,
                end = lesson.start,
                title = if (isLunch) "Столовая · перемена" else "Перемена",
                isBreak = true,
            )
        }
        result += ScheduleEntry(
            start = lesson.start,
            end = lesson.end,
            title = lesson.displayName.removePrefix("★ "),
            lesson = lesson,
            status = lesson.status,
        )
        if (lesson.isNumberedLesson && lesson.status != LessonStatus.CANCELLED) {
            numberedPassed++
            lastNumberedEnd = lesson.end
        }
        previousEnd = maxOf(previousEnd ?: lesson.end, lesson.end)
    }
    return result
}

@Composable
private fun ScheduleBreakRow(entry: ScheduleEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            entry.start.toString().removeSuffix(":00"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            entry.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            entry.end.toString().removeSuffix(":00"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScheduleLessonRow(lesson: Lesson, isCurrent: Boolean, remainingMinutes: Long? = null) {
    val cancelled = lesson.status == LessonStatus.CANCELLED
    val event = lesson.isEvent
    val nonNumbered = !lesson.isNumberedLesson
    val accent = if (isCurrent) MaterialTheme.colorScheme.primary
        else if (cancelled) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.outline

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            else if (cancelled) MaterialTheme.colorScheme.error.copy(alpha = 0.06f)
            else if (event || nonNumbered) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)
            else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            if (isCurrent) 1.dp else 0.5.dp,
            accent.copy(alpha = if (isCurrent) 0.72f else 0.42f),
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(28.dp),
                shape = CircleShape,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else if (cancelled) MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        lesson.lessonNumber?.toString()
                            ?: if (lesson.isEvent || nonNumbered) "•" else "—",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                        else if (cancelled) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            SubjectIcon(
                lesson.displayName.removePrefix("★ "),
                size = 22.dp,
                tint = if (cancelled) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    lesson.displayName.removePrefix("★ "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (cancelled) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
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
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "Сейчас",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    remainingMinutes?.let {
                        Text(
                            "ещё ${it} мин",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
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
