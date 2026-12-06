package ru.lessonwidget

import android.app.Application
import android.database.SQLException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class WidgetCatalogUiState(
    val definitions: List<WidgetTypeDefinition> = WidgetRegistry.definitions,
    val previews: Map<WidgetType, LessonWidgetRenderModel> = emptyMap(),
    val installed: List<WidgetConfiguration> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
)

internal class WidgetCatalogViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val _state = MutableStateFlow(WidgetCatalogUiState())
    val state = _state.asStateFlow()

    fun load() {
        _state.value = _state.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) {
                    val previews = WidgetRegistry.definitions.associate {
                        it.type to WidgetDataRepository.preview(appContext, it.type)
                    }
                    previews to WidgetConfigurationRepository.installed(appContext)
                }
                _state.value = _state.value.copy(
                    previews = catalog.first,
                    installed = catalog.second,
                    isLoading = false,
                )
            } catch (error: SQLException) {
                showError(error.message ?: "Не удалось загрузить список виджетов.")
            } catch (error: IllegalStateException) {
                showError(error.message ?: "Не удалось загрузить список виджетов.")
            } catch (error: IllegalArgumentException) {
                showError(error.message ?: "Не удалось загрузить список виджетов.")
            }
        }
    }

    private fun showError(message: String) {
        _state.value = _state.value.copy(isLoading = false, error = message)
    }
}
