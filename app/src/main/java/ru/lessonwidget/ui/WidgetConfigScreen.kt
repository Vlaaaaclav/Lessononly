package ru.lessonwidget.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import ru.lessonwidget.GradientDirection
import ru.lessonwidget.WidgetBackground
import ru.lessonwidget.WidgetBackgroundType
import ru.lessonwidget.WidgetConfigUiState
import ru.lessonwidget.WidgetRegistry

@Composable
internal fun WidgetConfigScreen(
    state: WidgetConfigUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onSelectClass: (String) -> Unit,
    onSelectType: (WidgetBackgroundType) -> Unit,
    onSelectDirection: (GradientDirection) -> Unit,
    onFirstColorChange: (String) -> Unit,
    onSecondColorChange: (String) -> Unit,
    onAlphaChange: (Int) -> Unit,
    onPickImage: () -> Unit,
    onSave: () -> Unit,
) {
    val typeNames = listOf("Стандартный", "Однотонный", "Градиент", "Изображение", "Прозрачный")
    val directionNames = listOf("Горизонтально", "Вертикально", "По диагонали")
    val selectedClassName = state.classes.firstOrNull { it.id == state.selectedClassId }?.name.orEmpty()
    val background = state.background

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingState("Загружаем настройки виджета")
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = LessonlySpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Настройки виджета",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "Класс и оформление настраиваются отдельно для этого экземпляра.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LessonlySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
            ) {
                ConfigGroup {
                    val type = WidgetRegistry.definition(state.widgetType)
                    Text(
                        type.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        type.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = onNameChange,
                        label = { Text("Название экземпляра") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = lessonlyOutlinedTextFieldColors(),
                    )
                    ConfigSelection(
                        title = "Класс расписания",
                        selected = selectedClassName,
                        options = state.classes.map { it.name },
                        onSelect = { index -> state.classes.getOrNull(index)?.let { onSelectClass(it.id) } },
                    )
                    state.preview?.let { preview ->
                        Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small)) {
                            Text(
                                "Предпросмотр",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            WidgetTypePreview(state.widgetType, preview, height = 152.dp)
                        }
                    }
                }
                ConfigGroup {
                    ConfigSelection(
                        title = "Тип фона",
                        selected = typeNames[background.type.ordinal],
                        options = typeNames,
                        onSelect = { onSelectType(WidgetBackgroundType.entries[it]) },
                    )
                    if (background.type == WidgetBackgroundType.SOLID ||
                        background.type == WidgetBackgroundType.GRADIENT
                    ) {
                        OutlinedTextField(
                            value = state.firstColorInput,
                            onValueChange = onFirstColorChange,
                            label = {
                                Text(
                                    if (background.type == WidgetBackgroundType.SOLID) "Цвет"
                                    else "Первый цвет",
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = lessonlyOutlinedTextFieldColors(),
                        )
                    }
                    if (background.type == WidgetBackgroundType.GRADIENT) {
                        OutlinedTextField(
                            value = state.secondColorInput,
                            onValueChange = onSecondColorChange,
                            label = { Text("Второй цвет") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = lessonlyOutlinedTextFieldColors(),
                        )
                        ConfigSelection(
                            title = "Направление градиента",
                            selected = directionNames[background.direction.ordinal],
                            options = directionNames,
                            onSelect = { onSelectDirection(GradientDirection.entries[it]) },
                        )
                    }
                    if (background.type == WidgetBackgroundType.IMAGE) {
                        Text(
                            state.imageStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.error == null) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        OutlinedButton(onClick = onPickImage, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.isImportingImage) "Обрабатываем…" else "Выбрать изображение")
                        }
                        state.imagePreview?.let { preview ->
                            ImagePreview(preview, background.alpha)
                        }
                    }
                    if (background.type == WidgetBackgroundType.SOLID ||
                        background.type == WidgetBackgroundType.GRADIENT ||
                        background.type == WidgetBackgroundType.TRANSPARENT
                    ) {
                        BackgroundPreview(
                            background = background,
                            firstColor = parseColor(state.firstColorInput) ?: Color(background.colorStart),
                            secondColor = parseColor(state.secondColorInput) ?: Color(background.colorEnd),
                        )
                    }
                    Text(
                        "Непрозрачность: ${background.alpha * 100 / 255}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Slider(
                        value = background.alpha.toFloat(),
                        onValueChange = { onAlphaChange(it.toInt()) },
                        valueRange = 0f..255f,
                    )
                    state.error?.let { ErrorState(it) }
                }
            }

            Button(
                onClick = onSave,
                enabled = !state.isLoading && !state.isSaving && !state.isImportingImage,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.small),
            ) {
                Text(if (state.isSaving) "Сохраняем…" else "Сохранить для этого виджета")
            }
        }
    }
}

@Composable
private fun ConfigGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .padding(LessonlySpacing.medium),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
    ) {
        content()
    }
}

@Composable
private fun ConfigSelection(
    title: String,
    selected: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember(title) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small)) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = options.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    selected.ifBlank { "Не выбрано" },
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
            ) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = { Text(option, color = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            expanded = false
                            onSelect(index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BackgroundPreview(
    background: WidgetBackground,
    firstColor: Color,
    secondColor: Color,
) {
    val shape = MaterialTheme.shapes.medium
    val alpha = background.alpha / 255f
    val brush = when (background.type) {
        WidgetBackgroundType.SOLID -> Brush.linearGradient(listOf(firstColor, firstColor))
        WidgetBackgroundType.GRADIENT -> when (background.direction) {
            GradientDirection.HORIZONTAL -> Brush.horizontalGradient(listOf(firstColor, secondColor))
            GradientDirection.VERTICAL -> Brush.verticalGradient(listOf(firstColor, secondColor))
            GradientDirection.DIAGONAL -> Brush.linearGradient(
                colors = listOf(firstColor, secondColor),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
        else -> null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .then(
                if (background.type == WidgetBackgroundType.TRANSPARENT) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape)
                } else {
                    Modifier.background(
                        brush ?: Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)),
                    )
                },
            )
            .graphicsLayer(alpha = alpha),
    )
}

@Composable
private fun ImagePreview(image: ImageBitmap, alpha: Int) {
    Image(
        bitmap = image,
        contentDescription = "Предпросмотр изображения фона",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(MaterialTheme.shapes.medium)
            .graphicsLayer(alpha = alpha / 255f),
    )
}

private fun parseColor(value: String): Color? =
    try {
        Color(android.graphics.Color.parseColor(value.trim()))
    } catch (_: IllegalArgumentException) {
        null
    }

@Composable
private fun lessonlyOutlinedTextFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        cursorColor = MaterialTheme.colorScheme.primary,
    )
