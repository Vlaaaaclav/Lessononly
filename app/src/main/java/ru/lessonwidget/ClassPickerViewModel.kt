package ru.lessonwidget

import android.app.Application
import android.database.SQLException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class ClassPickerUiState(
    val classes: List<SchoolClass> = emptyList(),
    val selectedClassId: String? = null,
    val isLoading: Boolean = true,
    val isSelecting: Boolean = false,
    val selectionComplete: Boolean = false,
    val error: String? = null,
)

class ClassPickerViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(ClassPickerUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val (classes, selectedClassId) = withContext(Dispatchers.IO) {
                    Store.schoolClasses(getApplication<Application>()) to
                        Store.selectedClassId(getApplication<Application>())
                }
                _uiState.update {
                    it.copy(
                        classes = classes,
                        selectedClassId = selectedClassId,
                        isLoading = false,
                    )
                }
            } catch (error: IOException) {
                showError(error, "Не удалось загрузить список классов.")
            } catch (error: SQLException) {
                showError(error, "Не удалось загрузить список классов.")
            } catch (error: IllegalArgumentException) {
                showError(error, "Не удалось загрузить список классов.")
            }
        }
    }

    fun selectClass(classId: String) {
        val state = _uiState.value
        if (state.isLoading || state.isSelecting || state.classes.none { it.id == classId }) return
        if (state.selectedClassId == classId) {
            _uiState.update { it.copy(selectionComplete = true) }
            return
        }

        _uiState.update { it.copy(isSelecting = true, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Store.selectClass(getApplication<Application>(), classId)
                }
                _uiState.update {
                    it.copy(
                        selectedClassId = classId,
                        isSelecting = false,
                        selectionComplete = true,
                    )
                }
            } catch (error: IllegalArgumentException) {
                showError(error, "Не удалось выбрать класс.")
            } catch (error: IOException) {
                showError(error, "Не удалось сохранить выбранный класс.")
            } catch (error: SQLException) {
                showError(error, "Не удалось сохранить выбранный класс.")
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    private fun showError(error: Exception, fallback: String) {
        _uiState.update {
            it.copy(
                isLoading = false,
                isSelecting = false,
                error = error.message ?: fallback,
            )
        }
    }
}
