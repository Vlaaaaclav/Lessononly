package ru.lessonwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun MoreScreen(
    onOpenSettings: () -> Unit,
    onOpenScheduleChanges: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenWidgetCatalog: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(
            horizontal = LessonlySpacing.medium,
            vertical = LessonlySpacing.medium,
        ),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        item {
            Column {
                Text("Ещё", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Инструменты и настройки",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionHeader("Настройки") }
        item {
            SettingsItem(
                marker = "⚙",
                title = "Настройки приложения",
                subtitle = "Внешний вид, виджеты, расписание, уведомления, данные и NetSchool",
                onClick = onOpenSettings,
            )
        }
        item {
            SettingsItem(
                marker = "▦",
                title = "Виджеты",
                subtitle = "Каталог, предпросмотр и настройки установленных экземпляров",
                onClick = onOpenWidgetCatalog,
            )
        }

        item { SectionHeader("Расписание") }
        item {
            SettingsItem(
                marker = "↻",
                title = "Изменения расписания",
                subtitle = "Замены и отмены на отдельные даты",
                onClick = onOpenScheduleChanges,
            )
        }
        item {
            SettingsItem(
                marker = "●",
                title = "События",
                subtitle = "Дополнительные занятия и консультации",
                onClick = onOpenEvents,
            )
        }
    }
}
