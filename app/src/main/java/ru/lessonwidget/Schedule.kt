package ru.lessonwidget

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class Lesson(
    val subject: String,
    val start: LocalTime,
    val end: LocalTime,
    val isEvent: Boolean = false,
) {
    val timeRange: String get() = "${formatTime(start)} – ${formatTime(end)}"
    val displayName: String get() = if (isEvent) "★ $subject" else subject
}

/**
 * Пользовательское событие (консультация и т. п.).
 * date задаёт дату разового события или начало повтора; weekday поддерживает старые
 * еженедельные события, а repeatWeekdays хранит выбранные дни для новых повторов.
 */
data class CustomEvent(
    val id: String,
    val title: String,
    val start: LocalTime,
    val end: LocalTime,
    val date: LocalDate?,
    val weekday: DayOfWeek?,
    val repeatFrequency: EventRepeatFrequency = if (weekday == null) EventRepeatFrequency.ONCE else EventRepeatFrequency.WEEKLY,
    val repeatWeekdays: Set<DayOfWeek> = emptySet(),
    val repeatFrom: LocalDate? = date,
    val repeatUntil: LocalDate? = null,
    val excludedDates: Set<LocalDate> = emptySet(),
) {
    fun validationError(): String? {
        if (id.isBlank()) return "У события должен быть идентификатор."
        if (title.isBlank()) return "У события должно быть название."
        if (!end.isAfter(start)) return "Окончание события должно быть позже начала."
        if (repeatFrequency == EventRepeatFrequency.ONCE && date == null) {
            return "Для разового события нужно указать дату."
        }
        if (repeatFrequency == EventRepeatFrequency.WEEKLY &&
            repeatWeekdays.isEmpty() && weekday == null
        ) {
            return "Для еженедельного повтора выбери хотя бы один день."
        }
        val firstDate = repeatFrom ?: if (
            repeatFrequency == EventRepeatFrequency.WEEKLY && repeatUntil == null
        ) {
            null
        } else {
            date
        }
        if (repeatFrequency != EventRepeatFrequency.ONCE && firstDate == null) {
            return "Для повторяющегося события нужно указать дату начала."
        }
        if (repeatUntil != null && firstDate != null && repeatUntil.isBefore(firstDate)) {
            return "Дата окончания повтора раньше даты начала."
        }
        return null
    }

    fun occursOn(day: LocalDate): Boolean {
        if (day in excludedDates) return false
        if (repeatFrequency == EventRepeatFrequency.ONCE) return date == day
        val firstDate = repeatFrom ?: date
        if (firstDate != null && day.isBefore(firstDate)) return false
        if (repeatUntil != null && day.isAfter(repeatUntil)) return false
        return when (repeatFrequency) {
            EventRepeatFrequency.ONCE -> date == day
            EventRepeatFrequency.DAILY -> true
            EventRepeatFrequency.WEEKLY -> {
                val days = repeatWeekdays.ifEmpty { setOfNotNull(weekday) }
                day.dayOfWeek in days
            }
            EventRepeatFrequency.MONTHLY -> firstDate?.dayOfMonth == day.dayOfMonth
        }
    }

    fun toLesson() = Lesson(title, start, end, isEvent = true)
}

enum class EventRepeatFrequency {
    ONCE,
    DAILY,
    WEEKLY,
    MONTHLY,
}

/**
 * Что показывать на виджете.
 * primary — текущий урок (если идёт) или ближайший следующий.
 * later — до двух записей после primary в тот же день.
 */
data class ScheduleState(
    val primary: Lesson?,
    val primaryIsCurrent: Boolean,
    val dayLabel: String,
    val later: List<Lesson>,
    val primaryIsNoLesson: Boolean = false,
    val isBreak: Boolean = false,
    val phaseDurationMinutes: Long? = null,
    val remainingMinutes: Long? = null,
    val phaseEnd: LocalDateTime? = null,
    val todayReason: TodayReason? = null,
    val todayHolidayName: String? = null,
)

