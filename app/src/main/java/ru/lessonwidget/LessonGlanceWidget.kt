package ru.lessonwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class WidgetUpcomingLesson(
    val title: String,
    val time: String,
    val room: String,
    val date: String,
    val number: String?,
)

internal data class WidgetDaySchedule(
    val day: String,
    val lessons: List<WidgetUpcomingLesson>,
)

internal data class LessonWidgetRenderModel(
    val appWidgetId: Int,
    val type: WidgetType,
    val classId: String,
    val className: String,
    val heading: String,
    val title: String,
    val time: String,
    val room: String,
    val day: String,
    val selectedDate: String,
    val status: String,
    val nextLesson: WidgetUpcomingLesson?,
    val next: WidgetUpcomingLesson?,
    val later: List<WidgetUpcomingLesson>,
    val todayLessons: List<WidgetUpcomingLesson>,
    val weekSchedule: List<WidgetDaySchedule>,
    val events: List<WidgetUpcomingLesson>,
    val countdownCaption: String,
    val countdownText: String,
    val progressPercent: Int?,
    val weekDays: List<String>,
    val weekTotal: Int,
    val todayStatus: String,
    val background: Bitmap,
    val accentColor: Int,
    val textColor: Int,
    val dimTextColor: Int,
    val showLater: Boolean,
    val laterCount: Int,
    val textScale: Float,
)

internal object WidgetDataRepository {
    fun load(
        context: Context,
        appWidgetId: Int,
        type: WidgetType,
    ): LessonWidgetRenderModel = loadForClass(
        context,
        appWidgetId,
        type,
        Store.widgetClassId(context, appWidgetId),
        preview = false,
    )

    fun preview(
        context: Context,
        type: WidgetType,
        classId: String = Store.selectedClassId(context),
        background: WidgetBackground? = null,
    ): LessonWidgetRenderModel =
        loadForClass(
            context,
            AppWidgetManager.INVALID_APPWIDGET_ID,
            type,
            classId,
            preview = true,
            backgroundOverride = background,
        )

