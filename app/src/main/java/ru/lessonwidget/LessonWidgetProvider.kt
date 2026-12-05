package ru.lessonwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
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
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** Обновляет виджет и уведомления после смены расписания, событий или системного времени. */
fun requestWidgetRefresh(context: Context, appWidgetId: Int? = null) {
    val intent = Intent(context, LessonWidgetProvider::class.java)
        .setAction(LessonWidgetProvider.ACTION_REFRESH)
    if (appWidgetId != null) {
        intent.putExtra(LessonWidgetProvider.EXTRA_APP_WIDGET_ID, appWidgetId)
    }
    context.sendBroadcast(intent)
}

class LessonWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id) }
        Alarms.scheduleWidgetRefresh(context)
        ReminderScheduler.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        Alarms.cancelWidgetRefresh(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { Store.deleteWidgetBackground(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.Default).launch {
                    try {
                        ReminderScheduler.scheduleNext(context)
                        val manager = AppWidgetManager.getInstance(context)
                        val installedIds = manager.getAppWidgetIds(
                            ComponentName(context, LessonWidgetProvider::class.java),
                        )
                        val requestedId = intent.getIntExtra(EXTRA_APP_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                        val ids = if (requestedId in installedIds) {
                            intArrayOf(requestedId)
                        } else {
                            installedIds
                        }
                        ids.forEach { id -> updateWidget(context, manager, id) }
                        if (installedIds.isNotEmpty()) Alarms.scheduleWidgetRefresh(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.lessonwidget.ACTION_REFRESH"
        const val EXTRA_APP_WIDGET_ID = "ru.lessonwidget.extra.APP_WIDGET_ID"

        private data class DatedLesson(val date: LocalDate, val lesson: Lesson)

        private fun updateWidget(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val now = LocalDateTime.now()
            val classId = Store.widgetClassId(context, appWidgetId)
            val schoolClass = Store.schoolClasses(context).first { it.id == classId }
            val planner = Store.planner(context, classId)
            val state = planner.compute(now)
            val style = Store.widgetStyle(context)
            val options = manager.getAppWidgetOptions(appWidgetId)
            val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val accentColor = context.getColor(R.color.widget_accent)
            val views = RemoteViews(context.packageName, R.layout.widget_lesson)
            val weekDayViewIds = intArrayOf(
                R.id.widget_week_day_0,
                R.id.widget_week_day_1,
                R.id.widget_week_day_2,
                R.id.widget_week_day_3,
                R.id.widget_week_day_4,
                R.id.widget_week_day_5,
                R.id.widget_week_day_6,
            )
            val weekProgressViewIds = intArrayOf(
                R.id.widget_week_bar_0,
                R.id.widget_week_bar_1,
                R.id.widget_week_bar_2,
                R.id.widget_week_bar_3,
                R.id.widget_week_bar_4,
                R.id.widget_week_bar_5,
                R.id.widget_week_bar_6,
            )
            applyWidgetBackground(context, views, style, appWidgetId)
            val isSmall = widthDp < 250 && heightDp >= 145
            val isCompact = !isSmall && (widthDp < 250 || heightDp < 135)
            val isLarge = !isSmall && !isCompact && widthDp >= 360 && heightDp >= 165
            val isMedium = !isSmall && !isCompact && !isLarge
            views.setViewVisibility(R.id.widget_content, visibility(isLarge))
            views.setViewVisibility(R.id.widget_medium_content, visibility(isMedium))
            views.setViewVisibility(R.id.widget_small_content, visibility(isSmall))
            views.setViewVisibility(R.id.widget_compact_content, visibility(isCompact))

            listOf(
                R.id.widget_brand,
                R.id.widget_medium_brand,
            ).forEach { views.setTextColor(it, style.textColor()) }
            listOf(
                R.id.widget_heading,
                R.id.widget_medium_heading,
                R.id.widget_today_status,
            ).forEach { views.setTextColor(it, accentColor) }
            listOf(
                R.id.widget_lesson_name,
                R.id.widget_medium_current,
                R.id.widget_small_clock,
                R.id.widget_small_lessons_today,
                R.id.widget_compact_current,
                R.id.widget_compact_progress_percent,
                R.id.widget_upcoming_first,
                R.id.widget_upcoming_second,
                R.id.widget_medium_progress_percent,
                R.id.widget_small_progress_percent,
            ).forEach { views.setTextColor(it, style.textColor()) }
            listOf(
                R.id.widget_lesson_time,
                R.id.widget_countdown,
                R.id.widget_medium_countdown,
                R.id.widget_small_countdown,
                R.id.widget_day,
                R.id.widget_medium_day,
                R.id.widget_medium_time,
                R.id.widget_medium_next,
                R.id.widget_small_date,
                R.id.widget_compact_next,
                R.id.widget_compact_countdown,
                R.id.widget_countdown_label,
                R.id.widget_medium_live_label,
                R.id.widget_small_live_label,
                R.id.widget_compact_timer_label,
                R.id.widget_progress_caption,
                R.id.widget_upcoming_heading,
            ).forEach { views.setTextColor(it, style.dimTextColor()) }
            views.setTextColor(R.id.widget_upcoming_heading, accentColor)
            views.setTextColor(R.id.widget_upcoming_first, accentColor)
            views.setTextColor(R.id.widget_medium_next, accentColor)
            views.setTextColor(R.id.widget_compact_next, accentColor)
            views.setTextColor(R.id.widget_countdown, accentColor)
            views.setTextColor(R.id.widget_countdown_label, accentColor)
            views.setTextColor(R.id.widget_medium_countdown, accentColor)
            views.setTextColor(R.id.widget_small_countdown, accentColor)
            views.setTextColor(R.id.widget_compact_countdown, accentColor)
            views.setTextColor(R.id.widget_medium_progress_percent, accentColor)
            views.setTextColor(R.id.widget_small_progress_percent, accentColor)
            views.setTextColor(R.id.widget_compact_progress_percent, accentColor)
            views.setTextColor(R.id.widget_week_heading, style.textColor())
            views.setTextColor(R.id.widget_week_total, style.dimTextColor())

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
            val primaryRoom = if (state.isBreak || state.primaryIsNoLesson) {
                ""
            } else {
                primary?.room?.takeIf(String::isNotBlank)?.let { " · Каб. $it" }.orEmpty()
            }
            val primaryTime = when {
                state.isBreak -> "До ${state.phaseEnd?.let { formatTime(it.toLocalTime()) }.orEmpty()}"
                primary != null -> primary.timeRange
                else -> ""
            }
            val nextEntry = if (state.isBreak && primary != null && lessonDate != null) {
                DatedLesson(lessonDate, primary)
            } else {
                nextLessonAfter(planner, primary, lessonDate)
            }
            val secondNextEntry = nextEntry?.let { nextLessonAfter(planner, it.lesson, it.date) }
            val largeNextLessons = listOfNotNull(nextEntry, secondNextEntry).take(
                if (isLarge) adaptiveLaterCount(widthDp, heightDp, style.laterCount, style.showLater) else 0,
            )
            val nextDescription = nextEntry?.let { describeLesson(context, it, lessonDate ?: now.toLocalDate()) }
                ?: context.getString(R.string.widget_no_lessons)
            val nextCaption = if (
                state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak
            ) {
                context.getString(R.string.widget_next_lesson_caption)
            } else {
                context.getString(R.string.widget_after_lesson_caption)
            }
            val formattedDate = formatWidgetDate(lessonDate ?: now.toLocalDate())
            val isToday = lessonDate == now.toLocalDate()
            val showCountdown = primary != null &&
                !(style.hideCountdownWhenNotToday && !isToday)
            val countdownTarget = countdownTarget(planner, state, now)
            val remainingMs = Duration.between(now, countdownTarget).toMillis().coerceAtLeast(0)
            val countdownBase = SystemClock.elapsedRealtime() + remainingMs
            val progress = progressPercent(state, primary, now)
            val countdownCaption = when {
                state.isBreak -> context.getString(R.string.widget_remaining_break)
                state.primaryIsNoLesson -> context.getString(R.string.widget_remaining_free_time)
                state.primaryIsCurrent -> context.getString(R.string.widget_remaining_lesson)
                primary != null -> context.getString(R.string.widget_remaining_next_lesson)
                else -> ""
            }

            views.setTextViewText(R.id.widget_heading, primaryHeading)
            views.setTextViewText(R.id.widget_lesson_name, primaryTitle)
            views.setTextViewText(R.id.widget_lesson_time, "$primaryTime$primaryRoom")
            views.setTextViewText(R.id.widget_day, formattedDate)
            views.setTextViewText(R.id.widget_brand, "Lessonly · ${schoolClass.name}")
            views.setTextViewText(R.id.widget_medium_brand, "Lessonly · ${schoolClass.name}")

            views.setTextViewText(R.id.widget_medium_day, formattedDate)
            views.setTextViewText(R.id.widget_medium_heading, primaryHeading)
            views.setTextViewText(R.id.widget_medium_current, primaryTitle)
            views.setTextViewText(R.id.widget_medium_time, "$primaryTime$primaryRoom")
            views.setTextViewText(R.id.widget_medium_live_label, countdownCaption)
            views.setTextViewText(R.id.widget_medium_progress_percent, progress?.let { "$it%" } ?: "")
            views.setTextViewText(
                R.id.widget_medium_next,
                if (nextEntry == null) context.getString(R.string.widget_no_lessons)
                else "$nextCaption: $nextDescription",
            )
            views.setViewVisibility(
                R.id.widget_medium_next,
                visibility(style.showLater),
            )
            views.setViewVisibility(
                R.id.widget_medium_live_label,
                visibility(showCountdown && isMedium),
            )
            views.setViewVisibility(
                R.id.widget_medium_live_row,
                visibility(showCountdown && isMedium),
            )
            views.setViewVisibility(
                R.id.widget_medium_progress_bar,
                visibility(progress != null && isMedium),
            )
            views.setViewVisibility(
                R.id.widget_medium_progress_percent,
                visibility(progress != null && isMedium),
            )
            views.setViewVisibility(
                R.id.widget_medium_countdown,
                visibility(showCountdown && isMedium),
            )

            val statusText = when {
                state.isBreak -> context.getString(R.string.widget_status_break)
                state.primaryIsNoLesson -> context.getString(R.string.widget_status_free_time)
                state.primaryIsCurrent -> context.getString(R.string.widget_status_in_lesson)
                primary != null -> context.getString(R.string.widget_status_next_lesson)
                else -> context.getString(R.string.widget_status_no_lessons)
            }
            val compactNextCaption = if (
                state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak
            ) {
                "Далее"
            } else {
                "После"
            }
            val smallNext = if (nextEntry == null) {
                context.getString(R.string.widget_no_lessons)
            } else {
                "$compactNextCaption: $nextDescription"
            }
            val statusColor = if (state.primaryIsCurrent && !state.primaryIsNoLesson) {
                context.getColor(R.color.widget_success)
            } else {
                accentColor
            }
            views.setTextColor(R.id.widget_status_text, statusColor)
            views.setTextColor(R.id.widget_status_dot, statusColor)
            val lessonCountToday = planner.lessonsOn(now.toLocalDate()).count {
                !it.isEvent && it.status != LessonStatus.CANCELLED
            }
            val lessonCountText = context.resources.getQuantityString(
                R.plurals.widget_lessons_today,
                lessonCountToday,
                lessonCountToday,
            )
            views.setTextViewText(R.id.widget_status_text, statusText)
            views.setTextViewText(
                R.id.widget_progress_caption,
                when {
                    state.isBreak -> context.getString(R.string.widget_status_break)
                    state.primaryIsNoLesson -> context.getString(R.string.widget_status_free_time)
                    else -> context.getString(R.string.widget_progress_in_lesson)
                },
            )
            views.setTextViewText(R.id.widget_upcoming_heading, context.getString(R.string.widget_upcoming_heading))
            views.setTextViewText(
                R.id.widget_upcoming_first,
                largeNextLessons.getOrNull(0)?.let {
                    widgetUpcomingText(it, lessonDate ?: now.toLocalDate(), style.dimTextColor())
                }
                    ?: "",
            )
            views.setTextViewText(
                R.id.widget_upcoming_second,
                largeNextLessons.getOrNull(1)?.let {
                    widgetUpcomingText(it, lessonDate ?: now.toLocalDate(), style.dimTextColor())
                } ?: "",
            )
            views.setTextViewText(
                R.id.widget_upcoming_first_number,
                largeNextLessons.getOrNull(0)?.lesson?.lessonNumber?.toString() ?: "•",
            )
            views.setTextViewText(
                R.id.widget_upcoming_second_number,
                largeNextLessons.getOrNull(1)?.lesson?.lessonNumber?.toString() ?: "•",
            )
            views.setViewVisibility(
                R.id.widget_upcoming_first_row,
                visibility(largeNextLessons.isNotEmpty()),
            )
            views.setViewVisibility(
                R.id.widget_upcoming_second_row,
                visibility(largeNextLessons.size > 1),
            )
            views.setViewVisibility(
                R.id.widget_upcoming_column,
                visibility(largeNextLessons.isNotEmpty()),
            )
            views.setViewVisibility(
                R.id.widget_next_divider,
                visibility(largeNextLessons.isNotEmpty()),
            )
            views.setTextViewText(R.id.widget_small_date, formatLongWidgetDate(now.toLocalDate()))
            views.setTextViewText(R.id.widget_small_lessons_today, "${schoolClass.name} · $lessonCountText")
            views.setTextViewText(R.id.widget_small_live_label, countdownCaption)
            views.setTextViewText(R.id.widget_small_progress_percent, progress?.let { "$it%" } ?: "")
            views.setViewVisibility(
                R.id.widget_small_live_label,
                visibility(showCountdown && isSmall),
            )
            views.setViewVisibility(
                R.id.widget_small_live_row,
                visibility(showCountdown && isSmall),
            )
            views.setViewVisibility(
                R.id.widget_small_progress_bar,
                visibility(progress != null && isSmall),
            )
            views.setViewVisibility(
                R.id.widget_small_progress_percent,
                visibility(progress != null && isSmall),
            )
            views.setViewVisibility(
                R.id.widget_small_countdown,
                visibility(showCountdown && isSmall),
            )
            views.setTextViewText(R.id.widget_countdown_label, countdownCaption)
            views.setTextViewText(R.id.widget_compact_timer_label, countdownCaption)
            views.setTextViewText(R.id.widget_compact_progress_percent, progress?.let { "$it%" } ?: "")
            views.setViewVisibility(
                R.id.widget_compact_timer_block,
                visibility(showCountdown && isCompact),
            )
            views.setViewVisibility(
                R.id.widget_compact_progress_percent,
                visibility(progress != null && isCompact),
            )
            val weekStart = now.toLocalDate().minusDays((now.dayOfWeek.value - 1).toLong())
            val weekCounts = (0L..6L).map { offset ->
                planner.lessonsOn(weekStart.plusDays(offset)).count {
                    !it.isEvent && it.status != LessonStatus.CANCELLED
                }
            }
            val weekTotal = weekCounts.sum()
            val maxLessonsInDay = weekCounts.maxOrNull()?.coerceAtLeast(1) ?: 1
            views.setTextViewText(
                R.id.widget_week_total,
                context.resources.getQuantityString(
                    R.plurals.widget_week_total_lessons,
                    weekTotal,
                    weekTotal,
                ),
            )
            views.setViewVisibility(
                R.id.widget_week_block,
                visibility(isLarge && heightDp >= 230),
            )
            weekCounts.forEachIndexed { index, count ->
                val date = weekStart.plusDays(index.toLong())
                val russian = Locale.forLanguageTag("ru")
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, russian)
                    .removeSuffix(".")
                    .replaceFirstChar { it.titlecase(russian) }
                val dateLabel = "${date.dayOfMonth}.${date.monthValue.toString().padStart(2, '0')}"
                val countLabel = if (count == 0) {
                    "—"
                } else {
                    context.resources.getQuantityString(
                        R.plurals.widget_week_day_lessons,
                        count,
                        count,
                    )
                }
                views.setTextViewText(
                    weekDayViewIds[index],
                    "$weekday\n$dateLabel\n$countLabel",
                )
                views.setTextColor(
                    weekDayViewIds[index],
                    if (date == now.toLocalDate()) accentColor else style.dimTextColor(),
                )
                views.setProgressBar(
                    weekProgressViewIds[index],
                    1000,
                    (count * 1000 / maxLessonsInDay).coerceIn(0, 1000),
                    false,
                )
            }
            val compactCurrent = "${schoolClass.name} · " + when {
                state.isBreak -> "$primaryHeading · $primaryTime"
                state.primaryIsNoLesson -> "$primaryHeading · $primaryTime"
                primary != null -> "$primaryHeading: $primaryTitle$primaryRoom"
                else -> primaryHeading
            }
            views.setTextViewText(R.id.widget_compact_current, compactCurrent)
            views.setTextViewText(R.id.widget_compact_next, smallNext)
            views.setViewVisibility(
                R.id.widget_compact_next,
                visibility(style.showLater),
            )

            val dailySchedules = Store.dailySchedules(context, classId)
            val hasTodayDailyChange = SchoolCalendar.isSchoolDay(now.toLocalDate()) &&
                dailySchedules.any { it.date == now.toLocalDate() }
            val todayStatus = listOfNotNull(
                state.todayReasonText.takeIf { primary != null },
                if (hasTodayDailyChange) "Разовое расписание сегодня" else null,
            ).joinToString(" · ")
            views.setTextViewText(R.id.widget_today_status, todayStatus)
            val showTodayStatus = todayStatus.isNotEmpty() && heightDp >= 190
            views.setViewVisibility(
                R.id.widget_today_status,
                visibility(showTodayStatus && isLarge),
            )
            views.setViewVisibility(
                R.id.widget_countdown_group,
                visibility(showCountdown && isLarge),
            )
            views.setViewVisibility(
                R.id.widget_compact_countdown,
                visibility(showCountdown && isCompact),
            )
            views.setChronometerCountDown(R.id.widget_countdown, true)
            views.setChronometer(R.id.widget_countdown, countdownBase, null, true)
            views.setChronometerCountDown(R.id.widget_medium_countdown, true)
            views.setChronometer(R.id.widget_medium_countdown, countdownBase, null, true)
            views.setChronometerCountDown(R.id.widget_small_countdown, true)
            views.setChronometer(R.id.widget_small_countdown, countdownBase, null, true)
            views.setChronometerCountDown(R.id.widget_compact_countdown, true)
            views.setChronometer(R.id.widget_compact_countdown, countdownBase, null, true)

            val showProgress = progress != null && isLarge
            views.setViewVisibility(
                R.id.widget_progress_group,
                visibility(showProgress),
            )
            views.setViewVisibility(
                R.id.widget_progress_ring,
                visibility(showProgress),
            )
            views.setViewVisibility(
                R.id.widget_divider,
                visibility(showProgress),
            )
            if (progress != null) {
                views.setProgressBar(R.id.widget_medium_progress_bar, 100, progress, false)
                views.setProgressBar(R.id.widget_small_progress_bar, 100, progress, false)
            }
            views.setViewVisibility(
                R.id.widget_footer,
                visibility((showCountdown || showProgress) && isLarge),
            )
            if (showProgress && progress != null) {
                views.setImageViewBitmap(
                    R.id.widget_progress_ring,
                    progressRingBitmap(
                        progress,
                        accentColor,
                        style.textColor(),
                        context.getColor(R.color.widget_progress_track),
                    ),
                )
            }

            val sizeScale = when {
                widthDp < 280 || heightDp < 120 -> 0.82f
                widthDp < 340 || heightDp < 155 -> 0.9f
                widthDp >= 420 && heightDp >= 190 -> 1.05f
                else -> 1f
            }
            val scale = style.textScale * sizeScale
            val horizontalPaddingDp = if (widthDp < 300) 9 else 14
            val verticalPaddingDp = if (heightDp < 180) 0 else 8
            val density = context.resources.displayMetrics.density
            views.setViewPadding(
                R.id.widget_content,
                (horizontalPaddingDp * density).toInt(),
                (verticalPaddingDp * density).toInt(),
                (horizontalPaddingDp * density).toInt(),
                (verticalPaddingDp * density).toInt(),
            )
            views.setTextViewTextSize(R.id.widget_medium_brand, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_medium_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_medium_current, android.util.TypedValue.COMPLEX_UNIT_SP, 17f * scale)
            views.setTextViewTextSize(R.id.widget_medium_time, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_medium_next, android.util.TypedValue.COMPLEX_UNIT_SP, 13f * scale)
            views.setTextViewTextSize(R.id.widget_small_clock, android.util.TypedValue.COMPLEX_UNIT_SP, 42f * scale)
            views.setTextViewTextSize(R.id.widget_small_date, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_small_lessons_today, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_compact_current, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_compact_next, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_compact_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_countdown_label, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_medium_live_label, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * scale)
            views.setTextViewTextSize(R.id.widget_medium_progress_percent, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_medium_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 15f * scale)
            views.setTextViewTextSize(R.id.widget_small_live_label, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * scale)
            views.setTextViewTextSize(R.id.widget_small_progress_percent, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * scale)
            views.setTextViewTextSize(R.id.widget_small_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            views.setTextViewTextSize(R.id.widget_compact_timer_label, android.util.TypedValue.COMPLEX_UNIT_SP, 8f * scale)
            views.setTextViewTextSize(R.id.widget_compact_progress_percent, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * scale)
            views.setTextViewTextSize(R.id.widget_status_text, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_status_dot, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_progress_caption, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            views.setTextViewTextSize(R.id.widget_upcoming_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_upcoming_first, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_upcoming_second, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_upcoming_first_number, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            views.setTextViewTextSize(R.id.widget_upcoming_second_number, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_week_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            views.setTextViewTextSize(R.id.widget_week_total, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            weekDayViewIds.forEach {
                views.setTextViewTextSize(it, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * scale)
            }
            views.setTextViewTextSize(R.id.widget_brand, android.util.TypedValue.COMPLEX_UNIT_SP, 15f * scale)
            views.setTextViewTextSize(R.id.widget_heading, android.util.TypedValue.COMPLEX_UNIT_SP, 13f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_name, android.util.TypedValue.COMPLEX_UNIT_SP, 20f * scale)
            views.setTextViewTextSize(R.id.widget_lesson_time, android.util.TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            views.setTextViewTextSize(R.id.widget_countdown, android.util.TypedValue.COMPLEX_UNIT_SP, 22f * scale)
            views.setTextViewTextSize(R.id.widget_day, android.util.TypedValue.COMPLEX_UNIT_SP, 13f * scale)
            views.setTextViewTextSize(R.id.widget_today_status, android.util.TypedValue.COMPLEX_UNIT_SP, 10f * scale)

            val launchIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_CLASS_ID, classId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPendingIntent)
            val dayIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SECTION, MainSection.SCHEDULE.ordinal)
                .putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DESTINATION_DAY_SCHEDULE)
                .putExtra(MainActivity.EXTRA_DATE, (lessonDate ?: now.toLocalDate()).toString())
                .putExtra(MainActivity.EXTRA_CLASS_ID, classId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val dayPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 10_000,
                dayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_content, dayPendingIntent)
            val todayIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SECTION, MainSection.SCHEDULE.ordinal)
                .putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DESTINATION_DAY_SCHEDULE)
                .putExtra(MainActivity.EXTRA_DATE, now.toLocalDate().toString())
                .putExtra(MainActivity.EXTRA_CLASS_ID, Store.selectedClassId(context))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val todayPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 30_000,
                todayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val settingsIntent = Intent(context, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            val settingsPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 20_000,
                settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_medium_content, dayPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_small_content, todayPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_small_settings, settingsPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_compact_content, dayPendingIntent)
            manager.updateAppWidget(appWidgetId, views)
        }

        private fun visibility(visible: Boolean): Int =
            if (visible) android.view.View.VISIBLE else android.view.View.GONE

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
                sameDay.drop(primaryIndex + 1).firstOrNull {
                    it.status != LessonStatus.CANCELLED
                }
            } else {
                sameDay.firstOrNull {
                    it.status != LessonStatus.CANCELLED && !it.start.isBefore(current.end)
                }
            }
            if (nextSameDay != null) return DatedLesson(startDate, nextSameDay)
            for (offset in 1L..7L) {
                val date = startDate.plusDays(offset)
                planner.lessonsOn(date).firstOrNull {
                    it.status != LessonStatus.CANCELLED
                }?.let { return DatedLesson(date, it) }
            }
            return null
        }

        private fun describeLesson(
            context: Context,
            entry: DatedLesson,
            referenceDate: LocalDate,
        ): String {
            val datePrefix = if (entry.date == referenceDate) {
                ""
            } else {
                "${formatWidgetDate(entry.date)} · "
            }
            val room = entry.lesson.room?.takeIf(String::isNotBlank)?.let { " · Каб. $it" }.orEmpty()
            val status = when (entry.lesson.status) {
                LessonStatus.SCHEDULED -> ""
                LessonStatus.REPLACED -> " · Заменён"
                LessonStatus.CANCELLED -> " · Отменён"
            }
            return "$datePrefix${entry.lesson.widgetTitle(context)} · ${entry.lesson.timeRange}$room$status"
        }

        private fun widgetUpcomingText(
            entry: DatedLesson,
            referenceDate: LocalDate,
            dimColor: Int,
        ): CharSequence {
            val datePrefix = if (entry.date == referenceDate) {
                ""
            } else {
                "${formatWidgetDate(entry.date)} · "
            }
            val title = "$datePrefix${entry.lesson.displayName}"
            val room = entry.lesson.room?.takeIf(String::isNotBlank)?.let { " · Каб. $it" }.orEmpty()
            val status = when (entry.lesson.status) {
                LessonStatus.SCHEDULED -> ""
                LessonStatus.REPLACED -> " · Замена"
                LessonStatus.CANCELLED -> " · Отменён"
            }
            val text = "$title\n${entry.lesson.timeRange}$room$status"
            return SpannableString(text).apply {
                setSpan(
                    ForegroundColorSpan(dimColor),
                    title.length + 1,
                    text.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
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

        private fun formatWidgetDate(date: LocalDate): String {
            val russian = Locale.forLanguageTag("ru")
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, russian)
                .removeSuffix(".")
                .replaceFirstChar { it.titlecase(russian) }
            val month = date.month.getDisplayName(TextStyle.SHORT, russian)
            return "$weekday, ${date.dayOfMonth} $month"
        }

        private fun formatLongWidgetDate(date: LocalDate): String {
            val russian = Locale.forLanguageTag("ru")
            return DateTimeFormatter.ofPattern("EEEE, d MMMM", russian)
                .format(date)
                .replaceFirstChar { it.titlecase(russian) }
        }

        private fun applyWidgetBackground(
            context: Context,
            views: RemoteViews,
            globalStyle: WidgetStyle,
            appWidgetId: Int,
        ) {
            val background = Store.widgetBackground(context, appWidgetId)
            when (background.type) {
                WidgetBackgroundType.DEFAULT -> views.setImageViewResource(
                    R.id.widget_background,
                    when (globalStyle.backgroundStart to globalStyle.backgroundEnd) {
                        0xFF523A8C.toInt() to 0xFF241846.toInt() -> R.drawable.widget_bg_amethyst
                        0xFF26735E.toInt() to 0xFF123D3D.toInt() -> R.drawable.widget_bg_forest
                        0xFFAD5A3A.toInt() to 0xFF572E4A.toInt() -> R.drawable.widget_bg_sunset
                        else -> R.drawable.widget_bg
                    },
                )
                WidgetBackgroundType.SOLID ->
                    views.setImageViewBitmap(R.id.widget_background, solidBitmap(background.colorStart))
                WidgetBackgroundType.GRADIENT ->
                    views.setImageViewBitmap(
                        R.id.widget_background,
                        gradientBitmap(background.colorStart, background.colorEnd, background.direction),
                    )
                WidgetBackgroundType.TRANSPARENT ->
                    views.setImageViewBitmap(
                        R.id.widget_background,
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                    )
                WidgetBackgroundType.IMAGE -> {
                    val imageFileName = background.imageFileName
                    val image = imageFileName?.let { name ->
                        val file = java.io.File(context.filesDir, "widget-backgrounds/$name")
                        if (file.isFile) decodeWidgetImage(file.absolutePath) else null
                    }
                    if (image != null) {
                        views.setImageViewBitmap(R.id.widget_background, image)
                    } else {
                        android.util.Log.w(
                            "WidgetBackground",
                            "Selected widget background image is unavailable for appWidgetId=$appWidgetId.",
                        )
                        views.setImageViewResource(R.id.widget_background, R.drawable.widget_bg)
                    }
                }
            }
            views.setInt(
                R.id.widget_background,
                "setImageAlpha",
                if (background.type == WidgetBackgroundType.TRANSPARENT) 0 else background.alpha,
            )
        }

        private fun solidBitmap(color: Int): Bitmap =
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                setPixel(0, 0, color)
            }

        private fun gradientBitmap(
            startColor: Int,
            endColor: Int,
            direction: GradientDirection,
        ): Bitmap {
            val size = 64
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val (x0, y0, x1, y1) = when (direction) {
                GradientDirection.HORIZONTAL -> listOf(0f, 0f, size.toFloat(), 0f)
                GradientDirection.VERTICAL -> listOf(0f, 0f, 0f, size.toFloat())
                GradientDirection.DIAGONAL -> listOf(0f, 0f, size.toFloat(), size.toFloat())
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    x0, y0, x1, y1, startColor, endColor, Shader.TileMode.CLAMP,
                )
            }
            Canvas(bitmap).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            return bitmap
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

        private fun primaryDate(
            planner: Planner,
            primary: Lesson?,
            state: ScheduleState,
            now: LocalDateTime,
        ): java.time.LocalDate? {
            if (primary == null) return null
            if (state.primaryIsCurrent || state.primaryIsNoLesson || state.isBreak) {
                return now.toLocalDate()
            }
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

        private fun countdownTarget(
            planner: Planner,
            state: ScheduleState,
            now: LocalDateTime,
        ): LocalDateTime {
            state.phaseEnd?.let { return it }
            val primary = state.primary ?: return now.toLocalDate().plusDays(1).atStartOfDay()
            for (offset in 0..7) {
                val day = now.toLocalDate().plusDays(offset.toLong())
                val target = planner.lessonsOn(day)
                    .firstOrNull { it == primary }
                    ?.let { day.atTime(it.start) }
                if (target != null && target.isAfter(now)) return target
            }
            return now.toLocalDate().plusDays(1).atStartOfDay()
        }

        private fun Lesson.widgetTitle(context: Context): String =
            if (isNumberedLesson && lessonNumber != null && subject.isNotBlank() &&
                subject.trim() != "Урок $lessonNumber"
            ) {
                context.getString(R.string.widget_numbered_lesson_title, lessonNumber, displayName)
            } else {
                displayName
            }

    }
}

object Alarms {
    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, LessonWidgetProvider::class.java)
            .setAction(LessonWidgetProvider.ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Ставит будильник на ближайшую минуту урока/перемены, границу расписания или полночь. */
    fun scheduleWidgetRefresh(context: Context) {
        val now = LocalDateTime.now()
        val manager = AppWidgetManager.getInstance(context)
        val widgetIds = manager.getAppWidgetIds(
            ComponentName(context, LessonWidgetProvider::class.java),
        )
        val classIds = widgetIds.map { Store.widgetClassId(context, it) }
            .distinct()
            .ifEmpty { listOf(Store.selectedClassId(context)) }
        val next = classIds
            .map { classId -> Store.planner(context, classId).nextRefresh(now) }
            .minOrNull()
            ?: Store.planner(context).nextRefresh(now)
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            refreshIntent(context),
        )
    }

    fun cancelWidgetRefresh(context: Context) {
        alarmManager(context).cancel(refreshIntent(context))
    }
}