enum class TodayReason {
    WEEKEND,
    HOLIDAY,
    LESSONS_FINISHED,
    NO_LESSONS,
}

val ScheduleState.todayReasonText: String?
    get() = when (todayReason) {
        TodayReason.WEEKEND -> "Выходной"
        TodayReason.HOLIDAY -> todayHolidayName ?: "Каникулы"
        TodayReason.LESSONS_FINISHED -> "Уроки на сегодня закончились"
        TodayReason.NO_LESSONS -> "На сегодня нет уроков"
        null -> null
    }

fun formatTime(t: LocalTime): String = "${t.hour}:${t.minute.toString().padStart(2, '0')}"

fun minutesLabel(minutes: Long): String {
    val remainder100 = minutes % 100
    val remainder10 = minutes % 10
    val unit = when {
        remainder100 in 11L..14L -> "минут"
        remainder10 == 1L -> "минута"
        remainder10 in 2L..4L -> "минуты"
        else -> "минут"
    }
    return "$minutes $unit"
}

data class DailySlot(
    val number: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String?,
)

data class DailySchedule(
    val date: LocalDate,
    val slots: List<DailySlot>,
) {
    fun validationError(): String? {
        if (slots.map { it.number }.distinct().size != slots.size) {
            return "В разовом расписании номер урока указан несколько раз."
        }
        if (slots.any { it.number < 1 }) {
            return "Номер урока в разовом расписании должен быть положительным."
        }
        if (slots.any { !it.end.isAfter(it.start) }) {
            return "Окончание урока в разовом расписании должно быть позже начала."
        }
        val ordered = slots.sortedBy { it.start }
        if (ordered.zipWithNext().any { (first, second) -> first.end > second.start }) {
            return "Уроки в разовом расписании пересекаются."
        }
        return null
    }
}

data class SchoolBreak(
    val name: String,
    val start: LocalDate,
    val endInclusive: LocalDate,
) {
    operator fun contains(date: LocalDate): Boolean =
        date >= start && date <= endInclusive
}

object SchoolCalendar {
    val breaks = listOf(
        SchoolBreak("Осенние каникулы", LocalDate.of(2025, 10, 25), LocalDate.of(2025, 11, 2)),
        SchoolBreak("Зимние каникулы", LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 11)),
        SchoolBreak("Весенние каникулы", LocalDate.of(2026, 3, 28), LocalDate.of(2026, 4, 5)),
        SchoolBreak("Летние каникулы", LocalDate.of(2026, 5, 27), LocalDate.of(2026, 8, 31)),
    )

    fun breakOn(date: LocalDate): SchoolBreak? = breaks.firstOrNull { date in it }

    fun isSchoolDay(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY &&
            date.dayOfWeek != DayOfWeek.SUNDAY &&
            breakOn(date) == null

    fun hasWeekendLessons(week: Map<DayOfWeek, List<Lesson>>): Boolean =
        week[DayOfWeek.SATURDAY].orEmpty().isNotEmpty() ||
            week[DayOfWeek.SUNDAY].orEmpty().isNotEmpty()
}

fun retainDailySchedules(
    schedules: List<DailySchedule>,
    today: LocalDate,
    retentionDays: Int,
): List<DailySchedule> {
    val cutoff = today.minusDays(retentionDays.coerceAtLeast(0).toLong())
    return schedules.filter { !it.date.isBefore(cutoff) }
}

fun adaptiveLaterCount(
    widthDp: Int,
    heightDp: Int,
    configuredCount: Int,
    enabled: Boolean,
): Int = when {
    !enabled -> 0
    widthDp >= 320 && heightDp >= 165 -> configuredCount.coerceIn(1, 2)
    widthDp >= 250 && heightDp >= 125 -> 1
    else -> 0
}

