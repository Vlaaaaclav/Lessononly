package ru.lessonwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.lessonwidget.ui.LessonlyMaterialTheme
import ru.lessonwidget.ui.WidgetConfigScreen
import ru.lessonwidget.ui.lessonlyPalette

class WidgetConfigActivity : ComponentActivity() {
    private val viewModel: WidgetConfigViewModel by viewModels()
    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let(viewModel::importImage)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(
            if (Store.appAppearance(this).darkMode) R.style.AppThemeDark else R.style.AppThemeLight,
        )
        super.onCreate(savedInstanceState)
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        setResult(
            Activity.RESULT_CANCELED,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            Toast.makeText(this, "Не удалось определить экземпляр виджета.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        viewModel.initialize(appWidgetId)
        setContent {
            LessonlyMaterialTheme(lessonlyPalette()) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(state.saveComplete) {
                    if (state.saveComplete) {
                        setResult(
                            Activity.RESULT_OK,
                            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                        )
                        finish()
                    }
                }
                WidgetConfigScreen(
                    state = state,
                    onBack = ::finish,
                    onNameChange = viewModel::updateName,
                    onSelectClass = viewModel::selectClass,
                    onSelectType = viewModel::selectType,
                    onSelectDirection = viewModel::selectDirection,
                    onFirstColorChange = viewModel::updateFirstColor,
                    onSecondColorChange = viewModel::updateSecondColor,
                    onAlphaChange = viewModel::updateAlpha,
                    onPickImage = { imagePicker.launch("image/*") },
                    onSave = viewModel::save,
                )
            }
        }
    }
}
