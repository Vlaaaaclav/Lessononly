package ru.lessonwidget

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NetSchoolLoginUiState(
    val statusMessage: String = "Выполни вход на странице NetSchool или Госуслуг.",
    val retryVisible: Boolean = false,
    val isError: Boolean = false,
)

class NetSchoolLoginViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(NetSchoolLoginUiState())
    val uiState = _uiState.asStateFlow()
    private var loginCompleted = false
    private var timeoutJob: Job? = null

    fun beginAttempt() {
        loginCompleted = false
        _uiState.value = NetSchoolLoginUiState()
    }

    fun markLoginCompleted() {
        loginCompleted = true
        timeoutJob?.cancel()
    }

    fun startTimeout(timeoutMillis: Long) {
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            delay(timeoutMillis)
            if (!loginCompleted) {
                showError(
                    "Портал не завершил вход и не вернул callback. " +
                        "Проверь интернет или перезагрузи страницу.",
                )
            }
        }
    }

    fun showError(message: String) {
        _uiState.update { it.copy(statusMessage = message, retryVisible = true, isError = true) }
    }

    override fun onCleared() {
        timeoutJob?.cancel()
        super.onCleared()
    }
}