data class ScheduleConflict(
    val date: LocalDate,
    val first: String,
    val second: String,
    val start: LocalTime,
    val end: LocalTime,
)

object ScheduleConflictValidator {
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun findConflicts(
        week: Map<DayOfWeek, List<Lesson>>,
        events: List<CustomEvent>,
        dailySchedules: List<DailySchedule>,
    ): List<ScheduleConflict> {
        val sampleMonday = LocalDate.of(2026, 2, 2)
        val dates = (0..13).map { sampleMonday.plusDays(it.toLong()) }.toMutableSet()
        dates += events.mapNotNull { it.date }
        dates += dailySchedules.map { it.date }
        events.filter { it.repeatFrequency != EventRepeatFrequency.ONCE }.forEach { event ->
            val start = event.repeatFrom ?: event.date ?: sampleMonday
            val horizonDays = if (event.repeatFrequency == EventRepeatFrequency.MONTHLY) 400L else 13L
            val firstWindowEnd = start.plusDays(horizonDays)
            val windows = mutableSetOf(start to firstWindowEnd)
            event.excludedDates.maxOrNull()
                ?.takeIf { it.isAfter(firstWindowEnd) }
                ?.let { exclusionEnd ->
                    val afterExclusions = exclusionEnd.plusDays(1)
                    windows += afterExclusions to afterExclusions.plusDays(horizonDays)
                }
            event.repeatUntil
                ?.takeIf { it.isAfter(firstWindowEnd) }
                ?.let { until ->
                    windows += until.minusDays(horizonDays) to until
                }
            windows.forEach { (windowStart, windowEnd) ->
                val lastDate = event.repeatUntil?.let { minOf(it, windowEnd) } ?: windowEnd
                var candidate = maxOf(start, windowStart)
                while (!candidate.isAfter(lastDate)) {
                    if (event.occursOn(candidate)) dates += candidate
                    candidate = candidate.plusDays(1)
                }
            }
        }
        val changesByDate = dailySchedules.associateBy { it.date }
        val conflicts = mutableListOf<ScheduleConflict>()

        dates.sorted().forEach { date ->
            val regular = if (SchoolCalendar.isSchoolDay(date)) {
                week[date.dayOfWeek].orEmpty()
            } else {
                emptyList()
            }
            val changes = changesByDate[date]?.slots?.associateBy { it.number }.orEmpty()
            val entries = regular.mapIndexedNotNull { index, lesson ->
                when (val change = changes[index + 1]) {
                    null -> lesson
                    else -> change.subject?.let { lesson.copy(subject = it) }
                }
            } + events.filter { it.occursOn(date) }.map { it.toLesson() }

            entries.forEachIndexed { index, first ->
                for (otherIndex in index + 1 until entries.size) {
                    val second = entries[otherIndex]
                    val start = maxOf(first.start, second.start)
                    val end = minOf(first.end, second.end)
                    if (start < end) {
                        conflicts += ScheduleConflict(
                            date = date,
                            first = first.displayName,
                            second = second.displayName,
                            start = start,
                            end = end,
                        )
                    }
                }
            }
        }
        return conflicts.distinct()
    }

    fun describe(conflicts: List<ScheduleConflict>): String =
        conflicts.take(5).joinToString("\n") { conflict ->
            "${conflict.date.format(dateFormat)} · ${formatTime(conflict.start)}–${formatTime(conflict.end)}: " +
                "${conflict.first} и ${conflict.second}"
        } + if (conflicts.size > 5) "\n…и ещё ${conflicts.size - 5}" else ""
}

data class DailyScheduleParseResult(
    val schedule: DailySchedule?,
    val errors: List<String>,
)

