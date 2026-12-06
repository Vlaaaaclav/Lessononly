package ru.lessonwidget

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.LocalContext
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap

private val widgetSurface = ColorProvider(Color(0xA8111B2C))
private val widgetSurfaceEmphasis = ColorProvider(Color(0xD4151E2E))

@Composable
internal fun AdaptiveLessonWidget(
    model: LessonWidgetRenderModel,
    width: Int,
    height: Int,
) {
    val compact = height < 110 || (width < 210 && height < 130)
    val narrow = width < 250
    val expanded = width >= 330 && height >= 170
    AdaptiveWidgetRoot(model, width, height) {
        when (model.type) {
            WidgetType.SCHEDULE -> when {
                compact -> ScheduleCompact(model)
                expanded -> ScheduleExpanded(model)
                else -> ScheduleMedium(model)
            }
            WidgetType.CURRENT_LESSON -> CurrentLesson(model, compact, expanded)
            WidgetType.NEXT_LESSON -> NextLesson(model, compact, expanded)
            WidgetType.DAY_AGENDA -> DayAgenda(model, compact, narrow, expanded)
            WidgetType.WEEK_OVERVIEW -> WeekOverview(model, compact, expanded)
            WidgetType.WEEK_SCHEDULE -> WeekSchedule(model, compact, narrow, expanded)
            WidgetType.EVENTS -> Events(model, compact, narrow, expanded)
        }
    }
}

@Composable
private fun AdaptiveWidgetRoot(
    model: LessonWidgetRenderModel,
    width: Int,
    height: Int,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val openIntent = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_SECTION, MainSection.SCHEDULE.ordinal)
        .putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DESTINATION_DAY_SCHEDULE)
        .putExtra(MainActivity.EXTRA_DATE, model.selectedDate)
        .putExtra(MainActivity.EXTRA_CLASS_ID, model.classId)
        .setData(android.net.Uri.parse("lessonly://widget/${model.appWidgetId}/schedule"))
    val inset = if (width < 230 || height < 110) 10.dp else 16.dp
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(ImageProvider(model.background))
            .padding(inset)
            .clickable(actionStartActivity(openIntent)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun BrandHeader(
    model: LessonWidgetRenderModel,
    date: String = model.day,
    compact: Boolean = false,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_cap_icon),
            contentDescription = null,
            modifier = GlanceModifier.width(if (compact) 18.dp else 21.dp)
                .height(if (compact) 18.dp else 21.dp),
        )
        Spacer(GlanceModifier.width(6.dp))
        WidgetLabel(
            text = "Lessonly",
            model = model,
            size = if (compact) 11 else 12,
            bold = true,
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        WidgetLabel(date, model, if (compact) 9 else 10, dim = true, maxLines = 1)
    }
}

@Composable
private fun ScheduleCompact(model: LessonWidgetRenderModel) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandHeader(model, compact = true)
        Spacer(GlanceModifier.height(3.dp))
        WidgetLabel(model.status, model, 9, accent = true, bold = true, maxLines = 1)
        WidgetLabel(model.title, model, 15, bold = true, maxLines = 1)
        if (model.progressPercent != null || model.countdownText.isNotBlank()) {
            Spacer(GlanceModifier.height(4.dp))
            ProgressLine(model)
        } else if (model.showLater && model.next != null) {
            WidgetLabel("Далее · ${model.next.time}", model, 10, dim = true, maxLines = 1)
        }
    }
}

@Composable
private fun ScheduleMedium(model: LessonWidgetRenderModel) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model)
        Spacer(GlanceModifier.height(8.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentMarker(model, 48)
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                WidgetLabel(model.status, model, 10, accent = true, bold = true, maxLines = 1)
                WidgetLabel(model.title, model, 17, bold = true, maxLines = 1)
                WidgetLabel(details(model), model, 10, dim = true, maxLines = 1)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        ProgressLine(model)
        NextLessonHint(model)
    }
}

@Composable
private fun ScheduleExpanded(model: LessonWidgetRenderModel) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model)
        Spacer(GlanceModifier.height(12.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentMarker(model, 68)
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                WidgetLabel(model.status, model, 12, accent = true, bold = true)
                WidgetLabel(model.title, model, 21, bold = true, maxLines = 1)
                WidgetLabel(details(model), model, 12, dim = true, maxLines = 1)
            }
            Box(
                modifier = GlanceModifier.width(1.dp).height(78.dp)
                    .background(ColorProvider(Color(model.textColor).copy(alpha = 0.18f))),
            ) {}
            Spacer(GlanceModifier.width(12.dp))
            model.progressPercent?.let { percent ->
                ProgressRing(model, percent)
            }
        }
        Spacer(GlanceModifier.height(9.dp))
        ProgressFooter(model)
        NextLessonHint(model)
    }
}

