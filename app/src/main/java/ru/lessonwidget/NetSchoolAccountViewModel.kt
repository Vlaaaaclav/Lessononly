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

data class NetSchoolAccountUiState(
    val regionName: String = NetSchoolRegions.supported.single().name,
    val isLoading: Boolean = false,
    val isAuthenticated: Boolean = false,
    val hasSavedSession: Boolean = false,
    val statusMessage: String = "Проверяем сохранённую сессию…",
    val profiles: List<NetSchoolProfile> = emptyList(),
    val selectedProfileId: Int? = null,
    val isProfilePickerVisible: Boolean = false,
)

class NetSchoolAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NetSchoolAuthRepository(application.applicationContext)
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