object DailyScheduleParser {
    private val headerRegex = Regex("""^(.+?)\s+(\d{2}\.\d{2}\.\d{2})$""")
    private val lessonRegex = Regex("""^(\d+)\.\s*(.+)$""")
    private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yy")
    private val dayNames = mapOf(
        "понедельник" to DayOfWeek.MONDAY, "пн" to DayOfWeek.MONDAY,
        "вторник" to DayOfWeek.TUESDAY, "вт" to DayOfWeek.TUESDAY,
        "среда" to DayOfWeek.WEDNESDAY, "ср" to DayOfWeek.WEDNESDAY,
        "четверг" to DayOfWeek.THURSDAY, "чт" to DayOfWeek.THURSDAY,
        "пятница" to DayOfWeek.FRIDAY, "пт" to DayOfWeek.FRIDAY,
        "суббота" to DayOfWeek.SATURDAY, "сб" to DayOfWeek.SATURDAY,
        "воскресенье" to DayOfWeek.SUNDAY, "вс" to DayOfWeek.SUNDAY,
    )

    fun parse(text: String, week: Map<DayOfWeek, List<Lesson>>): DailyScheduleParseResult {
        val lines = text.removePrefix(0xFEFF.toChar().toString()).lines()
        val errors = mutableListOf<String>()
        val headerIndex = lines.indexOfFirst { it.isNotBlank() }
        if (headerIndex < 0) return DailyScheduleParseResult(null, listOf("Добавь заголовок дня и даты."))

        val header = headerRegex.matchEntire(lines[headerIndex].trim())
        if (header == null) return DailyScheduleParseResult(null, listOf("Заголовок должен быть в формате «Среда 02.12.26»."))
        val weekday = dayNames[header.groupValues[1].trim().lowercase()]
        if (weekday == null) return DailyScheduleParseResult(null, listOf("Не удалось распознать день недели в заголовке."))
        val date = try {
            LocalDate.parse(header.groupValues[2], dateFormatter)
        } catch (_: DateTimeParseException) {
            return DailyScheduleParseResult(null, listOf("Некорректная дата в заголовке."))
        }
        if (date.dayOfWeek != weekday) {
            return DailyScheduleParseResult(null, listOf("День недели не совпадает с датой ${date.format(dateFormatter)}."))
        }
        val dayLessons = week[weekday].orEmpty().sortedBy { it.start }

        val slots = mutableListOf<DailySlot>()
        val seen = mutableSetOf<Int>()
        for (index in headerIndex + 1 until lines.size) {
            val line = lines[index].trim()
            if (line.isEmpty()) continue
            val match = lessonRegex.matchEntire(line)
            if (match == null) {
                errors += "Строка ${index + 1}: ожидается номер урока и предмет, например «1. Математика»."
                continue
            }
            val number = match.groupValues[1].toIntOrNull()
            val subject = match.groupValues[2].trim()
            if (number == null || number !in 1..dayLessons.size) {
                errors += "Строка ${index + 1}: для этого дня нет урока с таким номером."
                continue
            }
            if (!seen.add(number)) {
                errors += "Строка ${index + 1}: номер урока $number повторяется."
                continue
            }
            val time = dayLessons[number - 1]
            slots += DailySlot(number, time.start, time.end, subject.takeUnless { it.equals("нет", true) })
        }
        if (slots.isEmpty() && errors.isEmpty()) errors += "Не найдено ни одного пронумерованного урока."
        if (errors.isNotEmpty()) return DailyScheduleParseResult(null, errors)
        return DailyScheduleParseResult(DailySchedule(date, slots.sortedBy { it.number }), emptyList())
    }

    fun parse(text: String, scheduleText: String): DailyScheduleParseResult =
        parse(text, ScheduleParser.parse(scheduleText).week)
}

