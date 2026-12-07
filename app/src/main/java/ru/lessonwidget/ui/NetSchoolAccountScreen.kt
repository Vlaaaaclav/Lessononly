package ru.lessonwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.lessonwidget.NetSchoolAccountUiState
import ru.lessonwidget.NetSchoolAccountViewModel
import java.time.format.DateTimeFormatter
import java.time.Instant
import java.time.ZoneId

@Composable
fun NetSchoolAccountRoute(
    onBack: () -> Unit,
    onStartLogin: () -> Unit,
    onOpenDiary: () -> Unit,
    viewModel: NetSchoolAccountViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    NetSchoolAccountScreen(
        state = state,
        onBack = onBack,
        onStartLogin = onStartLogin,
        onRetry = viewModel::restoreSession,
        onShowProfiles = viewModel::showProfilePicker,
        onSelectProfile = viewModel::selectProfile,
        onDismissProfilePicker = viewModel::dismissProfilePicker,
        onLogout = viewModel::logout,
        onOpenDiary = onOpenDiary,
        onSetImportStartDate = viewModel::setImportStartDate,
        onSetImportEndDate = viewModel::setImportEndDate,
        onImportSchedule = viewModel::importSchedule,
    )
}

@Composable
fun NetSchoolAccountScreen(
    state: NetSchoolAccountUiState,
    onBack: () -> Unit,
    onStartLogin: () -> Unit,
    onRetry: () -> Unit,
    onShowProfiles: () -> Unit,
    onSelectProfile: (Int) -> Unit,
    onDismissProfilePicker: () -> Unit,
    onLogout: () -> Unit,
    onOpenDiary: () -> Unit,
    onSetImportStartDate: (String) -> Unit,
    onSetImportEndDate: (String) -> Unit,
    onImportSchedule: () -> Unit,
) {
    var showLogoutConfirmation by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(LessonlySpacing.medium),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        TextButton(onClick = onBack) {
            Text("‹  Назад", style = MaterialTheme.typography.titleMedium)
        }
        Column {
            Text("NetSchool", style = MaterialTheme.typography.titleLarge)
            Text(
                "Региональная авторизация и профиль ученика",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(LessonlySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                Text(
                    "Регион",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(state.regionName, style = MaterialTheme.typography.titleMedium)
                Text(state.statusMessage, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (state.isLoading) {
            LoadingState("Пожалуйста, подожди…")
        } else if (state.isAuthenticated) {
            if (state.profiles.isNotEmpty() &&
                state.profiles.none { it.id == state.selectedProfileId }
            ) {
                SettingsItem(
                    marker = "◎",
                    title = "Выбрать профиль ученика",
                    subtitle = "Укажи ученика для загрузки дневника",
                    onClick = onShowProfiles,
                )
            }
            if (state.selectedProfileId != null) {
                SettingsItem(
                    marker = "▤",
                    title = "Открыть дневник NetSchool",
                    subtitle = "Оценки, результаты и домашние задания",
                    onClick = onOpenDiary,
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(LessonlySpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
                    ) {
                        Text(
                            "Импорт расписания",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            value = state.importStartDate.toString(),
                            onValueChange = onSetImportStartDate,
                            label = { Text("Начало периода") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isImporting,
                        )
                        OutlinedTextField(
                            value = state.importEndDate.toString(),
                            onValueChange = onSetImportEndDate,
                            label = { Text("Конец периода") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isImporting,
                        )
                        if (state.importStatus.isNotBlank()) {
                            Text(state.importStatus, style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.lastSyncMillis != null) {
                            val date = Instant.ofEpochMilli(state.lastSyncMillis)
                                .atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
                            Text(
                                "Последняя синхронизация: $date",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.importedCount + state.updatedCount + state.removedCount > 0) {
                            Text(
                                "Добавлено: ${state.importedCount} · Обновлено: ${state.updatedCount} · Удалено: ${state.removedCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = onImportSchedule,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isImporting,
                        ) {
                            Text(if (state.lastSyncMillis == null) "Импортировать расписание" else "Обновить расписание")
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { showLogoutConfirmation = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Отключить аккаунт")
            }
        } else if (state.hasSavedSession) {
            SettingsItem(
                marker = "↻",
                title = "Повторить подключение",
                subtitle = "Проверить сохранённую сессию",
                onClick = onRetry,
            )
            OutlinedButton(onClick = onStartLogin, modifier = Modifier.fillMaxWidth()) {
                Text("Войти в другой аккаунт")
            }
        } else {
            SettingsItem(
                marker = "◎",
                title = "Войти через NetSchool / ЕСИА",
                subtitle = "Подключить аккаунт ученика",
                onClick = onStartLogin,
            )
        }
        Text(
            "Оценки, итоги, предметы и домашние задания загружаются после выбора профиля.",
            modifier = Modifier.padding(top = LessonlySpacing.small),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (state.isProfilePickerVisible) {
        LessonlyAlertDialog(
            onDismissRequest = onDismissProfilePicker,
            title = { Text("Выбери профиль ученика") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small)) {
                    state.profiles.forEach { profile ->
                        SettingsItem(
                            marker = "◎",
                            title = profile.displayName,
                            subtitle = "Профиль NetSchool",
                            onClick = { onSelectProfile(profile.id) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissProfilePicker) { Text("Отмена") }
            },
        )
    }

    if (showLogoutConfirmation) {
        LessonlyAlertDialog(
            onDismissRequest = { showLogoutConfirmation = false },
            title = { Text("Отключить NetSchool?") },
            text = { Text("Сохранённые токены будут удалены с устройства.") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirmation = false
                    onLogout()
                }) { Text("Отключить") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmation = false }) { Text("Отмена") }
            },
        )
    }
}
