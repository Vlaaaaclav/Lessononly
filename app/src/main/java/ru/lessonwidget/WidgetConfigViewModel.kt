package ru.lessonwidget

import android.app.Application
import android.database.SQLException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class WidgetConfigUiState(
    val appWidgetId: Int = android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID,
    val widgetType: WidgetType = WidgetType.SCHEDULE,
    val name: String = "",
    val background: WidgetBackground = WidgetBackground(),
    val preview: LessonWidgetRenderModel? = null,
    val classes: List<SchoolClass> = emptyList(),
    val selectedClassId: String? = null,
    val firstColorInput: String = "#111827",
    val secondColorInput: String = "#0B101B",
    val imageStatus: String = "Изображение не выбрано",
    val imagePreview: ImageBitmap? = null,
    val isLoading: Boolean = true,
    val isImportingImage: Boolean = false,
    val isSaving: Boolean = false,
    val saveComplete: Boolean = false,
    val error: String? = null,
)

internal class WidgetConfigViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(WidgetConfigUiState())
    val uiState = _uiState.asStateFlow()
    private val stagedImageFiles = mutableListOf<File>()
    private var savedSuccessfully = false
    private var initializedWidgetId: Int? = null
    private var previewJob: Job? = null

    fun initialize(appWidgetId: Int) {
        if (initializedWidgetId == appWidgetId) return
        initializedWidgetId = appWidgetId
        _uiState.update { it.copy(appWidgetId = appWidgetId, isLoading = true) }
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val classes = Store.schoolClasses(appContext)
                    val configuration = WidgetConfigurationRepository.load(appContext, appWidgetId)
                    val background = configuration.background
                    val imageFile = background.imageFileName?.let {
                        File(appContext.filesDir, "widget-backgrounds/$it")
                    }?.takeIf(File::isFile)
                    val image = imageFile?.let(::decodePreview)
                    val preview = WidgetDataRepository.preview(
                        appContext,
                        configuration.type,
                        configuration.classId,
                        background,
                    )
                    WidgetConfigUiState(
                        appWidgetId = appWidgetId,
                        widgetType = configuration.type,
                        name = configuration.name,
                        background = background,
                        preview = preview,
                        classes = classes,
                        selectedClassId = configuration.classId,
                        firstColorInput = formatColor(background.colorStart),
                        secondColorInput = formatColor(background.colorEnd),
                        imageStatus = when {
                            background.imageFileName == null -> "Изображение не выбрано"
                            image == null -> "Изображение недоступно. Выбери его снова."
                            else -> "Локальное изображение выбрано."
                        },
                        imagePreview = image,
                        isLoading = false,
                    )
                }
                _uiState.value = loaded
            } catch (error: IOException) {
                showError(error.message ?: "Не удалось загрузить настройки виджета.")
            } catch (error: SQLException) {
                showError(error.message ?: "Не удалось загрузить настройки виджета.")
            } catch (error: IllegalArgumentException) {
                showError(error.message ?: "Не удалось загрузить настройки виджета.")
            }
        }
    }

    fun selectClass(classId: String) {
        if (_uiState.value.classes.none { it.id == classId }) return
        _uiState.update { it.copy(selectedClassId = classId, error = null) }
        refreshPreview()
    }

    fun updateName(name: String) {
        _uiState.update { it.copy(name = name.take(40), error = null) }
    }

    fun selectType(type: WidgetBackgroundType) {
        _uiState.update { it.copy(background = it.background.copy(type = type), error = null) }
        refreshPreview()
    }

    fun selectDirection(direction: GradientDirection) {
        _uiState.update { it.copy(background = it.background.copy(direction = direction), error = null) }
        refreshPreview()
    }

    fun updateFirstColor(value: String) {
        _uiState.update { it.copy(firstColorInput = value, error = null) }
        if (parseColor(value) != null) refreshPreview()
    }

    fun updateSecondColor(value: String) {
        _uiState.update { it.copy(secondColorInput = value, error = null) }
        if (parseColor(value) != null) refreshPreview()
    }

    fun updateAlpha(alpha: Int) {
        _uiState.update {
            it.copy(background = it.background.copy(alpha = alpha.coerceIn(0, 255)))
        }
        refreshPreview()
    }

    fun importImage(uri: Uri) {
        val state = _uiState.value
        if (state.isLoading || state.isImportingImage) return
        _uiState.update {
            it.copy(isImportingImage = true, error = null, imageStatus = "Обрабатываем изображение…")
        }
        viewModelScope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { importImageFile(uri, state.appWidgetId) }
                val previousName = _uiState.value.background.imageFileName
                _uiState.update {
                    it.copy(
                        background = it.background.copy(
                            type = WidgetBackgroundType.IMAGE,
                            imageFileName = imported.file.name,
                        ),
                        imagePreview = imported.preview,
                        imageStatus = "Изображение сохранено локально.",
                        isImportingImage = false,
                    )
                }
                refreshPreview()
                stagedImageFiles += imported.file
                stagedImageFiles.filter { it.name == previousName && it != imported.file }
                    .forEach { old -> old.delete(); stagedImageFiles.remove(old) }
            } catch (error: IOException) {
                showImageError(error.message ?: "Не удалось обработать изображение.")
            } catch (error: SecurityException) {
                showImageError("Нет доступа к выбранному изображению.")
            }
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving) return
        val first = parseColor(state.firstColorInput)
        val second = parseColor(state.secondColorInput)
        if ((state.background.type == WidgetBackgroundType.SOLID ||
                state.background.type == WidgetBackgroundType.GRADIENT) &&
            (first == null || second == null)
        ) {
            showError("Введи цвет в формате #RRGGBB или #AARRGGBB.")
            return
        }
        val selectedClass = state.classes.firstOrNull { it.id == state.selectedClassId }
        if (selectedClass == null) {
            showError("Выбери класс для виджета.")
            return
        }
        val background = state.background.copy(
            colorStart = first ?: state.background.colorStart,
            colorEnd = second ?: state.background.colorEnd,
            imageFileName = state.background.imageFileName.takeIf {
                state.background.type == WidgetBackgroundType.IMAGE
            },
        )
        if (background.type == WidgetBackgroundType.IMAGE &&
            background.imageFileName?.let {
                File(appContext.filesDir, "widget-backgrounds/$it").isFile
            } != true
        ) {
            showError("Изображение недоступно. Выбери его снова.")
            return
        }

        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    WidgetConfigurationRepository.save(
                        appContext,
                        WidgetConfiguration(
                            appWidgetId = state.appWidgetId,
                            type = state.widgetType,
                            name = state.name,
                            classId = selectedClass.id,
                            className = selectedClass.name,
                            background = background,
                        ),
                    )
                }
                savedSuccessfully = true
                stagedImageFiles.filter { it.name != background.imageFileName }.forEach(File::delete)
                stagedImageFiles.clear()
                _uiState.update {
                    it.copy(isSaving = false, saveComplete = true)
                }
            } catch (error: IllegalArgumentException) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "Не удалось сохранить фон виджета.",
                    )
                }
            } catch (error: IOException) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "Не удалось сохранить фон виджета.",
                    )
                }
            } catch (error: SQLException) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "Не удалось сохранить фон виджета.",
                    )
                }
            }
        }
    }

    override fun onCleared() {
        previewJob?.cancel()
        if (!savedSuccessfully) stagedImageFiles.forEach(File::delete)
        super.onCleared()
    }

    private fun refreshPreview() {
        val state = _uiState.value
        val classId = state.selectedClassId ?: return
        val background = state.background.copy(
            colorStart = parseColor(state.firstColorInput) ?: state.background.colorStart,
            colorEnd = parseColor(state.secondColorInput) ?: state.background.colorEnd,
        )
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            try {
                delay(100)
                val model = withContext(Dispatchers.IO) {
                    WidgetDataRepository.preview(
                        appContext,
                        state.widgetType,
                        classId,
                        background,
                    )
                }
                _uiState.update { current ->
                    if (current.appWidgetId == state.appWidgetId &&
                        current.selectedClassId == classId &&
                        current.background == state.background &&
                        current.firstColorInput == state.firstColorInput &&
                        current.secondColorInput == state.secondColorInput
                    ) {
                        current.copy(preview = model)
                    } else {
                        current
                    }
                }
            } catch (error: SQLException) {
                showError(error.message ?: "Не удалось обновить предпросмотр виджета.")
            } catch (error: IllegalStateException) {
                showError(error.message ?: "Не удалось обновить предпросмотр виджета.")
            } catch (error: IllegalArgumentException) {
                showError(error.message ?: "Не удалось обновить предпросмотр виджета.")
            }
        }
    }

    private fun importImageFile(uri: Uri, appWidgetId: Int): ImportedImage {
        val directory = File(appContext.filesDir, "widget-backgrounds")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Не удалось создать папку для изображений.")
        }
        val destination = File(directory, "widget_${appWidgetId}_${System.currentTimeMillis()}.jpg")
        val source = File.createTempFile("widget_${appWidgetId}_", ".source", directory)
        val temporary = try {
            File.createTempFile("widget_${appWidgetId}_", ".jpg", directory)
        } catch (error: IOException) {
            source.delete()
            throw error
        }
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Система не предоставила доступ к выбранному изображению.")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Выбранный файл не является изображением.")
            }
            var sampleSize = 1
            while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 1024) {
                sampleSize *= 2
            }
            val bitmap = BitmapFactory.decodeFile(
                source.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: throw IOException("Не удалось прочитать изображение.")
            temporary.outputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                    bitmap.recycle()
                    throw IOException("Не удалось сохранить изображение.")
                }
            }
            val previewBitmap = bitmap.asImageBitmap()
            Files.move(
                temporary.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
            return ImportedImage(destination, previewBitmap)
        } catch (error: SecurityException) {
            throw IOException("Нет доступа к выбранному изображению.", error)
        } finally {
            source.delete()
            temporary.delete()
        }
    }

    private fun decodePreview(file: File): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 1024) {
            sampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        ) ?: return null
        return bitmap.asImageBitmap()
    }

    private fun showImageError(message: String) {
        _uiState.update {
            it.copy(
                imageStatus = message,
                isImportingImage = false,
                error = message,
            )
        }
    }

    private fun showError(message: String) {
        _uiState.update { it.copy(isLoading = false, isSaving = false, error = message) }
    }

    private fun parseColor(value: String): Int? =
        try {
            Color.parseColor(value.trim())
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun formatColor(color: Int): String = "#%06X".format(0xFFFFFF and color)

    private data class ImportedImage(
        val file: File,
        val preview: ImageBitmap,
    )
}
