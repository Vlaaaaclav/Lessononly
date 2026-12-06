package ru.lessonwidget.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import ru.lessonwidget.R
import ru.lessonwidget.LessonWidgetRenderModel
import ru.lessonwidget.WidgetCatalogUiState
import ru.lessonwidget.WidgetConfiguration
import ru.lessonwidget.WidgetType
import ru.lessonwidget.WidgetTypeDefinition

@Composable
internal fun WidgetCatalogScreen(
    state: WidgetCatalogUiState,
    onBack: () -> Unit,
    onAddWidget: (WidgetType) -> Unit,
    onConfigureWidget: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = onBack)
            Column(modifier = Modifier.weight(1f)) {
                Text("Виджеты", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Выбери формат и настрой каждый экземпляр отдельно.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.isLoading && state.previews.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingState("Загружаем виджеты")
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = LessonlySpacing.medium,
                vertical = LessonlySpacing.small,
            ),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        ) {
            state.error?.let { error ->
                item { ErrorState(error) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Каталог", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Предпросмотр использует текущее расписание и выбранный класс.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.definitions, key = { it.type.name }) { definition ->
                WidgetTypeCard(
                    definition = definition,
                    preview = state.previews[definition.type],
                    onAdd = { onAddWidget(definition.type) },
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("На устройстве", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Настрой экземпляр или удали его через меню лаунчера.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onBack) { Text("Готово") }
                }
            }
            if (state.installed.isEmpty()) {
                item {
                    Text(
                        "Установленных виджетов пока нет.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.installed, key = { it.appWidgetId }) { configuration ->
                    InstalledWidgetRow(configuration, onConfigureWidget)
                }
            }
        }
    }
}

@Composable
private fun WidgetTypeCard(
    definition: WidgetTypeDefinition,
    preview: LessonWidgetRenderModel?,
    onAdd: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(LessonlySpacing.medium),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
        ) {
            Text(definition.title, style = MaterialTheme.typography.titleSmall)
            Text(
                definition.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            preview?.let { WidgetTypePreview(definition.type, it) }
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Text("Добавить на экран")
            }
        }
    }
}

@Composable
internal fun WidgetTypePreview(
    type: WidgetType,
    model: LessonWidgetRenderModel,
    height: Dp = 124.dp,
) {
    val accent = Color(model.accentColor)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(20.dp)),
    ) {
        Image(
            bitmap = model.background.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.widget_cap_icon),
                    contentDescription = null,
                    modifier = Modifier.width(19.dp).height(19.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Lessonly · ${model.className}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFF3F6FC),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (type == WidgetType.WEEK_SCHEDULE) "Неделя" else model.day,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9CAAC0),
                    maxLines = 1,
                )
            }
            when (type) {
                WidgetType.SCHEDULE, WidgetType.CURRENT_LESSON -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xA8151E2E))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(4.dp)
                                .height(38.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                model.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                            )
                            Text(
                                model.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF3F6FC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOf(model.room, model.time).filter(String::isNotBlank).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF9CAAC0),
                                maxLines = 1,
                            )
                        }
                    }
                    model.progressPercent?.let { percent ->
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { percent / 100f },
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                            color = accent,
                            trackColor = Color(0x5537475C),
                        )
                    }
                    if (model.countdownText.isNotBlank()) {
                        Text(
                            "${model.countdownCaption} · ${model.countdownText}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9CAAC0),
                            maxLines = 1,
                        )
                    }
                }
                WidgetType.NEXT_LESSON -> {
                    val lesson = model.nextLesson
                    PreviewSurface {
                        Text("СЛЕДУЮЩИЙ УРОК", style = MaterialTheme.typography.labelSmall, color = accent)
                        Text(
                            lesson?.title ?: "Занятий больше нет",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFFF3F6FC),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(lesson?.date, lesson?.time, model.countdownText.takeIf(String::isNotBlank))
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9CAAC0),
                            maxLines = 1,
                        )
                    }
                }
                WidgetType.DAY_AGENDA -> {
                    val lessons = model.todayLessons.take(if (height < 130.dp) 1 else 3)
                    if (lessons.isEmpty()) {
                        Text(
                            model.todayStatus.ifBlank { "Занятий нет" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF9CAAC0),
                        )
                    } else {
                        lessons.forEach { lesson ->
                            val current = model.status == "Идёт урок" &&
                                lesson.title == model.title.substringBefore(" · Замена")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (current) Color(0xA8151E2E) else Color(0x66111B2C))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                lesson.number?.let { number ->
                                    Box(
                                        modifier = Modifier
                                            .width(20.dp)
                                            .height(20.dp)
                                            .clip(CircleShape)
                                            .background(if (current) accent else Color(0x6637475C)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            number,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFF3F6FC),
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    lesson.time,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (current) accent else Color(0xFF9CAAC0),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    lesson.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFF3F6FC),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                WidgetType.WEEK_OVERVIEW -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        model.weekDays.forEach { rawDay ->
                            val pieces = rawDay.split('\n')
                            Column(
                                modifier = Modifier.weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xA8111B2C))
                                    .padding(vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(pieces.firstOrNull().orEmpty(), style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CAAC0))
                                Text(
                                    pieces.getOrNull(1)?.substringAfter("·")?.trim().orEmpty(),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    Text(
                        "Всего · ${model.weekTotal} уроков",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9CAAC0),
                    )
                }
                WidgetType.WEEK_SCHEDULE -> {
                    model.weekSchedule.filter { it.lessons.isNotEmpty() }.take(2).forEach { day ->
                        Text(
                            "${day.day} · ${day.lessons.take(2).joinToString(" · ") { it.title }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFF3F6FC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (model.weekSchedule.none { it.lessons.isNotEmpty() }) {
                        Text("На этой неделе занятий нет", color = Color(0xFF9CAAC0))
                    }
                }
                WidgetType.EVENTS -> {
                    model.events.take(2).forEach { event ->
                        Text(
                            "${event.date} · ${event.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFF3F6FC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (model.events.isEmpty()) {
                        Text("Ближайших событий нет", color = Color(0xFF9CAAC0))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSurface(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xA8151E2E))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
private fun InstalledWidgetRow(
    configuration: WidgetConfiguration,
    onConfigure: (Int) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(configuration.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${configuration.className} · ${configuration.appWidgetId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(LessonlySpacing.small))
            TextButton(onClick = { onConfigure(configuration.appWidgetId) }) {
                Text("Настроить")
            }
        }
    }
}
