package ru.lessonwidget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class NotificationDateGroup(
    val date: LocalDate,
    val notifications: List<AppNotification>,
)

data class NotificationsUiState(
    val isLoading: Boolean = true,
    val isClearing: Boolean = false,
    val groups: List<NotificationDateGroup> = emptyList(),
    val errorMessage: String? = null,
    val canResetCorruptHistory: Boolean = false,
    val confirmClear: Boolean = false,
)

class NotificationsViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(NotificationsUiState())
    val uiState = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val notifications = withContext(Dispatchers.IO) {
                    Store.notificationHistory(getApplication<Application>())
                }
                val groups = notifications.groupBy { notificationDate(it.timestampMillis) }
                    .map { (date, entries) -> NotificationDateGroup(date, entries) }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        groups = groups,
                        errorMessage = null,
                        canResetCorruptHistory = false,
                    )
                }
            } catch (error: JSONException) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        groups = emptyList(),
                        errorMessage = error.message ?: "История уведомлений повреждена.",
                        canResetCorruptHistory = true,
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        groups = emptyList(),
                        errorMessage = error.message ?: "Не удалось загрузить уведомления.",
                        canResetCorruptHistory = false,
                    )
                }
            }
        }
    }

    fun requestClear() = _uiState.update { it.copy(confirmClear = true) }

    fun cancelClear() = _uiState.update { it.copy(confirmClear = false) }

    fun confirmClear() {
        if (_uiState.value.isClearing) return
        _uiState.update { it.copy(confirmClear = false, isClearing = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    Store.clearNotificationHistory(context)
                    ReminderScheduler.clearCurrentNotification(context)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isClearing = false,
                        groups = emptyList(),
                        errorMessage = null,
                        canResetCorruptHistory = false,
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isClearing = false,
                        errorMessage = error.message ?: "Не удалось очистить уведомления.",
                    )
                }
            }
        }
    }

    fun resetCorruptHistory() {
        if (_uiState.value.isClearing) return
        _uiState.update { it.copy(isClearing = true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.clearNotificationHistory(getApplication<Application>())
                }
                refresh()
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isClearing = false,
                        errorMessage = error.message ?: "Не удалось сбросить историю.",
                    )
                }
            } finally {
                _uiState.update { it.copy(isClearing = false) }
            }
        }
    }

    private fun notificationDate(timestampMillis: Long): LocalDate =
        Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate()
}
