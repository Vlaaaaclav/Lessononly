package ru.lessonwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.ContentScale
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.roundToInt

class LessonGlanceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val snapshot = withContext(Dispatchers.IO) {
            loadWidgetSnapshot(context, appWidgetId)
        }
        provideContent {
            LessonWidgetContent(context, snapshot)
        }
    }

    private data class WeekDay(
        val label: String,
        val date: String,
        val count: Int,
        val isToday: Boolean,
    )

    private data class Snapshot(
        val appWidgetId: Int,
        val classId: String,
        val selectedClassId: String,
        val className: String,
        val background: ImageProvider,
        val backgroundScale: ContentScale,
        val backgroundAlpha: Float,
        val date: LocalDate,
        val dateLabel: String,
        val longDateLabel: String,
        val heading: String,
        val title: String,
        val time: String,
        val status: String,
        val statusColor: Int,
        val todayStatus: String,
        val nextCaption: String,
        val nextDescription: String,
        val upcoming: List<Pair<String, String>>,
        val countdownLabel: String,
        val countdownBase: Long,
        val showCountdown: Boolean,
        val progress: Int?,
        val progressCaption: String,
        val lessonCountToday: Int,
        val weekDays: List<WeekDay>,
        val accent: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val progressTrack: Int,
        val textScale: Float,
        val showLater: Boolean,
        val showTodayStatus: Boolean,
        val mainDate: LocalDate,
    )

    private data class DatedLesson(val date: LocalDate, val lesson: Lesson)

    private fun loadWidgetSnapshot(context: Context, appWidgetId: Int): Snapshot {
        val now = LocalDateTime.now()
        val classId = Store.widgetClassId(context, appWidgetId)
        val schoolClass = Store.schoolClasses(context).first { it.id == classId }
        val planner = Store.planner(context, classId)
        val state = planner.compute(now)
        val style = Store.widgetStyle(context)
        val background = Store.widgetBackground(context, appWidgetId)
        val primary = state.primary
        val lessonDate = primaryDate(planner, primary, state, now)
        val primaryHeading = when {
            state.isLunchBreak -> context.getString(R.string.widget_lunch_heading)
            state.isBreak -> context.getString(R.string.widget_break_heading)
            state.primaryIsNoLesson -> context.getString(R.string.widget_no_lesson_heading)
            state.primaryIsCurrent -> context.getString(R.string.widget_now_heading)
            primary != null -> context.getString(R.string.widget_next_lesson_heading)
            else -> context.getString(R.string.widget_today_heading)
        }
        val primaryTitle = when {
            state.isLunchBreak -> context.getString(R.string.widget_lunch_title)
            state.isBreak -> context.getString(R.string.widget_break_title)
            state.primaryIsNoLesson -> context.getString(R.string.widget_no_lesson_heading)
            else -> primary?.displayName ?: state.todayReasonText
                ?: context.getString(R.string.widget_no_lessons)
        } + if (!state.isBreak && primary?.status == LessonStatus.REPLACED) " · Замена" else ""
        val primaryTime = when {
            state.isBreak -> "До ${state.phaseEnd?.let { formatTime(it.toLocalTime()) }.orEmpty()}"
            primary != null -> primary.timeRange
            else -> ""
        }
        val room = if (state.isBreak || state.primaryIsNoLesson) {
            ""
        } else {
            primary?.room?.takeIf(String::isNotBlank)?.let { " · Каб. $it" }.orEmpty()
        }
        val nextEntry = if (state.isBreak && primary != null && lessonDate != null) {
            DatedLesson(lessonDate, primary)
        } else {
            nextLessonAfter(planner, primary, lessonDate)
        }
        val nextDescription = nextEntry?.let {
            describeLesson(context, it, lessonDate ?: now.toLocalDate())
        } ?: context.getString(R.string.widget_no_lessons)
        val nextCaption = if (
            state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak
        ) {
            context.getString(R.string.widget_next_lesson_caption)
        } else {
            context.getString(R.string.widget_after_lesson_caption)
        }
        val showCountdown = primary != null &&
            !(style.hideCountdownWhenNotToday && lessonDate != now.toLocalDate())
        val target = widgetCountdownTarget(planner, state, now)
        val remainingMillis = Duration.between(now, target).toMillis().coerceAtLeast(0)
        val countdownCaption = when {
            state.isBreak -> context.getString(R.string.widget_remaining_break)
            state.primaryIsNoLesson -> context.getString(R.string.widget_remaining_free_time)
            state.primaryIsCurrent -> context.getString(R.string.widget_remaining_lesson)
            primary != null -> context.getString(R.string.widget_remaining_next_lesson)
            else -> ""
        }
        val progress = progressPercent(state, primary, now)
        val status = when {
            state.isBreak -> context.getString(R.string.widget_status_break)
            state.primaryIsNoLesson -> context.getString(R.string.widget_status_free_time)
            state.primaryIsCurrent -> context.getString(R.string.widget_status_in_lesson)
            primary != null -> context.getString(R.string.widget_status_next_lesson)
            else -> context.getString(R.string.widget_status_no_lessons)
        }
        val hasTodayDailyChange = SchoolCalendar.isSchoolDay(now.toLocalDate()) &&
            Store.dailySchedules(context, classId).any { it.date == now.toLocalDate() }
        val todayStatus = listOfNotNull(
            state.todayReasonText.takeIf { primary != null },
            "Разовое расписание сегодня".takeIf { hasTodayDailyChange },
        ).joinToString(" · ")
        val lessonCountToday = planner.lessonsOn(now.toLocalDate()).count {
            !it.isEvent && it.status != LessonStatus.CANCELLED
        }
        val upcoming = if (style.showLater && primary != null && lessonDate != null) {
            generateSequence(nextEntry) { previous ->
                nextLessonAfter(planner, previous.lesson, previous.date)
            }.take(style.laterCount.coerceIn(1, 2)).map { entry ->
                val number = entry.lesson.lessonNumber?.toString() ?: "•"
                number to describeLesson(context, entry, lessonDate)
            }.toList()
        } else {
            emptyList()
        }
        val weekStart = now.toLocalDate().minusDays((now.dayOfWeek.value - 1).toLong())
        val weekDays = (0L..6L).map { offset ->
            val date = weekStart.plusDays(offset)
            val russian = Locale.forLanguageTag("ru")
            WeekDay(
                label = date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, russian)
                    .removeSuffix(".")
                    .replaceFirstChar { it.titlecase(russian) },
                date = "${date.dayOfMonth}.${date.monthValue.toString().padStart(2, '0')}",
                count = planner.lessonsOn(date).count {
                    !it.isEvent && it.status != LessonStatus.CANCELLED
                },
                isToday = date == now.toLocalDate(),
            )
        }
        val paletteBackground = style.backgroundStart to style.backgroundEnd
        val defaultBackground = when (paletteBackground) {
            0xFF523A8C.toInt() to 0xFF241846.toInt() -> R.drawable.widget_bg_amethyst
            0xFF26735E.toInt() to 0xFF123D3D.toInt() -> R.drawable.widget_bg_forest
            0xFFAD5A3A.toInt() to 0xFF572E4A.toInt() -> R.drawable.widget_bg_sunset
            else -> R.drawable.widget_bg
        }
        val (backgroundProvider, backgroundScale) = widgetBackgroundProvider(
            context,
            background,
            defaultBackground,
            appWidgetId,
        )

        return Snapshot(
            appWidgetId = appWidgetId,
            classId = classId,
            selectedClassId = Store.selectedClassId(context),
            className = schoolClass.name,
            background = backgroundProvider,
            backgroundScale = backgroundScale,
            backgroundAlpha = background.alpha / 255f,
            date = now.toLocalDate(),
            dateLabel = formatWidgetDate(lessonDate ?: now.toLocalDate()),
            longDateLabel = formatLongWidgetDate(now.toLocalDate()),
            heading = primaryHeading,
            title = primaryTitle,
            time = "$primaryTime$room",
            status = status,
            statusColor = if (state.primaryIsCurrent && !state.primaryIsNoLesson) {
                context.getColor(R.color.widget_success)
            } else {
                context.getColor(R.color.widget_accent)
            },
            todayStatus = todayStatus,
            nextCaption = nextCaption,
            nextDescription = nextDescription,
            upcoming = upcoming,
            countdownLabel = countdownCaption,
            countdownBase = SystemClock.elapsedRealtime() + remainingMillis,
            showCountdown = showCountdown,
            progress = progress,
            progressCaption = when {
                state.isBreak -> context.getString(R.string.widget_status_break)
                state.primaryIsNoLesson -> context.getString(R.string.widget_status_free_time)
                else -> context.getString(R.string.widget_progress_in_lesson)
            },
            lessonCountToday = lessonCountToday,
            weekDays = weekDays,
            accent = context.getColor(R.color.widget_accent),
            primaryText = style.textColor(),
            secondaryText = style.dimTextColor(),
            progressTrack = context.getColor(R.color.widget_progress_track),
            textScale = style.textScale,
            showLater = style.showLater,
            showTodayStatus = todayStatus.isNotEmpty(),
            mainDate = lessonDate ?: now.toLocalDate(),
        )
    }

    @Composable
    private fun LessonWidgetContent(context: Context, snapshot: Snapshot) {
        val size = LocalSize.current
        val widthDp = size.width.value
        val heightDp = size.height.value
        val isSmall = widthDp < 250 && heightDp >= 145
        val isCompact = !isSmall && (widthDp < 250 || heightDp < 135)
        val isLarge = !isSmall && !isCompact && widthDp >= 360 && heightDp >= 165
        val mainIntent = widgetIntent(context, snapshot.classId, snapshot.mainDate)
        val todayIntent = widgetIntent(context, snapshot.selectedClassId, snapshot.date)
        val modifier = GlanceModifier.fillMaxSize()
            .background(
                snapshot.background,
                alpha = snapshot.backgroundAlpha,
                contentScale = snapshot.backgroundScale,
            )
            .cornerRadius(24.dp)
            .clickable(actionStartActivity(if (isSmall) todayIntent else mainIntent))

        Box(modifier = modifier) {
            Image(
                provider = ImageProvider(R.drawable.widget_outline),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            when {
                isSmall -> SmallWidget(context, snapshot, widthDp, heightDp)
                isCompact -> CompactWidget(context, snapshot, widthDp, heightDp)
                isLarge -> LargeWidget(context, snapshot, widthDp, heightDp)
                else -> MediumWidget(context, snapshot, widthDp, heightDp)
            }
        }
    }

    @Composable
    private fun LargeWidget(context: Context, data: Snapshot, width: Float, height: Float) {
        val scale = textScale(data, width, height)
        Column(GlanceModifier.fillMaxSize().padding(horizontal = widgetHorizontalPadding(width), vertical = if (height < 180) 4.dp else 8.dp)) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetText(
                    "Lessonly · ${data.className}",
                    data.primaryText,
                    15f * scale,
                    FontWeight.Bold,
                    modifier = GlanceModifier.defaultWeight(),
                )
                WidgetText(data.dateLabel, data.secondaryText, 12f * scale, maxLines = 1)
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(GlanceModifier.defaultWeight()) {
                    WidgetText(data.heading, data.accent, 13f * scale, FontWeight.Bold)
                    WidgetText(data.title, data.primaryText, 20f * scale, FontWeight.Bold, maxLines = 1)
                    WidgetText(data.time, data.secondaryText, 14f * scale, maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    Row(
                        modifier = GlanceModifier.background(ColorProvider(Color(0x24FFFFFF)))
                            .cornerRadius(14.dp)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WidgetText("●", data.statusColor, 10f * scale, FontWeight.Bold)
                        Spacer(GlanceModifier.width(5.dp))
                        WidgetText(data.status, data.statusColor, 11f * scale, FontWeight.Bold, maxLines = 1)
                    }
                    if (data.showTodayStatus && height >= 190) {
                        WidgetText(data.todayStatus, data.accent, 10f * scale, FontWeight.Bold, maxLines = 1)
                    }
                }
                if (data.progress != null) {
                    Spacer(GlanceModifier.width(7.dp))
                    Column(
                        modifier = GlanceModifier.width(74.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            provider = ImageProvider(
                                progressRingBitmap(
                                    data.progress,
                                    data.accent,
                                    data.primaryText,
                                    data.progressTrack,
                                ),
                            ),
                            contentDescription = null,
                            modifier = GlanceModifier.size(68.dp),
                        )
                        WidgetText(data.progressCaption, data.secondaryText, 9f * scale, maxLines = 1)
                    }
                    Spacer(GlanceModifier.width(7.dp))
                }
                if (data.upcoming.isNotEmpty()) {
                    Spacer(
                        GlanceModifier.width(1.dp).height(56.dp)
                            .background(ColorProvider(Color(data.progressTrack))),
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Column(GlanceModifier.width(if (width >= 420) 126.dp else 105.dp)) {
                        WidgetText(
                            context.getString(R.string.widget_upcoming_heading),
                            data.accent,
                            12f * scale,
                            FontWeight.Bold,
                            maxLines = 1,
                        )
                        data.upcoming.forEach { (number, description) ->
                            Row(
                                modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WidgetText(
                                    number,
                                    data.primaryText,
                                    10f * scale,
                                    FontWeight.Bold,
                                    modifier = GlanceModifier.width(20.dp)
                                        .background(ColorProvider(Color(0x24FFFFFF)))
                                        .cornerRadius(20.dp)
                                        .padding(vertical = 3.dp),
                                    align = TextAlign.Center,
                                )
                                Spacer(GlanceModifier.width(5.dp))
                                WidgetText(
                                    description,
                                    data.primaryText,
                                    10f * scale,
                                    FontWeight.Bold,
                                    modifier = GlanceModifier.defaultWeight(),
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
            if (data.showCountdown) {
                Spacer(GlanceModifier.height(4.dp))
                Countdown(context, data, scale)
            }
            if (height >= 230) {
                Spacer(GlanceModifier.height(5.dp))
                WeekSummary(context, data, scale)
            }
        }
    }

    @Composable
    private fun MediumWidget(context: Context, data: Snapshot, width: Float, height: Float) {
        val scale = textScale(data, width, height)
        Column(GlanceModifier.fillMaxSize().padding(horizontal = widgetHorizontalPadding(width), vertical = 5.dp)) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetText("Lessonly · ${data.className}", data.primaryText, 12f * scale, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                WidgetText(data.dateLabel, data.secondaryText, 10f * scale, maxLines = 1)
            }
            Spacer(GlanceModifier.height(3.dp))
            WidgetText(data.heading, data.accent, 11f * scale, FontWeight.Bold, maxLines = 1)
            WidgetText(data.title, data.primaryText, 17f * scale, FontWeight.Bold, maxLines = 1)
            WidgetText(data.time, data.secondaryText, 12f * scale, maxLines = 1)
            if (data.showLater && height >= 125) {
                WidgetText(
                    "${data.nextCaption}: ${data.nextDescription}",
                    data.accent,
                    11f * scale,
                    FontWeight.Bold,
                    maxLines = 1,
                )
            }
            if (data.showTodayStatus && height >= 155) {
                WidgetText(data.todayStatus, data.accent, 9f * scale, FontWeight.Bold, maxLines = 1)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (data.showCountdown) Countdown(context, data, scale)
            if (data.progress != null) {
                Spacer(GlanceModifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = data.progress / 100f,
                        modifier = GlanceModifier.defaultWeight().height(4.dp),
                        color = ColorProvider(Color(data.accent)),
                        backgroundColor = ColorProvider(Color(data.progressTrack)),
                    )
                    Spacer(GlanceModifier.width(5.dp))
                    WidgetText("${data.progress}%", data.accent, 9f * scale, FontWeight.Bold)
                }
            }
        }
    }

    @Composable
    private fun CompactWidget(context: Context, data: Snapshot, width: Float, height: Float) {
        val scale = textScale(data, width, height)
        Column(GlanceModifier.fillMaxSize().padding(horizontal = widgetHorizontalPadding(width), vertical = 5.dp)) {
            WidgetText(
                "${data.className} · ${data.heading}",
                data.accent,
                10f * scale,
                FontWeight.Bold,
                maxLines = 1,
            )
            WidgetText(data.title, data.primaryText, 13f * scale, FontWeight.Bold, maxLines = 1)
            if (data.time.isNotBlank()) {
                WidgetText(data.time, data.secondaryText, 10f * scale, maxLines = 1)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (data.showLater && height >= 95) {
                WidgetText(
                    "${data.nextCaption}: ${data.nextDescription}",
                    data.secondaryText,
                    9f * scale,
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(2.dp))
            }
            if (data.showCountdown) Countdown(context, data, scale)
        }
    }

    @Composable
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun SmallWidget(context: Context, data: Snapshot, width: Float, height: Float) {
        val scale = textScale(data, width, height)
        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(ColorProvider(Color(0x18000000)))
                .cornerRadius(14.dp)
                .padding(horizontal = 11.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_settings),
                    contentDescription = context.getString(R.string.widget_settings),
                    modifier = GlanceModifier.size(18.dp).clickable(
                        actionStartActivity(
                            Intent(context, WidgetConfigActivity::class.java)
                                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, data.appWidgetId),
                        ),
                    ),
                )
            }
            AndroidRemoteViews(
                remoteViews = RemoteViews(context.packageName, R.layout.widget_clock_remote).apply {
                    setTextColor(R.id.widget_remote_clock, data.primaryText)
                    setTextViewTextSize(
                        R.id.widget_remote_clock,
                        TypedValue.COMPLEX_UNIT_SP,
                        42f * scale,
                    )
                },
                modifier = GlanceModifier.fillMaxWidth(),
            )
            WidgetText(data.longDateLabel, data.secondaryText, 11f * scale, maxLines = 1)
            WidgetText(
                "${data.className} · ${context.resources.getQuantityString(R.plurals.widget_lessons_today, data.lessonCountToday, data.lessonCountToday)}",
                data.secondaryText,
                10f * scale,
                maxLines = 1,
            )
            if (data.showCountdown) {
                Spacer(GlanceModifier.height(3.dp))
                Countdown(context, data, scale)
            }
            if (data.progress != null) {
                Spacer(GlanceModifier.height(2.dp))
                LinearProgressIndicator(
                    progress = data.progress / 100f,
                    modifier = GlanceModifier.fillMaxWidth().height(4.dp),
                    color = ColorProvider(Color(data.accent)),
                    backgroundColor = ColorProvider(Color(data.progressTrack)),
                )
            }
        }
    }

    @Composable
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun Countdown(context: Context, data: Snapshot, scale: Float) {
        val remoteViews = RemoteViews(context.packageName, R.layout.widget_countdown_remote).apply {
            setTextViewText(R.id.widget_remote_timer_label, data.countdownLabel)
            setTextColor(R.id.widget_remote_timer_label, data.accent)
            setTextColor(R.id.widget_remote_countdown, data.accent)
            setTextViewTextSize(
                R.id.widget_remote_timer_label,
                TypedValue.COMPLEX_UNIT_SP,
                10f * scale,
            )
            setTextViewTextSize(
                R.id.widget_remote_countdown,
                TypedValue.COMPLEX_UNIT_SP,
                17f * scale,
            )
            setChronometerCountDown(R.id.widget_remote_countdown, true)
            setChronometer(R.id.widget_remote_countdown, data.countdownBase, null, true)
        }
        AndroidRemoteViews(
            remoteViews = remoteViews,
            modifier = GlanceModifier.fillMaxWidth(),
        )
    }

    @Composable
    private fun WeekSummary(context: Context, data: Snapshot, scale: Float) {
        val maxCount = data.weekDays.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
        Column(
            modifier = GlanceModifier.fillMaxWidth()
                .background(ColorProvider(Color(0x18000000)))
                .cornerRadius(10.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetText(
                    context.getString(R.string.widget_week_heading),
                    data.primaryText,
                    9f * scale,
                    FontWeight.Bold,
                    modifier = GlanceModifier.defaultWeight(),
                )
                val weekTotal = data.weekDays.sumOf { it.count }
                WidgetText(
                    context.resources.getQuantityString(
                        R.plurals.widget_week_total_lessons,
                        weekTotal,
                        weekTotal,
                    ),
                    data.secondaryText,
                    8f * scale,
                    maxLines = 1,
                )
            }
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                data.weekDays.forEach { day ->
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        WidgetText(day.label, if (day.isToday) data.accent else data.secondaryText, 8f * scale, FontWeight.Bold)
                        Spacer(GlanceModifier.height(2.dp))
                        LinearProgressIndicator(
                            progress = day.count / maxCount.toFloat(),
                            modifier = GlanceModifier.fillMaxWidth().height(3.dp),
                            color = ColorProvider(Color(data.accent)),
                            backgroundColor = ColorProvider(Color(data.progressTrack)),
                        )
                        WidgetText(
                            "${day.date}\n${
                                if (day.count == 0) "—" else context.resources.getQuantityString(
                                    R.plurals.widget_week_day_lessons,
                                    day.count,
                                    day.count,
                                )
                            }",
                            if (day.isToday) data.accent else data.secondaryText,
                            7f * scale,
                            maxLines = 2,
                            align = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }


    private fun widgetIntent(context: Context, classId: String, date: LocalDate): Intent =
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SECTION, MainSection.SCHEDULE.ordinal)
            .putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DESTINATION_DAY_SCHEDULE)
            .putExtra(MainActivity.EXTRA_DATE, date.toString())
            .putExtra(MainActivity.EXTRA_CLASS_ID, classId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun widgetBackgroundProvider(
        context: Context,
        background: WidgetBackground,
        defaultBackground: Int,
        appWidgetId: Int,
    ): Pair<ImageProvider, ContentScale> = when (background.type) {
        WidgetBackgroundType.DEFAULT -> ImageProvider(defaultBackground) to ContentScale.Crop
        WidgetBackgroundType.SOLID ->
            ImageProvider(solidBitmap(background.colorStart)) to ContentScale.FillBounds
        WidgetBackgroundType.GRADIENT ->
            ImageProvider(
                gradientBitmap(background.colorStart, background.colorEnd, background.direction),
            ) to ContentScale.FillBounds
        WidgetBackgroundType.TRANSPARENT -> ImageProvider(solidBitmap(0x00000000)) to ContentScale.FillBounds
        WidgetBackgroundType.IMAGE -> {
            val file = background.imageFileName?.let {
                File(context.filesDir, "widget-backgrounds/$it")
            }
            val bitmap = file?.takeIf(File::isFile)?.let { decodeWidgetImage(it.absolutePath) }
            if (bitmap == null) {
                Log.w(
                    "WidgetBackground",
                    "Selected widget background image is unavailable for appWidgetId=$appWidgetId.",
                )
                ImageProvider(R.drawable.widget_bg) to ContentScale.Crop
            } else {
                ImageProvider(bitmap) to ContentScale.Crop
            }
        }
    }

    private fun solidBitmap(color: Int): Bitmap =
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { setPixel(0, 0, color) }

    private fun gradientBitmap(
        startColor: Int,
        endColor: Int,
        direction: GradientDirection,
    ): Bitmap {
        val size = 64
        val (x0, y0, x1, y1) = when (direction) {
            GradientDirection.HORIZONTAL -> listOf(0f, 0f, size.toFloat(), 0f)
            GradientDirection.VERTICAL -> listOf(0f, 0f, 0f, size.toFloat())
            GradientDirection.DIAGONAL -> listOf(0f, 0f, size.toFloat(), size.toFloat())
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                x0,
                y0,
                x1,
                y1,
                startColor,
                endColor,
                Shader.TileMode.CLAMP,
            )
        }
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        }
    }

    private fun decodeWidgetImage(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val largestDimension = maxOf(bounds.outWidth, bounds.outHeight)
        val sampleSize = Integer.highestOneBit((largestDimension / 1024).coerceAtLeast(1))
        return BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        )
    }

    private fun progressPercent(
        state: ScheduleState,
        primary: Lesson?,
        now: LocalDateTime,
    ): Int? {
        val start: LocalDateTime
        val end: LocalDateTime
        when {
            state.primaryIsCurrent && primary != null -> {
                start = now.toLocalDate().atTime(primary.start)
                end = now.toLocalDate().atTime(primary.end)
            }
            state.isBreak -> {
                end = state.phaseEnd ?: return null
                val duration = state.phaseDurationMinutes
                start = if (duration != null) {
                    end.minusMinutes(duration)
                } else {
                    val breakStart = when (now.dayOfWeek) {
                        java.time.DayOfWeek.MONDAY -> java.time.LocalTime.of(11, 40)
                        java.time.DayOfWeek.THURSDAY -> java.time.LocalTime.of(10, 25)
                        else -> return null
                    }
                    now.toLocalDate().atTime(breakStart)
                }
            }
            else -> return null
        }
        val durationMillis = Duration.between(start, end).toMillis()
        if (durationMillis <= 0) return null
        val elapsedMillis = Duration.between(start, now).toMillis().coerceIn(0, durationMillis)
        return (elapsedMillis * 100f / durationMillis).roundToInt().coerceIn(0, 100)
    }

    private fun progressRingBitmap(
        percent: Int,
        accentColor: Int,
        textColor: Int,
        trackColor: Int,
    ): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 16f
            strokeCap = Paint.Cap.ROUND
        }
        val bounds = RectF(18f, 18f, size - 18f, size - 18f)
        ring.color = trackColor
        canvas.drawArc(bounds, 0f, 360f, false, ring)
        ring.color = accentColor
        canvas.drawArc(bounds, -90f, percent * 3.6f, false, ring)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textAlign = Paint.Align.CENTER
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val baseline = size / 2f - (text.ascent() + text.descent()) / 2f
        canvas.drawText("$percent%", size / 2f, baseline, text)
        return bitmap
    }

    private fun primaryDate(
        planner: Planner,
        primary: Lesson?,
        state: ScheduleState,
        now: LocalDateTime,
    ): LocalDate? {
        if (primary == null) return null
        if (state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak) return now.toLocalDate()
        return (0L..7L)
            .map { now.toLocalDate().plusDays(it) }
            .firstNotNullOfOrNull { date ->
                planner.lessonsOn(date)
                    .firstOrNull { it == primary && (date != now.toLocalDate() || date.atTime(it.start).isAfter(now)) }
                    ?.let { date }
            }
    }

    private fun nextLessonAfter(
        planner: Planner,
        primary: Lesson?,
        primaryDate: LocalDate?,
    ): DatedLesson? {
        val startDate = primaryDate ?: return null
        val current = primary ?: return null
        val sameDay = planner.lessonsOn(startDate)
        val primaryIndex = sameDay.indexOf(current)
        val nextSameDay = if (primaryIndex >= 0) {
            sameDay.drop(primaryIndex + 1).firstOrNull { it.status != LessonStatus.CANCELLED }
        } else {
            sameDay.firstOrNull {
                it.status != LessonStatus.CANCELLED && !it.start.isBefore(current.end)
            }
        }
        if (nextSameDay != null) return DatedLesson(startDate, nextSameDay)
        for (offset in 1L..7L) {
            val date = startDate.plusDays(offset)
            planner.lessonsOn(date).firstOrNull { it.status != LessonStatus.CANCELLED }
                ?.let { return DatedLesson(date, it) }
        }
        return null
    }

    private fun describeLesson(
        context: Context,
        entry: DatedLesson,
        referenceDate: LocalDate,
    ): String {
        val datePrefix = if (entry.date == referenceDate) "" else "${formatWidgetDate(entry.date)} · "
        val room = entry.lesson.room?.takeIf(String::isNotBlank)?.let { " · Каб. $it" }.orEmpty()
        val status = when (entry.lesson.status) {
            LessonStatus.SCHEDULED -> ""
            LessonStatus.REPLACED -> " · Замена"
            LessonStatus.CANCELLED -> " · Отменён"
        }
        val title = if (
            entry.lesson.isNumberedLesson && entry.lesson.lessonNumber != null &&
            entry.lesson.subject.isNotBlank() && entry.lesson.subject.trim() != "Урок ${entry.lesson.lessonNumber}"
        ) {
            context.getString(
                R.string.widget_numbered_lesson_title,
                entry.lesson.lessonNumber,
                entry.lesson.displayName,
            )
        } else {
            entry.lesson.displayName
        }
        return "$datePrefix$title · ${entry.lesson.timeRange}$room$status"
    }

    private fun formatWidgetDate(date: LocalDate): String {
        val russian = Locale.forLanguageTag("ru")
        val weekday = date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, russian)
            .removeSuffix(".")
            .replaceFirstChar { it.titlecase(russian) }
        val month = date.month.getDisplayName(JavaTextStyle.SHORT, russian)
        return "$weekday, ${date.dayOfMonth} $month"
    }

    private fun formatLongWidgetDate(date: LocalDate): String =
        DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))
            .format(date)
            .replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }

    private fun textScale(data: Snapshot, width: Float, height: Float): Float {
        val sizeScale = when {
            width < 280 || height < 120 -> 0.82f
            width < 340 || height < 155 -> 0.9f
            width >= 420 && height >= 190 -> 1.05f
            else -> 1f
        }
        return data.textScale * sizeScale
    }

    private fun widgetHorizontalPadding(width: Float) = if (width < 300) 9.dp else 14.dp
}

@Composable
private fun WidgetText(
    text: String,
    color: Int,
    sizeSp: Float,
    weight: FontWeight? = null,
    modifier: GlanceModifier = GlanceModifier,
    maxLines: Int = 1,
    align: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = ColorProvider(Color(color)),
            fontSize = sizeSp.sp,
            fontWeight = weight,
            textAlign = align,
        ),
        maxLines = maxLines,
    )
}