/** Расписание недели + пользовательские события. Вся логика «что сейчас / что дальше». */
class Planner(
    private val week: Map<DayOfWeek, List<Lesson>>,
    private val events: List<CustomEvent>,
    private val dailySchedules: List<DailySchedule> = emptyList(),
) {
    private val dailySchedulesByDate = dailySchedules.associateBy { it.date }

    /** Типовая неделя без пользовательских событий. */
    fun weekLessons(day: DayOfWeek): List<Lesson> = week[day] ?: emptyList()

    fun lessonsOn(date: LocalDate): List<Lesson> {
        val regular = if (SchoolCalendar.isSchoolDay(date)) {
            week[date.dayOfWeek].orEmpty()
        } else {
            emptyList()
        }
        val changes = dailySchedulesByDate[date]
            ?.slots
            ?.associateBy { it.number }
            .orEmpty()
        val lessons = regular.mapIndexedNotNull { index, lesson ->
            when (val change = changes[index + 1]) {
                null -> lesson
                else -> change.subject?.let { lesson.copy(subject = it) }
            }
        }
        val extra = events.filter { it.occursOn(date) }.map { it.toLesson() }
        return (lessons + extra).sortedBy { it.start }
    }

    fun compute(now: LocalDateTime): ScheduleState {
        val today = now.toLocalDate()
        val time = now.toLocalTime()
        val todays = lessonsOn(today)
        val regularLessonsToday = todays.filterNot { it.isEvent }
        val todayHoliday = SchoolCalendar.breakOn(today)
        val todayReason = when {
            todayHoliday != null -> TodayReason.HOLIDAY
            today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY ->
                TodayReason.WEEKEND
            regularLessonsToday.isEmpty() -> TodayReason.NO_LESSONS
            !time.isBefore(regularLessonsToday.maxOf { it.end }) -> TodayReason.LESSONS_FINISHED
            else -> null
        }

        val current = todays.firstOrNull { time >= it.start && time < it.end }
        if (current != null) {
            val later = todays.dropWhile { it != current }.drop(1).take(2)
            val end = today.atTime(current.end)
            return ScheduleState(
                current,
                true,
                "Сегодня",
                later,
                remainingMinutes = minutesRemaining(now, end),
                phaseEnd = end,
                todayReason = todayReason,
                todayHolidayName = todayHoliday?.name,
            )
        }

        val todayChanges = if (SchoolCalendar.isSchoolDay(today)) dailySchedulesByDate[today] else null
        val emptyCurrentSlot = todayChanges?.slots
            ?.firstOrNull { it.subject == null && time >= it.start && time < it.end }
        if (emptyCurrentSlot != null) {
            val laterToday = todays.filter { it.start >= emptyCurrentSlot.end }
            val later = if (laterToday.isNotEmpty()) {
                laterToday.take(2)
            } else {
                (1L..7L).asSequence()
                    .map { today.plusDays(it) }
                    .map { lessonsOn(it) }
                    .firstOrNull { it.isNotEmpty() }
                    ?.take(2)
                    .orEmpty()
            }
            return ScheduleState(
                Lesson("Урока нет", emptyCurrentSlot.start, emptyCurrentSlot.end),
                true,
                "Сегодня",
                later,
                primaryIsNoLesson = true,
                remainingMinutes = minutesRemaining(now, today.atTime(emptyCurrentSlot.end)),
                phaseEnd = today.atTime(emptyCurrentSlot.end),
                todayReason = todayReason,
                todayHolidayName = todayHoliday?.name,
            )
        }

        for (offset in 0..7) {
            val day = today.plusDays(offset.toLong())
            val lessons = lessonsOn(day)
            val first = if (offset == 0) {
                lessons.firstOrNull { it.start > time }
            } else {
                lessons.firstOrNull()
            }
            if (first != null) {
                if (offset == 0) {
                    val periods = todays.map { it.start to it.end } +
                        todayChanges?.slots.orEmpty()
                            .filter { it.subject == null }
                            .map { it.start to it.end }
                    val previousEnd = periods.map { it.second }
                        .map(today::atTime)
                        .filter { !it.isAfter(now) }
                        .maxOrNull()
                    val nextPeriodStart = periods.map { it.first }
                        .map(today::atTime)
                        .filter { it.isAfter(now) }
                        .minOrNull()
                    if (previousEnd != null && nextPeriodStart != null && previousEnd.isBefore(nextPeriodStart)) {
                        val nextLesson = todays.firstOrNull {
                            !today.atTime(it.start).isBefore(nextPeriodStart)
                        } ?: first
                        return ScheduleState(
                            nextLesson,
                            false,
                            "Сегодня",
                            lessons.dropWhile { it != nextLesson }.drop(1).take(2),
                            isBreak = true,
                            phaseDurationMinutes = Duration.between(previousEnd, nextPeriodStart).toMinutes(),
                            remainingMinutes = minutesRemaining(now, nextPeriodStart),
                            phaseEnd = nextPeriodStart,
                            todayReason = todayReason,
                            todayHolidayName = todayHoliday?.name,
                        )
                    }
                }
                val later = lessons.dropWhile { it != first }.drop(1).take(2)
                return ScheduleState(
                    first,
                    false,
                    dayLabel(offset, day.dayOfWeek),
                    later,
                    todayReason = todayReason,
                    todayHolidayName = todayHoliday?.name,
                )
            }
        }
        return ScheduleState(
            null,
            false,
            "",
            emptyList(),
            todayReason = todayReason,
            todayHolidayName = todayHoliday?.name,
        )
    }

    /**
     * Ближайший момент, когда содержимое виджета может измениться:
     * начало или конец записи сегодня, либо полночь (меняется подпись «Завтра» -> «Сегодня»).
     */
    fun nextRefresh(now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate()
        val midnight = today.plusDays(1).atStartOfDay()
        val todayChanges = if (SchoolCalendar.isSchoolDay(today)) dailySchedulesByDate[today] else null
        val boundaries = (
            lessonsOn(today).flatMap { listOf(it.start, it.end) } +
                todayChanges?.slots.orEmpty().flatMap { listOf(it.start, it.end) }
            ).map { today.atTime(it) }
            .filter { it.isAfter(now) }
        return (boundaries + midnight)
            .reduce { a, b -> if (a.isBefore(b)) a else b }
    }

    private fun minutesRemaining(now: LocalDateTime, end: LocalDateTime): Long {
        val seconds = Duration.between(now, end).seconds.coerceAtLeast(0)
        return (seconds + 59) / 60
    }

    private fun dayLabel(offset: Int, day: DayOfWeek): String = when {
        offset == 0 -> "Сегодня"
        offset == 1 -> "Завтра"
        else -> when (day) {
            DayOfWeek.MONDAY -> "В понедельник"
            DayOfWeek.TUESDAY -> "Во вторник"
            DayOfWeek.WEDNESDAY -> "В среду"
            DayOfWeek.THURSDAY -> "В четверг"
            DayOfWeek.FRIDAY -> "В пятницу"
            DayOfWeek.SATURDAY -> "В субботу"
            DayOfWeek.SUNDAY -> "В воскресенье"
        }
    }
}

