package ru.lessonwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ru.lessonwidget.ClassPickerUiState
import ru.lessonwidget.MainSection
import ru.lessonwidget.SchoolClass

@Composable
fun ClassPickerScreen(
    state: ClassPickerUiState,
    onSelectClass: (String) -> Unit,
    onDismissError: () -> Unit,
    onBack: () -> Unit,
    onSectionSelected: (MainSection) -> Unit,
    showBottomNavigation: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(LessonlySpacing.medium),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
            ) {
                BackButton(onClick = onBack)
                Column {
                    Text("Выбор класса", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Расписания и события каждого класса хранятся отдельно.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.isLoading) {
                LoadingState("Загружаем список классов", Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
                ) {
                    items(state.classes.groupBy(SchoolClass::grade).toSortedMap().toList()) { (grade, parallel) ->
                        Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small)) {
                            SectionHeader("$grade класс")
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
                            ) {
                                parallel.forEach { schoolClass ->
                                    val selected = schoolClass.id == state.selectedClassId
                                    val enabled = !state.isSelecting
                                    if (selected) {
                                        Button(
                                            onClick = { onSelectClass(schoolClass.id) },
                                            enabled = enabled,
                                            modifier = Modifier.widthIn(min = 64.dp),
                                        ) {
                                            Text(schoolClass.name)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onSelectClass(schoolClass.id) },
                                            enabled = enabled,
                                            modifier = Modifier.widthIn(min = 64.dp),
                                        ) {
                                            Text(schoolClass.name)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.isSelecting) LoadingState("Сохраняем выбранный класс")
        }

        if (showBottomNavigation) {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                MainSection.entries.forEach { section ->
                    NavigationBarItem(
                        selected = section == MainSection.SCHEDULE,
                        onClick = { onSectionSelected(section) },
                        icon = {
                            Icon(
                                painter = painterResource(section.iconRes),
                                contentDescription = null,
                            )
                        },
                        label = { Text(section.title) },
                        alwaysShowLabel = true,
                    )
                }
            }
        }
    }

    state.error?.let { message ->
        LessonlyAlertDialog(
            onDismissRequest = onDismissError,
            title = { Text("Не удалось выбрать класс") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = onDismissError) { Text("Закрыть") }
            },
        )
    }
}
