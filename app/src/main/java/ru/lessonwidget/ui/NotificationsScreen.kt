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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.lessonwidget.AppNotification
import ru.lessonwidget.NotificationsUiState
import ru.lessonwidget.uiWarning
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val notificationRussian = Locale.forLanguageTag("ru")
private val notificationTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", notificationRussian)

@Composable
fun NotificationsScreen(
    state: NotificationsUiState,
    onBack: () -> Unit,
    onClearClick: () -> Unit,
    onConfirmClear: () -> Unit,
    onCancelClear: () -> Unit,
    onResetCorruptHistory: () -> Unit,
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
                Text("Уведомления", style = MaterialTheme.typography.titleLarge)
                Text(
                    "История уведомлений Lessonly",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when {
            state.isLoading -> LoadingState("Загружаем уведомления…")
            state.errorMessage != null -> {
                EmptyState(
                    title = "Не удалось загрузить уведомления",
                    description = state.errorMessage,
                )
                if (state.canResetCorruptHistory) {
                    androidx.compose.material3.Button(
                        onClick = onResetCorruptHistory,
                        enabled = !state.isClearing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isClearing) "Сбрасываем…" else "Сбросить историю")
                    }
                }
            }
            state.groups.isEmpty() -> {
                EmptyState(
                    title = "Пока нет уведомлений",
                    description = "Напоминания об уроках и событиях появятся здесь.",
                )
            }
            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader("Недавние", modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearClick, enabled = !state.isClearing) {
                        Text("Очистить")
                    }
                }
                state.groups.forEach { group ->
                    SectionHeader(notificationDateLabel(group.date))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            group.notifications.forEachIndexed { index, notification ->
                                if (index > 0) {
                                    Spacer(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 20.dp)
                                            .height(1.dp)
                                            .background(MaterialTheme.colorScheme.outline),
                                    )
                                }
                                NotificationRow(notification)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.confirmClear) {
        LessonlyAlertDialog(
            onDismissRequest = onCancelClear,
            title = { Text("Очистить уведомления?") },
            text = { Text("История уведомлений Lessonly будет удалена.") },
            confirmButton = {
                TextButton(onClick = onConfirmClear) { Text("Очистить") }
            },
            dismissButton = {
                TextButton(onClick = onCancelClear) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun NotificationRow(notification: AppNotification) {
    val context = LocalContext.current
    val time = Instant.ofEpochMilli(notification.timestampMillis)
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()
        .format(notificationTimeFormatter)
    val kind = if (notification.isEvent) "Дополнительное занятие" else "Урок"

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(8.dp),
            shape = CircleShape,
            color = if (notification.isEvent) Color(context.uiWarning())
            else MaterialTheme.colorScheme.primary,
        ) {}
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                notification.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
                "$kind · ${notification.start}–${notification.end}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            time,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

private fun notificationDateLabel(date: LocalDate): String = when (date) {
    LocalDate.now() -> "Сегодня"
    LocalDate.now().minusDays(1) -> "Вчера"
    else -> date.format(DateTimeFormatter.ofPattern("d MMMM", notificationRussian))
        .replaceFirstChar { it.titlecase(notificationRussian) }
}