@Composable
private fun CurrentLesson(
    model: LessonWidgetRenderModel,
    compact: Boolean,
    expanded: Boolean,
) {
    if (expanded) {
        ScheduleExpanded(model)
        return
    }
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model, compact = compact)
        Spacer(GlanceModifier.height(if (compact) 5.dp else 9.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentMarker(model, if (compact) 38 else 58)
            Spacer(GlanceModifier.width(9.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                WidgetLabel(model.status, model, 10, accent = true, bold = true, maxLines = 1)
                WidgetLabel(
                    model.title,
                    model,
                    if (compact) 15 else if (expanded) 20 else 18,
                    bold = true,
                    maxLines = 1,
                )
                WidgetLabel(details(model), model, 10, dim = true, maxLines = 1)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        ProgressFooter(model)
    }
}

@Composable
private fun NextLesson(
    model: LessonWidgetRenderModel,
    compact: Boolean,
    expanded: Boolean,
) {
    val lesson = model.nextLesson
    Column(modifier = GlanceModifier.fillMaxSize()) {
        if (compact) BrandHeader(model, compact = true)
        Spacer(GlanceModifier.defaultWeight())
        Row(
            modifier = GlanceModifier.fillMaxWidth()
                .background(widgetSurfaceEmphasis)
                .cornerRadius(30.dp)
                .padding(horizontal = if (compact) 9.dp else 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Image(
                    provider = ImageProvider(R.drawable.widget_cap_icon),
                    contentDescription = null,
                    modifier = GlanceModifier.width(24.dp).height(24.dp),
                )
                Spacer(GlanceModifier.width(8.dp))
                WidgetLabel("Lessonly", model, 12, bold = true, maxLines = 1)
                Spacer(GlanceModifier.width(10.dp))
                Box(
                    modifier = GlanceModifier.width(1.dp).height(34.dp)
                        .background(ColorProvider(Color(model.textColor).copy(alpha = 0.18f))),
                ) {}
                Spacer(GlanceModifier.width(10.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                WidgetLabel(
                    lesson?.title ?: "Занятий больше нет",
                    model,
                    if (compact) 14 else if (expanded) 16 else 14,
                    bold = true,
                    maxLines = 1,
                )
                lesson?.let {
                    WidgetLabel(
                        listOf(it.time, it.room)
                            .filter(String::isNotBlank).joinToString(" · "),
                        model,
                        10,
                        dim = true,
                        maxLines = 1,
                    )
                }
            }
            if (model.countdownText.isNotBlank()) {
                Spacer(GlanceModifier.width(8.dp))
                CountdownBadge(model)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
    }
}

@Composable
private fun DayAgenda(
    model: LessonWidgetRenderModel,
    compact: Boolean,
    narrow: Boolean,
    expanded: Boolean,
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model, date = "Сегодня", compact = compact)
        Spacer(GlanceModifier.height(if (compact) 4.dp else 7.dp))
        if (model.todayLessons.isEmpty()) {
            WidgetLabel(model.todayStatus.ifBlank { "Занятий нет" }, model, 12, dim = true)
        } else {
            val limit = when {
                compact -> 1
                expanded -> 6
                narrow -> 2
                else -> 3
            }
            model.todayLessons.take(limit).forEachIndexed { index, lesson ->
                val isCurrent = model.status == "Идёт урок" &&
                    lesson.title == model.title.substringBefore(" · Замена")
                AgendaLesson(model, lesson, index + 1, isCurrent, compact)
                if (!compact) Spacer(GlanceModifier.height(3.dp))
            }
            val remaining = model.todayLessons.size - limit
            if (remaining > 0) {
                WidgetLabel("Ещё $remaining урока", model, 9, dim = true)
            }
        }
    }
}

@Composable
private fun AgendaLesson(
    model: LessonWidgetRenderModel,
    lesson: WidgetUpcomingLesson,
    index: Int,
    isCurrent: Boolean,
    compact: Boolean,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth()
            .background(if (isCurrent) widgetSurfaceEmphasis else ColorProvider(Color.Transparent))
            .cornerRadius(12.dp)
            .padding(horizontal = 7.dp, vertical = if (compact) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isCurrent) {
            Box(
                modifier = GlanceModifier.width(3.dp).height(25.dp)
                    .background(ColorProvider(Color(model.accentColor)))
                    .cornerRadius(2.dp),
            ) {}
            Spacer(GlanceModifier.width(6.dp))
        }
        (lesson.number ?: index.toString()).let { number ->
            Box(
                modifier = GlanceModifier.width(23.dp).height(23.dp)
                    .background(
                        ColorProvider(
                            Color(if (isCurrent) model.accentColor else 0x6637475C),
                        ),
                    )
                    .cornerRadius(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                WidgetLabel(number, model, 10, bold = true)
            }
            Spacer(GlanceModifier.width(7.dp))
        }
        WidgetLabel(
            lesson.title,
            model,
            if (compact) 11 else 12,
            bold = isCurrent,
            dim = !isCurrent,
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(GlanceModifier.width(6.dp))
        WidgetLabel(lesson.time, model, 10, dim = !isCurrent, maxLines = 1)
        if (!compact && lesson.room.isNotBlank()) {
            Spacer(GlanceModifier.width(5.dp))
            WidgetLabel(lesson.room, model, 9, dim = true, maxLines = 1)
        }
    }
}

@Composable
private fun WeekOverview(model: LessonWidgetRenderModel, compact: Boolean, expanded: Boolean) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model, date = "Обзор", compact = compact)
        Spacer(GlanceModifier.height(if (compact) 5.dp else 9.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OverviewStat(
                model,
                icon = R.drawable.widget_cap_icon,
                value = model.todayLessons.size.toString(),
                caption = "уроков сегодня",
                compact = compact,
                expanded = expanded,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(GlanceModifier.width(8.dp))
            OverviewStat(
                model,
                icon = R.drawable.widget_calendar_icon,
                value = model.weekTotal.toString(),
                caption = "уроков на неделе",
                compact = compact,
                expanded = expanded,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }
}

@Composable
private fun OverviewStat(
    model: LessonWidgetRenderModel,
    icon: Int,
    value: String,
    caption: String,
    compact: Boolean,
    expanded: Boolean,
    modifier: GlanceModifier,
) {
    Column(
        modifier = modifier
            .background(widgetSurface)
            .cornerRadius(20.dp)
            .padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            modifier = GlanceModifier.width(if (compact) 19.dp else 22.dp)
                .height(if (compact) 19.dp else 22.dp),
        )
        WidgetLabel(
            value,
            model,
            if (expanded) 25 else if (compact) 19 else 22,
            bold = true,
            maxLines = 1,
        )
        WidgetLabel(
            caption,
            model,
            if (compact) 8 else 9,
            dim = true,
            maxLines = 2,
        )
    }
}

@Composable
private fun WeekSchedule(
    model: LessonWidgetRenderModel,
    compact: Boolean,
    narrow: Boolean,
    expanded: Boolean,
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model, date = "Неделя", compact = compact)
        Spacer(GlanceModifier.height(if (compact) 4.dp else 7.dp))
        val days = model.weekSchedule.filter { it.lessons.isNotEmpty() }
            .take(if (compact) 1 else if (expanded) 5 else if (narrow) 2 else 3)
        if (days.isEmpty()) {
            WidgetLabel("На этой неделе занятий нет", model, 11, dim = true)
        } else {
            days.forEach { day ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth()
                        .background(widgetSurface)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetLabel(day.day, model, 9, accent = true, bold = true, maxLines = 1)
                    Spacer(GlanceModifier.width(7.dp))
                    WidgetLabel(
                        day.lessons.take(if (compact) 1 else 2)
                            .joinToString(" · ") { it.title },
                        model,
                        10,
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
                Spacer(GlanceModifier.height(3.dp))
            }
        }
    }
}

@Composable
private fun Events(
    model: LessonWidgetRenderModel,
    compact: Boolean,
    narrow: Boolean,
    expanded: Boolean,
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        BrandHeader(model, date = "События", compact = compact)
        Spacer(GlanceModifier.height(if (compact) 4.dp else 7.dp))
        if (model.events.isEmpty()) {
            WidgetLabel("Ближайших событий нет", model, 12, dim = true)
        } else {
            model.events.take(if (compact) 1 else if (expanded) 4 else if (narrow) 2 else 2)
                .forEach { event ->
                Column(
                    modifier = GlanceModifier.fillMaxWidth()
                        .background(widgetSurface)
                        .cornerRadius(11.dp)
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                ) {
                    WidgetLabel(event.title, model, 11, bold = true, maxLines = 1)
                    WidgetLabel(
                        listOf(event.date, event.time, event.room)
                            .filter(String::isNotBlank).joinToString(" · "),
                        model,
                        9,
                        dim = true,
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ProgressLine(model: LessonWidgetRenderModel) {
    model.progressPercent?.let { percent ->
        LinearProgressIndicator(
            progress = percent / 100f,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp),
            color = ColorProvider(Color(model.accentColor)),
            backgroundColor = ColorProvider(Color(model.textColor).copy(alpha = 0.16f)),
        )
    }
    if (model.countdownText.isNotBlank()) {
        Spacer(GlanceModifier.height(4.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(R.drawable.widget_hourglass_icon),
                contentDescription = null,
                modifier = GlanceModifier.width(15.dp).height(15.dp),
            )
            Spacer(GlanceModifier.width(5.dp))
            WidgetLabel(model.countdownCaption, model, 9, dim = true, maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            WidgetLabel(model.countdownText, model, 11, accent = true, bold = true)
        }
    }
}

@Composable
private fun ProgressFooter(model: LessonWidgetRenderModel) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        model.progressPercent?.let { percent ->
            LinearProgressIndicator(
                progress = percent / 100f,
                modifier = GlanceModifier.defaultWeight().height(6.dp),
                color = ColorProvider(Color(model.accentColor)),
                backgroundColor = ColorProvider(Color(model.textColor).copy(alpha = 0.16f)),
            )
        }
        if (model.countdownText.isNotBlank()) {
            if (model.progressPercent != null) Spacer(GlanceModifier.width(12.dp))
            Image(
                provider = ImageProvider(R.drawable.widget_hourglass_icon),
                contentDescription = null,
                modifier = GlanceModifier.width(17.dp).height(17.dp),
            )
            Spacer(GlanceModifier.width(5.dp))
            WidgetLabel(model.countdownText, model, 12, accent = false, bold = false)
        }
    }
}

@Composable
private fun ProgressRing(model: LessonWidgetRenderModel, percent: Int) {
    Box(
        modifier = GlanceModifier.width(78.dp).height(78.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(progressRingBitmap(percent, model.accentColor)),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            WidgetLabel("$percent%", model, 18, bold = true)
        }
    }
}

@Composable
private fun CountdownBadge(model: LessonWidgetRenderModel) {
    Row(
        modifier = GlanceModifier.background(widgetSurfaceEmphasis)
            .cornerRadius(24.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_hourglass_icon),
            contentDescription = null,
            modifier = GlanceModifier.width(15.dp).height(15.dp),
        )
        Spacer(GlanceModifier.width(5.dp))
        WidgetLabel(model.countdownText, model, 11, bold = true, maxLines = 1)
    }
}

@Composable
private fun NextLessonHint(model: LessonWidgetRenderModel) {
    if (model.showLater && model.next != null) {
        Spacer(GlanceModifier.height(5.dp))
        WidgetLabel(
            "Далее · ${model.next.title} · ${model.next.time}",
            model,
            9,
            dim = true,
            maxLines = 1,
        )
    }
}

@Composable
private fun AccentMarker(model: LessonWidgetRenderModel, height: Int) {
    Box(
        modifier = GlanceModifier.width(4.dp).height(height.dp)
            .background(ColorProvider(Color(model.accentColor)))
            .cornerRadius(3.dp),
    ) {}
}

@Composable
private fun WidgetLabel(
    text: String,
    model: LessonWidgetRenderModel,
    size: Int,
    accent: Boolean = false,
    dim: Boolean = false,
    bold: Boolean = false,
    maxLines: Int = 2,
    modifier: GlanceModifier = GlanceModifier,
) {
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        style = TextStyle(
            color = ColorProvider(
                when {
                    accent -> Color(model.accentColor)
                    dim -> Color(model.dimTextColor)
                    else -> Color(model.textColor)
                },
            ),
            fontSize = (size * model.textScale).sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
    )
}

private fun details(model: LessonWidgetRenderModel): String =
    listOf(model.room, model.time).filter(String::isNotBlank).joinToString(" · ")

private val progressRings = ConcurrentHashMap<Long, Bitmap>()

private fun progressRingBitmap(percent: Int, accentColor: Int): Bitmap {
    val key = (percent.coerceIn(0, 100).toLong() shl 32) or (accentColor.toLong() and 0xFFFFFFFFL)
    return progressRings.getOrPut(key) {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bounds = RectF(7f, 7f, size - 7f, size - 7f)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF344153.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 9f
        }
        val progress = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(bounds, -90f, 360f, false, track)
        canvas.drawArc(bounds, -90f, percent.coerceIn(0, 100) * 3.6f, false, progress)
        bitmap
    }
}
