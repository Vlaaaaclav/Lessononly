package ru.lessonwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun MoreScreen(
    onOpenSettings: () -> Unit,
    onOpenScheduleChanges: () -> Unit,
    onOpenEvents: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        Column {
            Text("Ещё", style = MaterialTheme.typography.titleLarge)
            Text(
                "Инструменты и настройки",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionHeader("Настройки")
        SettingsItem(
            marker = "⚙",
            title = "Настройки приложения",
            subtitle = "Внешний вид, виджеты, расписание, уведомления, данные и NetSchool",
            onClick = onOpenSettings,
        )

        SectionHeader("Расписание")
        SettingsItem(
            marker = "↻",
            title = "Изменения расписания",
            subtitle = "Замены и отмены на отдельные даты",
            onClick = onOpenScheduleChanges,
        )
        SettingsItem(
            marker = "●",
            title = "События",
            subtitle = "Дополнительные занятия и консультации",
            onClick = onOpenEvents,
        )
    }
}