data class ParseResult(
    val week: Map<DayOfWeek, List<Lesson>>,
    val errors: List<String>,
) {
    val lessonCount: Int get() = week.values.sumOf { it.size }
}

/**
 * Разбор расписания из текста.
 *
 * Формат: строка с названием дня (Понедельник ... Воскресенье, либо Пн ... Вс),
 * ниже строки вида «8:00-8:40 — Предмет». Разделитель между временем и предметом:
 * тире любого вида, двоеточие или просто пробел. Строки до первого названия дня
 * (например, заголовок «Расписание») игнорируются. Пустые строки игнорируются.
 */
object ScheduleParser {

    private val dayNames: Map<String, DayOfWeek> = mapOf(
        "понедельник" to DayOfWeek.MONDAY, "пн" to DayOfWeek.MONDAY,
        "вторник" to DayOfWeek.TUESDAY, "вт" to DayOfWeek.TUESDAY,
        "среда" to DayOfWeek.WEDNESDAY, "ср" to DayOfWeek.WEDNESDAY,
        "четверг" to DayOfWeek.THURSDAY, "чт" to DayOfWeek.THURSDAY,
        "пятница" to DayOfWeek.FRIDAY, "пт" to DayOfWeek.FRIDAY,
        "суббота" to DayOfWeek.SATURDAY, "сб" to DayOfWeek.SATURDAY,
        "воскресенье" to DayOfWeek.SUNDAY, "вс" to DayOfWeek.SUNDAY,
    )

