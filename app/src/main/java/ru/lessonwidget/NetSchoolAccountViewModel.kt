package ru.lessonwidget

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class NetSchoolAccountUiState(
    val regionName: String = NetSchoolRegions.supported.single().name,
    val isLoading: Boolean = false,
    val isAuthenticated: Boolean = false,
    val hasSavedSession: Boolean = false,
    val statusMessage: String = "Проверяем сохранённую сессию…",
    val profiles: List<NetSchoolProfile> = emptyList(),
    val selectedProfileId: Int? = null,
    val isProfilePickerVisible: Boolean = false,
    val isImporting: Boolean = false,
    val importStatus: String = "",
    val importedCount: Int = 0,
    val updatedCount: Int = 0,
    val removedCount: Int = 0,
    val lastSyncMillis: Long? = null,
    val importStartDate: LocalDate = LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)),
    val importEndDate: LocalDate = LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)),
)

class NetSchoolAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NetSchoolAuthRepository(application.applicationContext)
    private val dataRepository = NetSchoolDataRepository(application.applicationContext, repository)
    private val _uiState = MutableStateFlow(NetSchoolAccountUiState())
    val uiState = _uiState.asStateFlow()

    init {
        restoreSession()
    }

    fun restoreSession() {
        if (_uiState.value.isLoading) return
        _uiState.update {
            it.copy(isLoading = true, statusMessage = "Проверяем сохранённую сессию…")
        }
        viewModelScope.launch {
            try {
                val profiles = repository.restoreProfiles()
                val session = withContext(Dispatchers.IO) { repository.currentSession() }
                if (profiles == null) {
                    _uiState.update {
                        it.copy(
                            isAuthenticated = false,
                            hasSavedSession = false,
                            profiles = emptyList(),
                            selectedProfileId = null,
                            isProfilePickerVisible = false,
                            statusMessage = "Войди через портал NetSchool, чтобы подключить аккаунт.",
                        )
                    }
                } else {
                    acceptProfiles(profiles, session?.selectedProfileId)
                }
            } catch (error: NetSchoolAuthException) {
                val session = try {
                    withContext(Dispatchers.IO) { repository.currentSession() }
                } catch (_: NetSchoolAuthException) {
                    null
                }
                _uiState.update {
                    it.copy(
                        isAuthenticated = false,
                        hasSavedSession = session != null,
                        profiles = emptyList(),
                        selectedProfileId = session?.selectedProfileId,
                        isProfilePickerVisible = false,
                        statusMessage = error.message ?: "Не удалось восстановить сессию.",
                    )
                }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun completeLogin(deviceCode: Int) {
        if (deviceCode <= 0 || _uiState.value.isLoading) return
        _uiState.update {
            it.copy(isLoading = true, statusMessage = "Проверяем вход…")
        }
        viewModelScope.launch {
            try {
                val profiles = repository.completeLogin(deviceCode)
                val session = withContext(Dispatchers.IO) { repository.currentSession() }
                acceptProfiles(profiles, session?.selectedProfileId)
            } catch (error: NetSchoolAuthException) {
                _uiState.update {
                    it.copy(
                        isAuthenticated = false,
                        hasSavedSession = false,
                        isProfilePickerVisible = false,
                        statusMessage = error.message ?: "Не удалось выполнить вход.",
                    )
                }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun onLoginCancelled() {
        if (!_uiState.value.hasSavedSession) {
            _uiState.update { it.copy(statusMessage = "Вход отменён.") }
        }
    }

    fun showLoginError(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun showProfilePicker() {
        val state = _uiState.value
        if (!state.isLoading && state.profiles.isNotEmpty()) {
            _uiState.update { it.copy(isProfilePickerVisible = true) }
        }
    }

    fun dismissProfilePicker() {
        _uiState.update {
            it.copy(
                isProfilePickerVisible = false,
                statusMessage = "Вход выполнен. Выбери профиль ученика, чтобы продолжить.",
            )
        }
    }

    fun setImportStartDate(raw: String) {
        try {
            val date = LocalDate.parse(raw)
            _uiState.update { it.copy(importStartDate = date, importStatus = "") }
        } catch (_: DateTimeParseException) {
            _uiState.update { it.copy(importStatus = "Некорректная дата начала. Используй ГГГГ-ММ-ДД.") }
        }
    }

    fun setImportEndDate(raw: String) {
        try {
            val date = LocalDate.parse(raw)
            _uiState.update { it.copy(importEndDate = date, importStatus = "") }
        } catch (_: DateTimeParseException) {
            _uiState.update { it.copy(importStatus = "Некорректная дата окончания. Используй ГГГГ-ММ-ДД.") }
        }
    }

    fun importSchedule() {
        val state = _uiState.value
        if (state.isImporting || state.selectedProfileId == null) return
        if (state.importEndDate.isBefore(state.importStartDate)) {
            _uiState.update { it.copy(importStatus = "Дата окончания раньше даты начала.") }
            return
        }
        _uiState.update {
            it.copy(
                isImporting = true,
                importStatus = "Загружаем расписание NetSchool…",
            )
        }
        viewModelScope.launch {
            try {
                val result = dataRepository.loadSchedule(state.importStartDate, state.importEndDate)
                val sync = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    Store.syncNetSchoolSchedule(
                        context = context,
                        lessons = result.lessons,
                        profileId = result.profileId,
                        startDate = state.importStartDate,
                        endDate = state.importEndDate,
                        syncedAtMillis = result.updatedAt,
                    )
                }
                val baseStatus = if (result.isFromCache) {
                    "Использовано сохранённое расписание."
                } else {
                    "Синхронизация завершена."
                }
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importStatus = baseStatus,
                        importedCount = sync.importedCount,
                        updatedCount = sync.updatedCount,
                        removedCount = sync.removedCount,
                        lastSyncMillis = result.updatedAt,
                    )
                }
            } catch (error: NetSchoolAuthException) {
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importStatus = error.message ?: "Не удалось импортировать расписание.",
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importStatus = error.message ?: "Не удалось импортировать расписание.",
                    )
                }
            }
        }
    }

    fun selectProfile(profileId: Int) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        _uiState.update {
            it.copy(isLoading = true, isProfilePickerVisible = false, statusMessage = "Сохраняем профиль…")
        }
        viewModelScope.launch {
            try {
                repository.selectProfile(profile.id)
                _uiState.update {
                    it.copy(
                        isAuthenticated = true,
                        hasSavedSession = true,
                        selectedProfileId = profile.id,
                        statusMessage = "Подключено: ${profile.displayName}",
                        lastSyncMillis = Store.netSchoolLastSyncMillis(getApplication<Application>(), profile.id),
                    )
                }
            } catch (error: NetSchoolAuthException) {
                _uiState.update {
                    it.copy(
                        statusMessage = error.message ?: "Не удалось сохранить выбранный профиль.",
                    )
                }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun logout() {
        _uiState.update {
            it.copy(isLoading = true, statusMessage = "Удаляем сессию…")
        }
        viewModelScope.launch {
            try {
                repository.logout()
                withContext(Dispatchers.Main) {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
                _uiState.update {
                    it.copy(
                        isAuthenticated = false,
                        hasSavedSession = false,
                        profiles = emptyList(),
                        selectedProfileId = null,
                        isProfilePickerVisible = false,
                        statusMessage = "Аккаунт отключён.",
                    )
                }
            } catch (error: NetSchoolAuthException) {
                _uiState.update {
                    it.copy(statusMessage = error.message ?: "Не удалось удалить сессию.")
                }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    private suspend fun acceptProfiles(profiles: List<NetSchoolProfile>, selectedProfileId: Int?) {
        val selected = profiles.firstOrNull { it.id == selectedProfileId }
        when {
            profiles.isEmpty() -> _uiState.update {
                it.copy(
                    isAuthenticated = true,
                    hasSavedSession = true,
                    profiles = emptyList(),
                    selectedProfileId = null,
                    isProfilePickerVisible = false,
                    statusMessage = "Вход выполнен, но для аккаунта не найден профиль ученика.",
                )
            }
            selected != null -> _uiState.update {
                it.copy(
                    isAuthenticated = true,
                    hasSavedSession = true,
                    profiles = profiles,
                    selectedProfileId = selected.id,
                    isProfilePickerVisible = false,
                    statusMessage = "Подключено: ${selected.displayName}",
                    lastSyncMillis = Store.netSchoolLastSyncMillis(getApplication<Application>(), selected.id),
                )
            }
            profiles.size == 1 -> {
                _uiState.update {
                    it.copy(
                        isAuthenticated = true,
                        hasSavedSession = true,
                        profiles = profiles,
                        selectedProfileId = null,
                        isProfilePickerVisible = false,
                        statusMessage = "Вход выполнен. Выбираем профиль…",
                    )
                }
                try {
                    val profile = profiles.single()
                    repository.selectProfile(profile.id)
                    _uiState.update {
                        it.copy(
                            selectedProfileId = profile.id,
                            statusMessage = "Подключено: ${profile.displayName}",
                            lastSyncMillis = Store.netSchoolLastSyncMillis(getApplication<Application>(), profile.id),
                        )
                    }
                } catch (error: NetSchoolAuthException) {
                    _uiState.update {
                        it.copy(
                            statusMessage = error.message ?: "Не удалось сохранить выбранный профиль.",
                        )
                    }
                }
            }
            else -> _uiState.update {
                it.copy(
                    isAuthenticated = true,
                    hasSavedSession = true,
                    profiles = profiles,
                    selectedProfileId = null,
                    isProfilePickerVisible = true,
                    statusMessage = "Вход выполнен. Выбери профиль ученика.",
                )
            }
        }
    }
}
