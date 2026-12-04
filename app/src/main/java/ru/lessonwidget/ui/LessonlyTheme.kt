package ru.lessonwidget.ui

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.lessonwidget.isDarkUi
import ru.lessonwidget.uiAccent
import ru.lessonwidget.uiBackground
import ru.lessonwidget.uiError
import ru.lessonwidget.uiMutedText
import ru.lessonwidget.uiOutline
import ru.lessonwidget.uiPrimaryContainer
import ru.lessonwidget.uiSurface
import ru.lessonwidget.uiSurfaceHigh
import ru.lessonwidget.uiText

data class LessonlyPalette(
    val dark: Boolean,
    val primary: Color,
    val primaryContainer: Color,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val text: Color,
    val mutedText: Color,
    val outline: Color,
    val error: Color,
)

fun Context.lessonlyPalette() = LessonlyPalette(
    dark = isDarkUi(),
    primary = Color(uiAccent()),
    primaryContainer = Color(uiPrimaryContainer()),
    background = Color(uiBackground()),
    surface = Color(uiSurface()),
    surfaceHigh = Color(uiSurfaceHigh()),
    text = Color(uiText()),
    mutedText = Color(uiMutedText()),
    outline = Color(uiOutline()),
    error = Color(uiError()),
)

object LessonlySpacing {
    val small = 6.dp
    val regular = 10.dp
    val medium = 14.dp
    val large = 18.dp
}

object LessonlyCorners {
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
}

private val lessonlyTypography = Typography(
    titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 14.sp),
    bodyMedium = TextStyle(fontSize = 13.sp),
    bodySmall = TextStyle(fontSize = 11.sp),
)

private val lessonlyShapes = Shapes(
    small = RoundedCornerShape(LessonlyCorners.small),
    medium = RoundedCornerShape(LessonlyCorners.medium),
    large = RoundedCornerShape(LessonlyCorners.large),
)

@Composable
fun LessonlyMaterialTheme(
    palette: LessonlyPalette,
    content: @Composable () -> Unit,
) {
    val colors = if (palette.dark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = Color.White,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.text,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceHigh,
            onSurfaceVariant = palette.mutedText,
            outline = palette.outline,
            error = palette.error,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = Color.White,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.text,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceHigh,
            onSurfaceVariant = palette.mutedText,
            outline = palette.outline,
            error = palette.error,
        )
    }

    MaterialTheme(
        colorScheme = colors,
        typography = lessonlyTypography,
        shapes = lessonlyShapes,
        content = content,
    )
}