    private val lessonRe = Regex(
        """^(\d{1,2})[:.](\d{2})\s*[-\u2013\u2014]\s*(\d{1,2})[:.](\d{2})\s*[-\u2013\u2014:]?\s*(.+)$"""
    )

    fun parse(text: String): ParseResult {
        val week = mutableMapOf<DayOfWeek, MutableList<Lesson>>()
        val errors = mutableListOf<String>()
        var day: DayOfWeek? = null

        for ((index, raw) in text.removePrefix(0xFEFF.toChar().toString()).lines().withIndex()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val lineNo = index + 1

            val header = dayNames[line.trimEnd(':', '.').trim().lowercase()]
            if (header != null) {
                day = header
                continue
            }

            val m = lessonRe.matchEntire(line)
            if (m == null) {
                if (day != null) errors += "Строка $lineNo: не распознана «$line»"
                continue
            }
            if (day == null) {
                errors += "Строка $lineNo: урок раньше названия дня"
                continue
            }

            val sh = m.groupValues[1].toInt()
            val sm = m.groupValues[2].toInt()
            val eh = m.groupValues[3].toInt()
            val em = m.groupValues[4].toInt()
            if (sh > 23 || eh > 23 || sm > 59 || em > 59) {
                errors += "Строка $lineNo: некорректное время «$line»"
                continue
            }
            val start = LocalTime.of(sh, sm)
            val end = LocalTime.of(eh, em)
            if (!end.isAfter(start)) {
                errors += "Строка $lineNo: конец не позже начала «$line»"
                continue
            }
            week.getOrPut(day) { mutableListOf() }.add(Lesson(m.groupValues[5].trim(), start, end))
        }

        val sorted = week.mapValues { (_, lessons) -> lessons.sortedBy { it.start } }
        return ParseResult(sorted, errors)
    }
}

object Schedule {
    /** Расписание по умолчанию (то же, что пользователь вставляет в приложении). */
    val DEFAULT_TEXT: String = """
        Расписание
        Понедельник
        8:00-8:40 — Разговоры о важном
        9:00-9:40 — Английский
        10:00-10:40 — Алгебра
        11:00-11:40 — ОБЗР
        11:55-12:35 — Русский язык
        12:45-13:25 — География
        13:35-14:15 — Физкультура
        Вторник
        8:00-8:40 — Биология
        8:55-9:35 — Физика
        9:55-10:35 — Труд
        10:55-11:35 — История
        11:50-12:30 — Химия
        12:40-13:20 — Геометрия
        13:30-14:10 — Русский язык
        Среда
        8:00-8:40 — Алгебра
        8:55-9:35 — Физика
        9:55-10:35 — Обществознание
        10:55-11:35 — Литература
        11:50-12:30 — Физкультура
        12:40-13:20 — География
        13:30-14:10 — Английский
        Четверг
        8:45-9:25 — Алгебра
        9:45-10:25 — Английский
        10:45-11:25 — Литература
        11:40-12:20 — История
        12:35-13:15 — Химия
        13:25-14:05 — Физкультура
        Пятница
        8:00-8:40 — Информатика
        8:55-9:35 — Биология
        9:55-10:35 — Физика
        10:55-11:35 — Русский язык
        11:50-12:30 — Литература
        12:40-13:20 — Геометрия
        13:30-14:10 — Вероятность и статистика
    """.trimIndent()
}
