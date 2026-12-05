package ru.lessonwidget

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lessonwidget.ui.SettingsUiState
import java.io.ByteArrayOutputStream
import java.io.InputStream

object SettingsCategories {
    const val APPEARANCE = "appearance"
    const val WIDGETS = "widgets"
    const val SCHEDULE = "schedule"
    const val NOTIFICATIONS = "notifications"
    const val DATA = "data"
    const val NETSCHOOL = "netschool"
    const val UPDATES = "updates"
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState = _uiState.asStateFlow()
    private var pendingImportContent: ByteArray? = null

    init {
        loadSettings()
    }

    fun updateState(state: SettingsUiState) {
        _uiState.value = state
    }

    fun setCategory(category: String?) {
        _uiState.update { it.copy(category = category) }
    }

    private fun loadSettings() {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                val loaded = withContext(Dispatchers.IO) {
                    val appearance = Store.appAppearance(context)
                    val widgetStyle = Store.widgetStyle(context)
                    val accountStatus = try {
                        val session = NetSchoolAuthRepository(context).currentSession()
                        when {
                            session == null -> "Аккаунт не подключён."
                            session.selectedProfileId == null ->
                                "Сессия сохранена, но ученик не выбран. Открой управление аккаунтом."
                            else ->
                                "Сессия и выбранный ученик сохранены. Актуальность подключения проверяется на экране аккаунта."
                        }
                    } catch (error: NetSchoolAuthException) {
                        "Не удалось прочитать состояние сессии: ${error.message ?: "ошибка хранилища"}"
                    }
                    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                    SettingsUiState(
                        appearance = appearance,
                        widgetPaletteIndex = WidgetStyle.palettes.indexOfFirst {
                            it.backgroundStart == widgetStyle.backgroundStart &&
                                it.backgroundEnd == widgetStyle.backgroundEnd
                        }.coerceAtLeast(0),
                        widgetTextScalePercent = (widgetStyle.textScale * 100).toInt().coerceIn(80, 140),
                        widgetContentMode = when {
                            !widgetStyle.showLater -> 0
                            widgetStyle.laterCount == 1 -> 1
                            else -> 2
                        },
                        hideFutureCountdown = widgetStyle.hideCountdownWhenNotToday,
                        retentionDays = Store.dailyScheduleRetentionDays(context),
                        schoolBreaks = SchoolCalendar.breaks,
                        remindersEnabled = Store.remindersEnabled(context),
                        lessonReminderMinutes = Store.lessonReminderMinutes(context),
                        eventReminderMinutes = Store.eventReminderMinutes(context),
                        reminderSound = Store.reminderSoundEnabled(context),
                        reminderVibration = Store.reminderVibrationEnabled(context),
                        accountStatus = accountStatus,
                        versionName = version,
                        isLoading = false,
                    )
                }
                _uiState.update { current ->
                    loaded.copy(
                        category = current.category,
                        backupStatus = current.backupStatus,
                        toastMessage = current.toastMessage,
                        toastId = current.toastId,
                    )
                }
            } catch (error: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                showError(error)
            }
        }
    }

    fun saveAppearance(onSaved: (changed: Boolean) -> Unit) {
        val appearance = _uiState.value.appearance
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                val changed = withContext(Dispatchers.IO) {
                    val previous = Store.appAppearance(context)
                    Store.saveAppAppearance(context, appearance)
                    previous != Store.appAppearance(context)
                }
                notify("Внешний вид сохранён")
                onSaved(changed)
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun saveWidgets() {
        val state = _uiState.value
        val palette = WidgetStyle.palettes.getOrNull(state.widgetPaletteIndex)
        if (palette == null) {
            showError(IllegalArgumentException("Выбрана неизвестная тема виджета."))
            return
        }
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                withContext(Dispatchers.IO) {
                    Store.saveWidgetStyle(
                        context,
                        palette.copy(
                            textScale = state.widgetTextScalePercent / 100f,
                            showLater = state.widgetContentMode > 0,
                            laterCount = if (state.widgetContentMode == 1) 1 else 2,
                            hideCountdownWhenNotToday = state.hideFutureCountdown,
                        ),
                    )
                    requestWidgetRefresh(context)
                }
                notify("Настройки виджетов сохранены")
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun setWidgetPicker(ids: List<Int>) {
        if (ids.isEmpty()) {
            notify("Сначала добавь виджет на главный экран.")
            return
        }
        _uiState.update { it.copy(widgetIds = ids, widgetPickerVisible = true) }
    }

    fun closeWidgetPicker() {
        _uiState.update { it.copy(widgetPickerVisible = false) }
    }

    fun saveSchedule() {
        val retentionDays = _uiState.value.retentionDays
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.saveDailyScheduleRetentionDays(getApplication(), retentionDays)
                }
                notify("Настройки расписания сохранены")
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun saveNotifications(permissionGranted: Boolean? = null) {
        val state = _uiState.value
        val enabled = if (permissionGranted == false) false else state.remindersEnabled
        if (permissionGranted == false) {
            _uiState.update { it.copy(remindersEnabled = false) }
        }
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                withContext(Dispatchers.IO) {
                    Store.saveReminderSettings(
                        context,
                        enabled,
                        state.lessonReminderMinutes,
                        state.eventReminderMinutes,
                        state.reminderSound,
                        state.reminderVibration,
                    )
                    requestWidgetRefresh(context)
                }
                notify("Настройки уведомлений сохранены")
                if (permissionGranted == false) notify("Разрешение на уведомления не выдано")
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun undoLastChange() {
        viewModelScope.launch {
            try {
                val undone = withContext(Dispatchers.IO) {
                    Store.undoLastChange(getApplication())
                }
                _uiState.update {
                    it.copy(
                        backupStatus = if (undone) {
                            "Последнее изменение расписания или события отменено."
                        } else {
                            "Нет изменений, которые можно отменить."
                        },
                    )
                }
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun exportBackup(uri: Uri, lessonly: Boolean) {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                withContext(Dispatchers.IO) {
                    val content = if (lessonly) {
                        Store.exportLessonly(context)
                    } else {
                        Store.exportBackup(context).toByteArray(Charsets.UTF_8)
                    }
                    context.contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(content)
                    } ?: throw IllegalStateException("Не удалось открыть файл для записи.")
                }
                updateBackupStatus(
                    if (lessonly) {
                        "Полная резервная копия .lessonly сохранена."
                    } else {
                        "Совместимая JSON-копия сохранена без изображений фона виджетов."
                    },
                )
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun previewBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                val (content, preview) = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        it.readBounded(LessonlyFileFormat.MAX_FILE_SIZE)
                    } ?: throw IllegalStateException("Не удалось открыть файл.")
                    bytes to Store.previewBackup(bytes).summary()
                }
                pendingImportContent = content
                _uiState.update { it.copy(importPreview = preview) }
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun confirmImport() {
        val content = pendingImportContent
        if (content == null) {
            dismissImport()
            showError(IllegalStateException("Файл резервной копии не загружен. Выбери его снова."))
            return
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.importBackup(getApplication(), content)
                }
                pendingImportContent = null
                _uiState.update {
                    it.copy(
                        importPreview = null,
                        backupStatus = "Данные восстановлены. Перезапусти приложение для применения темы.",
                    )
                }
                notify("Резервная копия восстановлена")
            } catch (error: Exception) {
                pendingImportContent = null
                _uiState.update { it.copy(importPreview = null) }
                showError(error)
            }
        }
    }

    fun dismissImport() {
        pendingImportContent = null
        _uiState.update { it.copy(importPreview = null) }
    }

    private fun updateBackupStatus(message: String) {
        _uiState.update { it.copy(backupStatus = message) }
    }

    private fun showError(error: Exception) {
        val message = error.message?.takeIf(String::isNotBlank) ?: "Неизвестная ошибка."
        _uiState.update { it.copy(backupStatus = "Ошибка: $message") }
        notify("Не удалось выполнить действие: $message")
    }

    private fun notify(message: String) {
        _uiState.update {
            it.copy(toastMessage = message, toastId = it.toastId + 1)
        }
    }

    private fun InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "Файл резервной копии превышает допустимый размер." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
