package ru.lessonwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.lessonwidget.AppAppearance
import ru.lessonwidget.MainSection
import ru.lessonwidget.NavigationStyle
import ru.lessonwidget.SchoolBreak
import ru.lessonwidget.SettingsCategories
import ru.lessonwidget.ThemeMode
import ru.lessonwidget.WidgetStyle
import java.time.format.DateTimeFormatter
import ru.lessonwidget.update.ApkDownloadState
import ru.lessonwidget.update.UpdateCheckState

data class SettingsUiState(
    val category: String? = null,
    val appearance: AppAppearance = AppAppearance(),
    val widgetPaletteIndex: Int = 0,
    val widgetTextScalePercent: Int = 100,
    val widgetContentMode: Int = 2,
    val hideFutureCountdown: Boolean = false,
    val retentionDays: Int = 30,
    val schoolBreaks: List<SchoolBreak> = emptyList(),
    val remindersEnabled: Boolean = false,
    val lessonReminderMinutes: Int = 5,
    val eventReminderMinutes: Int = 5,
    val reminderSound: Boolean = true,
    val reminderVibration: Boolean = true,
    val accountStatus: String = "",
    val versionName: String = "",
    val backupStatus: String = "",
    val widgetIds: List<Int> = emptyList(),
    val widgetPickerVisible: Boolean = false,
    val importPreview: String? = null,
    val isLoading: Boolean = true,
    val toastMessage: String? = null,
    val toastId: Long = 0,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val updateDownloadState: ApkDownloadState = ApkDownloadState(),
    val updateAutoCheck: Boolean = true,
    val updateLastCheck: String = "",
    val updateCheckedApkReady: Boolean = false,
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SettingsScreen(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
    onBack: () -> Unit,
    onOpenProfiles: () -> Unit,
    onManageAccount: () -> Unit,
    onSaveAppearance: () -> Unit,
    onSaveWidgets: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    onChooseWidget: (Int) -> Unit,
    onSaveSchedule: () -> Unit,
    onSaveNotifications: () -> Unit,
    onExport: (lessonly: Boolean) -> Unit,
    onImport: () -> Unit,
    onUndo: () -> Unit,
    onConfirmImport: () -> Unit,
    onDismissImport: () -> Unit,
    onSectionSelected: (MainSection) -> Unit,
    onUpdateCheck: () -> Unit = {},
    onUpdateDownload: () -> Unit = {},
    onUpdateCancel: () -> Unit = {},
    onUpdateInstall: () -> Unit = {},
    onUpdateAutoCheckChange: (Boolean) -> Unit = {},
    showBottomNavigation: Boolean = true,
) {
    if (state.isLoading) {
        LoadingState("Загружаем настройки")
        return
    }

    var showExportOptions by rememberSaveable { mutableStateOf(false) }
    var showJsonWarning by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomNavigation) {
                NavigationBar(
                    containerColor = if (state.appearance.navigationStyle == NavigationStyle.OPAQUE) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
                    },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    MainSection.entries.forEach { section ->
                        NavigationBarItem(
                            selected = section == MainSection.MORE,
                            onClick = { onSectionSelected(section) },
                            icon = {
                                Icon(
                                    painter = painterResource(section.iconRes),
                                    contentDescription = section.title,
                                )
                            },
                            label = { Text(section.title) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(if (state.appearance.compact) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            val category = state.category
            if (category == null) {
                CategoryList(state, onStateChange)
            } else {
                val metadata = categories.first { it.key == category }
                Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton(onClick = onBack)
                        Column {
                            Text(
                                metadata.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                metadata.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    when (category) {
                        SettingsCategories.APPEARANCE -> AppearanceSettings(state, onStateChange, onSaveAppearance)
                        SettingsCategories.WIDGETS -> WidgetSettings(
                            state,
                            onStateChange,
                            onSaveWidgets,
                            onOpenWidgetPicker,
                        )
                        SettingsCategories.SCHEDULE -> ScheduleSettings(
                            state,
                            onStateChange,
                            onOpenProfiles,
                            onSaveSchedule,
                        )
                        SettingsCategories.NOTIFICATIONS -> NotificationSettings(
                            state,
                            onStateChange,
                            onSaveNotifications,
                        )
                        SettingsCategories.DATA -> DataSettings(
                            state = state,
                            onExportClick = { showExportOptions = true },
                            onImport = onImport,
                            onUndo = onUndo,
                        )
                        SettingsCategories.NETSCHOOL -> NetSchoolSettings(state, onManageAccount)
                        SettingsCategories.UPDATES -> UpdateSettings(
                            state = state,
                            onCheck = onUpdateCheck,
                            onDownload = onUpdateDownload,
                            onCancel = onUpdateCancel,
                            onInstall = onUpdateInstall,
                            onAutoCheckChange = onUpdateAutoCheckChange,
                        )
                    }
                }
            }
        }
    }

    if (showExportOptions) {
        ModalBottomSheet(
            onDismissRequest = { showExportOptions = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = LessonlyCorners.large, topEnd = LessonlyCorners.large),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = LessonlySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                SectionHeader("Формат резервной копии")
                SettingsItem(
                    "L",
                    "Lessonly (.lessonly)",
                    "Полный бинарный архив",
                    onClick = {
                        showExportOptions = false
                        onExport(true)
                    },
                )
                SettingsItem(
                    "{ }",
                    "Совместимый JSON (.json)",
                    "Без изображений фона виджетов и бинарных расширений",
                    onClick = {
                        showExportOptions = false
                        showJsonWarning = true
                    },
                )
                Spacer(Modifier.height(LessonlySpacing.medium))
            }
        }
    }

    if (showJsonWarning) {
        LessonlyAlertDialog(
            onDismissRequest = { showJsonWarning = false },
            title = { Text("Экспорт в старый формат") },
            text = {
                Text(
                    "JSON совместим со старыми версиями Lessonly, но не сохраняет изображения " +
                        "фона виджетов и бинарные расширения нового формата.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showJsonWarning = false
                    onExport(false)
                }) { Text("Экспортировать JSON") }
            },
            dismissButton = {
                TextButton(onClick = { showJsonWarning = false }) { Text("Отмена") }
            },
        )
    }

    state.importPreview?.let { preview ->
        LessonlyAlertDialog(
            onDismissRequest = onDismissImport,
            title = { Text("Предпросмотр резервной копии") },
            text = { Text(preview) },
            confirmButton = {
                TextButton(onClick = onConfirmImport) { Text("Восстановить") }
            },
            dismissButton = {
                TextButton(onClick = onDismissImport) { Text("Отмена") }
            },
        )
    }

    if (state.widgetPickerVisible) {
        ModalBottomSheet(
            onDismissRequest = {
                onStateChange(state.copy(widgetPickerVisible = false))
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = LessonlyCorners.large, topEnd = LessonlyCorners.large),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = LessonlySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                SectionHeader("Выбери виджет")
                state.widgetIds.forEachIndexed { index, id ->
                    SettingsItem(
                        marker = "▦",
                        title = "Виджет ${index + 1}",
                        subtitle = "ID $id",
                        onClick = { onChooseWidget(id) },
                    )
                }
                Spacer(Modifier.height(LessonlySpacing.medium))
            }
        }
    }
}

@Composable
private fun CategoryList(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular)) {
        Column {
            Text(
                "Настройки",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Выбери нужный раздел",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        categories.forEach { category ->
            SettingsItem(
                marker = category.marker,
                title = category.title,
                subtitle = category.subtitle,
                onClick = { onStateChange(state.copy(category = category.key)) },
            )
        }
        Text(
            "Lessonly · версия ${state.versionName.ifBlank { "—" }}",
            modifier = Modifier.padding(top = LessonlySpacing.small),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AppearanceSettings(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
    onSave: () -> Unit,
) {
    SectionHeader("Внешний вид")
    SettingsGroup {
        SelectionRow(
            "Цветовая тема",
            ThemeMode.entries.map { it.label() },
            state.appearance.themeMode.ordinal,
        ) { index ->
            onStateChange(
                state.copy(
                    appearance = state.appearance.copy(
                        themeMode = ThemeMode.entries[index],
                        darkMode = ThemeMode.entries[index] == ThemeMode.DARK,
                    ),
                ),
            )
        }
        SettingsDivider()
        SwitchRow(
            "Компактный режим",
            state.appearance.compact,
            { onStateChange(state.copy(appearance = state.appearance.copy(compact = it))) },
        )
        SettingsDivider()
        SwitchRow(
            "Анимации интерфейса",
            state.appearance.animations,
            { onStateChange(state.copy(appearance = state.appearance.copy(animations = it))) },
        )
        SettingsDivider()
        SelectionRow("Акцентный цвет", AppAppearance.accentNames, state.appearance.accentIndex) {
            onStateChange(state.copy(appearance = state.appearance.copy(accentIndex = it)))
        }
        SettingsDivider()
        SelectionRow(
            "Нижняя навигация",
            listOf("Прозрачная с размытием", "Непрозрачная"),
            state.appearance.navigationStyle.ordinal,
        ) { index ->
            onStateChange(
                state.copy(
                    appearance = state.appearance.copy(
                        navigationStyle = NavigationStyle.entries[index],
                    ),
                ),
            )
        }
    }
    SaveButton("Сохранить внешний вид", onSave)
}

@Composable
private fun WidgetSettings(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
    onSave: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
) {
    SectionHeader("Виджеты")
    SettingsGroup {
        SelectionRow("Цветовая тема виджета", WidgetStyle.paletteNames, state.widgetPaletteIndex) {
            onStateChange(state.copy(widgetPaletteIndex = it))
        }
        SettingsDivider()
        SettingsActionRow(
            "▦",
            "Оформление отдельного виджета",
            "Выбрать экземпляр и изменить его фон",
            onOpenWidgetPicker,
        )
        SettingsDivider()
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Размер текста",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    "${state.widgetTextScalePercent}%",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Slider(
                value = state.widgetTextScalePercent.toFloat(),
                onValueChange = {
                    onStateChange(state.copy(widgetTextScalePercent = it.toInt().coerceIn(80, 140)))
                },
                valueRange = 80f..140f,
                steps = 59,
            )
        }
        SettingsDivider()
        SelectionRow(
            "Содержимое виджета",
            listOf("Только ближайший урок", "Урок + 1 следующий", "Урок + 2 следующих"),
            state.widgetContentMode,
        ) { onStateChange(state.copy(widgetContentMode = it)) }
        SettingsDivider()
        SwitchRow(
            "Скрывать таймер, если урок не сегодня",
            state.hideFutureCountdown,
            { onStateChange(state.copy(hideFutureCountdown = it)) },
        )
    }
    SaveButton("Сохранить настройки виджетов", onSave)
}

@Composable
private fun ScheduleSettings(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
    onOpenProfiles: () -> Unit,
    onSave: () -> Unit,
) {
    SectionHeader("Расписание")
    SettingsGroup {
        SettingsActionRow(
            "◷",
            "Профили звонков и предметов",
            "Учебные дни, время уроков, кабинеты и предметы",
            onOpenProfiles,
        )
        SettingsDivider()
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text("Учебные каникулы", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
            if (state.schoolBreaks.isEmpty()) {
                Text(
                    "Даты каникул не указаны",
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
                state.schoolBreaks.forEach { schoolBreak ->
                    Text(
                        "${schoolBreak.name}: ${schoolBreak.start.format(formatter)} - " +
                            schoolBreak.endInclusive.format(formatter),
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SettingsDivider()
        SelectionRow(
            "Хранить прошедшие разовые изменения",
            listOf("До конца дня", "7 дней", "30 дней", "90 дней"),
            listOf(0, 7, 30, 90).indexOf(state.retentionDays).coerceAtLeast(0),
        ) { index ->
            onStateChange(state.copy(retentionDays = listOf(0, 7, 30, 90)[index]))
        }
    }
    SaveButton("Сохранить настройки расписания", onSave)
}

@Composable
private fun NotificationSettings(
    state: SettingsUiState,
    onStateChange: (SettingsUiState) -> Unit,
    onSave: () -> Unit,
) {
    val minutes = listOf(0, 5, 10, 15, 30, 45, 60)
    fun minuteLabel(value: Int) = if (value == 0) "В момент начала" else "За $value мин."

    SectionHeader("Уведомления")
    SettingsGroup {
        SwitchRow(
            "Напоминания включены",
            state.remindersEnabled,
            { onStateChange(state.copy(remindersEnabled = it)) },
        )
        SettingsDivider()
        SelectionRow(
            "Перед уроком",
            minutes.map(::minuteLabel),
            minutes.indexOf(state.lessonReminderMinutes).coerceAtLeast(0),
        ) { onStateChange(state.copy(lessonReminderMinutes = minutes[it])) }
        SettingsDivider()
        SelectionRow(
            "Перед событием",
            minutes.map(::minuteLabel),
            minutes.indexOf(state.eventReminderMinutes).coerceAtLeast(0),
        ) { onStateChange(state.copy(eventReminderMinutes = minutes[it])) }
        SettingsDivider()
        SwitchRow("Звук", state.reminderSound) {
            onStateChange(state.copy(reminderSound = it))
        }
        SettingsDivider()
        SwitchRow("Вибрация", state.reminderVibration) {
            onStateChange(state.copy(reminderVibration = it))
        }
    }
    SaveButton("Сохранить уведомления", onSave)
}

@Composable
private fun DataSettings(
    state: SettingsUiState,
    onExportClick: () -> Unit,
    onImport: () -> Unit,
    onUndo: () -> Unit,
) {
    SectionHeader("Данные и резервные копии")
    SettingsGroup {
        SettingsActionRow("⇧", "Экспортировать в файл", "Lessonly или совместимый JSON", onExportClick)
        SettingsDivider()
        SettingsActionRow("⇩", "Импортировать из файла", "Восстановить данные из копии", onImport)
        SettingsDivider()
        SettingsActionRow("↶", "Отменить последнее изменение", "Вернуть расписание или событие", onUndo)
        if (state.backupStatus.isNotBlank()) {
            SettingsDivider()
            Text(
                state.backupStatus,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NetSchoolSettings(state: SettingsUiState, onManageAccount: () -> Unit) {
    SectionHeader("Аккаунт NetSchool")
    SettingsGroup {
        Text(
            state.accountStatus.ifBlank { "Проверка состояния подключения…" },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        SettingsDivider()
        SettingsActionRow(
            "◉",
            "Управление аккаунтом",
            "Проверить подключение, выбрать ученика или выйти",
            onManageAccount,
        )
    }
}

@Composable
private fun UpdateSettings(
    state: SettingsUiState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onAutoCheckChange: (Boolean) -> Unit,
) {
    SectionHeader("Обновления")
    SettingsGroup {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
        ) {
            Text(
                "Установленная версия: ${state.versionName.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                when (val check = state.updateCheckState) {
                    is UpdateCheckState.Available ->
                        "Доступна версия ${check.info.versionName}"
                    UpdateCheckState.Checking -> "Проверяем обновления…"
                    is UpdateCheckState.Error -> check.message
                    UpdateCheckState.UpToDate -> "Установлена актуальная версия"
                    UpdateCheckState.Unsupported -> "Текущая версия больше не поддерживается"
                    UpdateCheckState.Idle -> "Проверка ещё не выполнялась"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (state.updateLastCheck.isNotBlank()) {
                Text(
                    "Последняя проверка: ${state.updateLastCheck}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SettingsDivider()
        SwitchRow(
            title = "Автоматически проверять обновления",
            checked = state.updateAutoCheck,
            onCheckedChange = onAutoCheckChange,
        )
        SettingsDivider()
        val available = state.updateCheckState as? UpdateCheckState.Available
        if (available != null) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                Text(
                    "Что нового:",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                available.info.releaseNotes.forEach { note ->
                    Text(
                        "• $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (state.updateDownloadState.downloading) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { state.updateDownloadState.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${state.updateDownloadState.percent}% · " +
                        "${state.updateDownloadState.downloadedBytes / 1024} КБ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onCancel) { Text("Отменить загрузку") }
            }
        }
        state.updateDownloadState.error?.let { error ->
            Text(
                error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
        ) {
            Button(
                onClick = onCheck,
                enabled = state.updateCheckState !is UpdateCheckState.Checking &&
                    !state.updateDownloadState.downloading,
                modifier = Modifier.weight(1f),
            ) {
                Text("Проверить")
            }
            if (available != null) {
                if (state.updateCheckedApkReady) {
                    Button(onClick = onInstall, modifier = Modifier.weight(1f)) {
                        Text("Установить")
                    }
                } else {
                    Button(
                        onClick = onDownload,
                        enabled = !state.updateDownloadState.downloading,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Скачать")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsActionRow(
    marker: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionMarker(marker)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CenteredGlyph("›")
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SelectionRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    var showSheet by rememberSaveable(title) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showSheet = true }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                options.getOrNull(selectedIndex) ?: options.first(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("⌄", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = LessonlyCorners.large, topEnd = LessonlyCorners.large),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = LessonlySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
            ) {
                SectionHeader(title)
                options.forEachIndexed { index, option ->
                    Surface(
                        onClick = {
                            onSelected(index)
                            showSheet = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(LessonlyCorners.small),
                        color = if (index == selectedIndex) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = index == selectedIndex, onClick = null)
                            Spacer(Modifier.width(6.dp))
                            Text(option, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(LessonlySpacing.medium))
            }
        }
    }
}

@Composable
private fun SaveButton(title: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Text(title)
    }
}

private data class SettingsCategory(
    val key: String,
    val marker: String,
    val title: String,
    val subtitle: String,
)

private val categories = listOf(
    SettingsCategory(SettingsCategories.APPEARANCE, "◉", "Внешний вид", "Тема, акцент, навигация и параметры интерфейса"),
    SettingsCategory(SettingsCategories.WIDGETS, "▦", "Виджеты", "Содержимое, масштаб текста и оформление экземпляров"),
    SettingsCategory(SettingsCategories.SCHEDULE, "▣", "Расписание", "Учебные дни, каникулы, звонки и хранение изменений"),
    SettingsCategory(SettingsCategories.NOTIFICATIONS, "♧", "Уведомления", "Напоминания об уроках и событиях"),
    SettingsCategory(SettingsCategories.DATA, "▤", "Данные и резервные копии", "Экспорт, импорт и отмена последнего изменения"),
    SettingsCategory(SettingsCategories.NETSCHOOL, "◎", "Аккаунт NetSchool", "Подключение, ученик, сессия и выход"),
    SettingsCategory(SettingsCategories.UPDATES, "↻", "Обновления", "Проверка, загрузка и установка новой версии"),
)

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Как в системе"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}
