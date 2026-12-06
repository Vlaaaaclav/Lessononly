package ru.lessonwidget.ui

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import ru.lessonwidget.MainActivity
import ru.lessonwidget.WidgetBackgroundType
import ru.lessonwidget.WidgetConfigUiState

class WidgetConfigScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun selectingBackgroundTypeReportsTheChosenType() {
        var selectedType: WidgetBackgroundType? = null
        composeRule.setContent {
            LessonlyMaterialTheme(LocalContext.current.lessonlyPalette()) {
                WidgetConfigScreen(
                    state = WidgetConfigUiState(isLoading = false),
                    onBack = {},
                    onNameChange = {},
                    onSelectClass = {},
                    onSelectType = { selectedType = it },
                    onSelectDirection = {},
                    onFirstColorChange = {},
                    onSecondColorChange = {},
                    onAlphaChange = {},
                    onPickImage = {},
                    onSave = {},
                )
            }
        }

        composeRule.onNodeWithText("Стандартный").performClick()
        composeRule.onNodeWithText("Прозрачный").performClick()

        assertEquals(WidgetBackgroundType.TRANSPARENT, selectedType)
    }
}
