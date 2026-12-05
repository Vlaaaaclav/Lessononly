package ru.lessonwidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.lessonwidget.Lesson
import ru.lessonwidget.ScheduleState
import ru.lessonwidget.durationLabel
import ru.lessonwidget.todayReasonText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    onOpenSchedule: () -> Unit,
    onOpenClassPicker: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenDiary: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeScreenViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val russian = Locale.forLanguageTag("ru")
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val dateLabel = state.now.toLocalDate()
        .format(DateTimeFormatter.ofPattern("EEEE, d MMMM", russian))
        .replaceFirstChar { it.titlecase(russian) }

    LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = LessonlySpacing.medium,
            vertical = LessonlySpacing.medium,
        ),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lessonly", style = MaterialTheme.typography.titleMedium)
                    Text(
                        dateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenNotifications) { Text("Уведомления") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    greeting(state.now.hour),
                    style = MaterialTheme.typography.titleLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
                ) {
                    Text(
                        "${state.schoolClass?.name ?: "…"} · твой учебный день",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onOpenClassPicker) { Text("Класс") }
                }
            }
        }

        if (state.isLoading && state.planner == null) {
            item { LoadingState("Загружаем расписание") }
        }
        state.error?.let { message -> item { ErrorState(message) } }

        val scheduleState = state.scheduleState
        if (scheduleState != null) {
            item {
                HomeLessonCard(
                    scheduleState,
                    state.now,
                    state.primaryDate,
                )
            }
        }

        if (state.hasOneOffScheduleToday) {
            item {
                Text(
                    "Действует разовое расписание на сегодня",
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }

        if (state.planner != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Далее", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenSchedule) { Text("Все ›") }
                }
                if (state.lessonsRemaining > 0) {
                    Text(
                        "${state.lessonsRemaining} ${lessonCountNoun(state.lessonsRemaining)} осталось сегодня",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.upcomingLessons.isEmpty()) {
                item {
                    EmptyState(
                        "✓ ${scheduleState?.todayReasonText ?: "Занятий пока нет"}",
                        "Ближайшие занятия появятся здесь, когда будет расписание.",
                    )
                }
            } else {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = LessonlySpacing.medium)) {
                            state.upcomingLessons.forEachIndexed { index, (lessonDate, lesson) ->
                                if (index > 0) androidx.compose.material3.HorizontalDivider()
                                HomeLessonRow(
                                    lesson = lesson,
                                    lessonDate = lessonDate,
                                    today = state.now.toLocalDate(),
                                    emphasize = index == 0,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            ScreenActionCard(
                marker = "▤",
                title = "Дневник",
                subtitle = "Оценки, четверти и домашние задания",
                onClick = onOpenDiary,
            )
        }
    }
}

@Composable
private fun HomeLessonCard(
    state: ScheduleState,
    now: java.time.LocalDateTime,
    titleDate: LocalDate?,
) {
    val primary = state.primary
    val status = when {
        state.isLunchBreak || state.isBreak -> "Сейчас перемена"
        state.primaryIsNoLesson -> "Свободное время"
        state.primaryIsCurrent -> "Сейчас идёт"
        primary != null && state.dayLabel == "Сегодня" -> "Следующий урок"
        primary != null -> "Ближайший урок"
        else -> "Нет занятий"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = LessonlySpacing.medium,
                vertical = LessonlySpacing.regular,
            ),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                primary?.lessonNumber?.let { Text("$it урок", style = MaterialTheme.typography.bodySmall) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                if (primary != null && !state.isBreak) {
                    SubjectIcon(
                        primary.displayName.removePrefix("★ "),
                        size = 20.dp,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    when {
                    state.isBreak -> "Перемена"
                    state.primaryIsNoLesson -> "Свободное время"
                    primary != null -> primary.displayName.removePrefix("★ ")
                    else -> state.todayReasonText ?: "Занятий пока нет"
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (primary != null) {
                val room = primary.room?.takeIf(String::isNotBlank)?.let { " · Кабинет $it" }.orEmpty()
                Text(
                    if (state.isBreak) {
                        "Далее · ${primary.displayName.removePrefix("★ ")} · ${primary.timeRange}$room"
                    } else {
                        "${primary.timeRange}$room${if (titleDate != null && state.dayLabel != "Сегодня") " · ${state.dayLabel}" else ""}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }

            val duration = when {
                state.isBreak -> state.phaseDurationMinutes
                state.primaryIsCurrent && primary != null ->
                    java.time.Duration.between(primary.start, primary.end).toMinutes()
                else -> null
            }
            if (duration != null && duration > 0) {
                val remaining = state.remainingMinutes ?: 0L
                val progress = ((duration - remaining).toFloat() / duration).coerceIn(0f, 1f)
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            state.isBreak -> "До конца перемены"
                            state.primaryIsNoLesson -> "До конца свободного времени"
                            else -> "До конца урока"
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    durationLabel(remaining),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (primary != null && titleDate != null) {
                val minutesUntil = java.time.Duration.between(now, titleDate.atTime(primary.start))
                    .toMinutes().coerceAtLeast(0)
                Text(
                    "Начнётся через ${durationLabel(minutesUntil)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun HomeLessonRow(
    lesson: Lesson,
    lessonDate: LocalDate,
    today: LocalDate,
    emphasize: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = MaterialTheme.shapes.medium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Text(
                    lesson.lessonNumber?.toString() ?: if (lesson.isEvent) "•" else "—",
                    color = if (emphasize) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        SubjectIcon(lesson.displayName.removePrefix("★ "), size = 18.dp)
        Spacer(Modifier.width(LessonlySpacing.regular))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                lesson.displayName.removePrefix("★ "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
                ),
            )
            if (lessonDate != today) {
                Text(
                    lessonDate.dayOfWeek.getDisplayName(TextStyle.SHORT, russianLocale())
                        .replaceFirstChar { it.titlecase(russianLocale()) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            lesson.room?.takeIf(String::isNotBlank)?.let {
                Text("Кабинет $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(lesson.timeRange, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ScreenActionCard(
    marker: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(LessonlySpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            ActionMarker(marker)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CenteredGlyph("›")
        }
    }
}

private fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> "Доброе утро"
    in 12..17 -> "Добрый день"
    in 18..22 -> "Добрый вечер"
    else -> "Хорошего отдыха"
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

@Composable
private fun russianLocale(): Locale = Locale.forLanguageTag("ru")