    private fun loadForClass(
        context: Context,
        appWidgetId: Int,
        type: WidgetType,
        classId: String,
        preview: Boolean,
        backgroundOverride: WidgetBackground? = null,
    ): LessonWidgetRenderModel {
        val now = LocalDateTime.now()
        val schoolClass = Store.schoolClasses(context).firstOrNull { it.id == classId }
            ?: throw IllegalStateException("Класс для виджета не найден.")
        val planner = Store.planner(context, classId)
        val state = planner.compute(now)
        val primary = state.primary
        val lessonDate = primaryDate(planner, primary, state, now)
        val next = if (state.isBreak && primary != null && lessonDate != null) {
            DatedLesson(lessonDate, primary)
        } else {
            nextLessonAfter(planner, primary, lessonDate)
        }
        val nextLesson = when {
            state.isBreak && primary != null && lessonDate != null ->
                DatedLesson(lessonDate, primary)
            state.primaryIsCurrent ->
                nextLessonAfter(planner, primary, lessonDate)
            primary != null && lessonDate != null ->
                DatedLesson(lessonDate, primary)
            else -> null
        }
        val later = next?.let { nextLessonAfter(planner, it.lesson, it.date) }
        val heading = when {
            state.isLunchBreak -> "Обеденная перемена"
            state.isBreak -> "Перемена"
            state.primaryIsNoLesson -> "Свободное время"
            state.primaryIsCurrent -> "Сейчас"
            primary != null -> "Следующий урок"
            else -> "Сегодня"
        }
        val title = when {
            state.isLunchBreak -> "Столовая"
            state.isBreak -> "Перемена"
            state.primaryIsNoLesson -> "Урока нет"
            else -> primary?.displayName ?: state.todayReasonText ?: "Занятий нет"
        }
        val time = when {
            state.isBreak -> state.phaseEnd?.let { "До ${formatTime(it.toLocalTime())}" }.orEmpty()
            else -> primary?.timeRange.orEmpty()
        }
        val room = if (state.isBreak || state.primaryIsNoLesson) {
            ""
        } else {
            primary?.room?.takeIf(String::isNotBlank)?.let { "Каб. $it" }.orEmpty()
        }
        val countdownTarget = if (type == WidgetType.NEXT_LESSON) {
            nextLesson?.date?.let { date -> nextLesson.lesson.let { date.atTime(it.start) } }
        } else {
            state.phaseEnd ?: primary?.let { lesson -> lessonDate?.atTime(lesson.start) }
        }
        val remainingMinutes = countdownTarget?.let {
            val seconds = Duration.between(now, it).seconds.coerceAtLeast(0)
            (seconds + 59) / 60
        }
        val countdownCaption = if (type == WidgetType.NEXT_LESSON) {
            "До начала урока"
        } else {
            when {
                state.isBreak -> "До конца перемены"
                state.primaryIsNoLesson -> "До конца свободного времени"
                state.primaryIsCurrent -> "До конца урока"
                primary != null -> "До начала урока"
                else -> ""
            }
        }
        val progress = progressPercent(state, primary, now)
        val dateLabel = formatWidgetDate(lessonDate ?: now.toLocalDate())
        val weekStart = now.toLocalDate().minusDays((now.dayOfWeek.value - 1).toLong())
        val weekCounts = (0L..4L).map { offset ->
            planner.lessonsOn(weekStart.plusDays(offset)).count {
                !it.isEvent && it.status != LessonStatus.CANCELLED
            }
        }
        val weekDays = weekCounts.mapIndexed { index, count ->
            val date = weekStart.plusDays(index.toLong())
            val weekday = date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, RU_LOCALE)
                .removeSuffix(".")
                .replaceFirstChar { it.titlecase(RU_LOCALE) }
            "$weekday\n${date.dayOfMonth} · ${if (count == 0) "—" else count}"
        }
        val weekScheduleStart = if (now.dayOfWeek.value <= 5) {
            now.toLocalDate()
        } else {
            weekStart.plusWeeks(1)
        }
        val remainingWeekdays = if (now.dayOfWeek.value <= 5) {
            6 - now.dayOfWeek.value
        } else {
            5
        }
        val weekSchedule = (0 until remainingWeekdays).map { offset ->
            val date = weekScheduleStart.plusDays(offset.toLong())
            val weekday = date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, RU_LOCALE)
                .removeSuffix(".")
                .replaceFirstChar { it.titlecase(RU_LOCALE) }
            WidgetDaySchedule(
                day = "$weekday, ${date.dayOfMonth}",
                lessons = planner.lessonsOn(date)
                    .filter { it.status != LessonStatus.CANCELLED }
                    .map { it.toWidgetUpcoming(date, now.toLocalDate()) },
            )
        }
        val todayLessons = planner.lessonsOn(now.toLocalDate())
            .filter { it.status != LessonStatus.CANCELLED }
            .map { it.toWidgetUpcoming(now.toLocalDate(), now.toLocalDate()) }
        val upcomingEvents = (0L..7L).flatMap { offset ->
            val date = now.toLocalDate().plusDays(offset)
            planner.lessonsOn(date)
                .filter { it.isEvent && it.status != LessonStatus.CANCELLED }
                .map { it.toWidgetUpcoming(date, now.toLocalDate()) }
        }.take(4)
        val globalStyle = Store.widgetStyle(context)
        val localBackground = Store.widgetBackground(context, appWidgetId)
        val dailyChanges = Store.dailySchedules(context, classId)
        val hasTodayDailyChange = SchoolCalendar.isSchoolDay(now.toLocalDate()) &&
            dailyChanges.any { it.date == now.toLocalDate() }
        val todayStatus = listOfNotNull(
            state.todayReasonText.takeIf { primary != null },
            "Разовое расписание".takeIf { hasTodayDailyChange },
        ).joinToString(" · ")
        return LessonWidgetRenderModel(
            appWidgetId = appWidgetId,
            type = type,
            classId = classId,
            className = schoolClass.name,
            heading = heading,
            title = title + if (primary?.status == LessonStatus.REPLACED) " · Замена" else "",
            time = time,
            room = room,
            day = dateLabel,
            selectedDate = (lessonDate ?: now.toLocalDate()).toString(),
            status = when {
                state.isBreak -> "Перемена"
                state.primaryIsNoLesson -> "Свободное время"
                state.primaryIsCurrent -> "Идёт урок"
                primary != null -> "Далее"
                else -> state.todayReasonText ?: "Нет уроков"
            },
            nextLesson = nextLesson?.toWidgetUpcoming(now.toLocalDate()),
            next = next?.let { it.toWidgetUpcoming(now.toLocalDate()) },
            later = listOfNotNull(later?.toWidgetUpcoming(now.toLocalDate())),
            todayLessons = todayLessons,
            weekSchedule = weekSchedule,
            events = upcomingEvents,
            countdownCaption = countdownCaption,
            countdownText = if (
                globalStyle.hideCountdownWhenNotToday &&
                countdownTarget?.toLocalDate() != now.toLocalDate()
            ) {
                ""
            } else {
                remainingMinutes?.let(::minutesLabel).orEmpty()
            },
            progressPercent = progress,
            weekDays = weekDays,
            weekTotal = weekCounts.sum(),
            todayStatus = todayStatus,
            background = if (preview) {
                createBackground(context, backgroundOverride ?: localBackground, globalStyle)
            } else {
                WidgetBackgroundCache.get(
                    context,
                    appWidgetId,
                    localBackground,
                    globalStyle,
                )
            },
            accentColor = globalStyle.accentColor,
            textColor = globalStyle.textColor(),
            dimTextColor = globalStyle.dimTextColor(),
            showLater = globalStyle.showLater,
            laterCount = globalStyle.laterCount,
            textScale = globalStyle.textScale,
        )
    }

    internal fun createBackground(
        context: Context,
        background: WidgetBackground,
        style: WidgetStyle,
    ): Bitmap = when (background.type) {
        WidgetBackgroundType.DEFAULT ->
            gradientBitmap(
                style.backgroundStart,
                style.backgroundEnd,
                background.alpha,
                GradientDirection.DIAGONAL,
            )
        WidgetBackgroundType.SOLID ->
            solidBitmap(background.colorStart, background.alpha)
        WidgetBackgroundType.GRADIENT ->
            gradientBitmap(
                background.colorStart,
                background.colorEnd,
                background.alpha,
                background.direction,
            )
        WidgetBackgroundType.TRANSPARENT -> solidBitmap(android.graphics.Color.TRANSPARENT, 0)
        WidgetBackgroundType.IMAGE -> {
            val image = background.imageFileName?.let { name ->
                val file = File(context.filesDir, "widget-backgrounds/$name")
                if (file.isFile) decodeWidgetImage(file) else null
            }
            if (image == null) {
                Log.w("WidgetBackground", "Widget background image is unavailable.")
                gradientBitmap(style.backgroundStart, style.backgroundEnd, 255, GradientDirection.DIAGONAL)
            } else {
                alphaBitmap(image, background.alpha)
            }
        }
    }

    private fun solidBitmap(color: Int, alpha: Int): Bitmap =
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            val adjusted = android.graphics.Color.argb(
                android.graphics.Color.alpha(color) * alpha / 255,
                android.graphics.Color.red(color),
                android.graphics.Color.green(color),
                android.graphics.Color.blue(color),
            )
            eraseColor(adjusted)
        }

    private fun gradientBitmap(
        startColor: Int,
        endColor: Int,
        alpha: Int,
        direction: GradientDirection,
    ): Bitmap {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val adjustedStart = withAlpha(startColor, alpha)
        val adjustedEnd = withAlpha(endColor, alpha)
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
                adjustedStart,
                adjustedEnd,
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(bitmap).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        return bitmap
    }

    private fun withAlpha(color: Int, alpha: Int): Int = android.graphics.Color.argb(
        android.graphics.Color.alpha(color) * alpha / 255,
        android.graphics.Color.red(color),
        android.graphics.Color.green(color),
        android.graphics.Color.blue(color),
    )

    private fun alphaBitmap(source: Bitmap, alpha: Int): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(result).drawBitmap(
            source,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.alpha = alpha },
        )
        if (source !== result && !source.isRecycled) source.recycle()
        return result
    }

    private fun decodeWidgetImage(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val largestDimension = maxOf(bounds.outWidth, bounds.outHeight)
        val sampleSize = Integer.highestOneBit((largestDimension / 1024).coerceAtLeast(1))
        return BitmapFactory.decodeFile(
            file.absolutePath,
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
                        java.time.DayOfWeek.MONDAY -> LocalTime.of(11, 40)
                        java.time.DayOfWeek.THURSDAY -> LocalTime.of(10, 25)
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

    private fun primaryDate(
        planner: Planner,
        primary: Lesson?,
        state: ScheduleState,
        now: LocalDateTime,
    ): LocalDate? {
        if (primary == null) return null
        if (state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak) return now.toLocalDate()
        return (0L..7L)
            .map { offset -> now.toLocalDate().plusDays(offset) to offset }
            .firstNotNullOfOrNull { (date, offset) ->
                planner.lessonsOn(date)
                    .firstOrNull { lesson ->
                        lesson == primary && (offset > 0 || date.atTime(lesson.start).isAfter(now))
                    }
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

    private fun DatedLesson.toWidgetUpcoming(referenceDate: LocalDate): WidgetUpcomingLesson {
        val datePrefix = if (date == referenceDate) "" else "${formatWidgetDate(date)} · "
        return WidgetUpcomingLesson(
            title = "$datePrefix${lesson.displayName}",
            time = lesson.timeRange,
            room = lesson.room?.takeIf(String::isNotBlank)?.let { "Каб. $it" }.orEmpty(),
            date = formatWidgetDate(date),
            number = lesson.lessonNumber
                ?.takeIf { lesson.isNumberedLesson }
                ?.toString(),
        )
    }

    private fun Lesson.toWidgetUpcoming(date: LocalDate, referenceDate: LocalDate): WidgetUpcomingLesson =
        DatedLesson(date, this).toWidgetUpcoming(referenceDate)

    private fun formatWidgetDate(date: LocalDate): String {
        val weekday = date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, RU_LOCALE)
            .removeSuffix(".")
            .replaceFirstChar { it.titlecase(RU_LOCALE) }
        val month = date.month.getDisplayName(DateTextStyle.SHORT, RU_LOCALE)
        return "$weekday, ${date.dayOfMonth} $month"
    }

    private fun minutesLabel(minutes: Long): String = "$minutes мин"

    private data class DatedLesson(val date: LocalDate, val lesson: Lesson)

    private val RU_LOCALE = Locale.forLanguageTag("ru")
}

private object WidgetBackgroundCache {
    private data class Entry(
        val background: WidgetBackground,
        val style: WidgetStyle,
        val bitmap: Bitmap,
    )

    private val entries = mutableMapOf<Int, Entry>()

    @Synchronized
    fun get(
        context: Context,
        appWidgetId: Int,
        background: WidgetBackground,
        style: WidgetStyle,
    ): Bitmap {
        entries[appWidgetId]?.let { cached ->
            if (cached.background == background && cached.style == style) return cached.bitmap
        }
        val bitmap = WidgetDataRepository.createBackground(context, background, style)
        entries[appWidgetId] = Entry(background, style, bitmap)
        return bitmap
    }

    @Synchronized
    fun remove(appWidgetId: Int) {
        entries.remove(appWidgetId)?.bitmap?.recycle()
    }
}

private object WidgetRenderStateStore {
    private val states = ConcurrentHashMap<Int, MutableStateFlow<LessonWidgetRenderModel>>()

    fun state(appWidgetId: Int, initial: LessonWidgetRenderModel): StateFlow<LessonWidgetRenderModel> =
        states.computeIfAbsent(appWidgetId) { MutableStateFlow(initial) }

    fun publish(model: LessonWidgetRenderModel) {
        states.computeIfAbsent(model.appWidgetId) { MutableStateFlow(model) }.value = model
    }

    fun remove(appWidgetId: Int) {
        states.remove(appWidgetId)
    }
}

class LessonGlanceWidget private constructor(
    private val widgetType: WidgetType,
) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(180.dp, 90.dp),
            DpSize(200.dp, 150.dp),
            DpSize(280.dp, 110.dp),
            DpSize(360.dp, 230.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = androidx.glance.appwidget.GlanceAppWidgetManager(context)
            .getAppWidgetId(id)
        val model = withContext(Dispatchers.IO) {
            WidgetDataRepository.load(context, appWidgetId, widgetType)
        }
        WidgetRenderStateStore.publish(model)
        provideContent {
            val currentModel by WidgetRenderStateStore.state(appWidgetId, model).collectAsState()
            val size = androidx.glance.LocalSize.current
            val width = size.width.value.toInt()
            val height = size.height.value.toInt()
            AdaptiveLessonWidget(currentModel, width, height)
        }
    }

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        val appWidgetId = androidx.glance.appwidget.GlanceAppWidgetManager(context)
            .getAppWidgetId(glanceId)
        withContext(Dispatchers.IO) {
            WidgetRenderStateStore.remove(appWidgetId)
            WidgetBackgroundCache.remove(appWidgetId)
            Store.deleteWidgetBackground(context, appWidgetId)
        }
    }

    private suspend fun refreshOne(context: Context, appWidgetId: Int) {
        val manager = androidx.glance.appwidget.GlanceAppWidgetManager(context)
        val glanceId = manager.getGlanceIdBy(appWidgetId)
        val model = withContext(Dispatchers.IO) {
            WidgetDataRepository.load(context, appWidgetId, widgetType)
        }
        WidgetRenderStateStore.publish(model)
        update(context, glanceId)
    }

    companion object {
        private val widgets = WidgetType.entries.associateWith(::LessonGlanceWidget)

        fun forType(type: WidgetType): LessonGlanceWidget = widgets.getValue(type)

        suspend fun refresh(context: Context, appWidgetId: Int) {
            forType(WidgetRegistry.typeForWidget(context, appWidgetId))
                .refreshOne(context, appWidgetId)
        }
    }
}
