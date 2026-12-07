package ru.lessonwidget

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID
import java.util.Locale

data class Lesson(
    val subject: String,
    val start: LocalTime,
    val end: LocalTime,
    val isEvent: Boolean = false,
    val isNumberedLesson: Boolean = true,
    val lessonNumber: Int? = null,
    val id: String = "",
    val room: String? = null,
    val status: LessonStatus = LessonStatus.SCHEDULED,
    val source: EventSource = EventSource.MANUAL,
    val externalId: String? = null,
    val profileId: Int? = null,
    val teacherNames: List<String> = emptyList(),
    val lessonTheme: String = "",
    val subjectId: Int? = null,
    val assignmentIds: List<Int> = emptyList(),
    val syncedAtMillis: Long? = null,
    val userModified: Boolean = false,
) {
    val timeRange: String get() = "${formatTime(start)} – ${formatTime(end)}"
    val displayName: String
        get() = when {
            isEvent -> "★ $subject"
            subject.isNotBlank() -> subject
            lessonNumber != null -> "Урок $lessonNumber"
            else -> ""
        }
}

enum class LessonStatus {
    SCHEDULED,
    REPLACED,
    CANCELLED,
}

data class LessonDetails(
    val id: String,
    val room: String? = null,
    val status: LessonStatus = LessonStatus.SCHEDULED,
    val lessonNumber: Int? = null,
)

private fun stableLessonId(classId: String, day: DayOfWeek, index: Int, subject: String): String =
    UUID.nameUUIDFromBytes("$classId:${day.name}:$index:$subject".toByteArray()).toString()

data class SchoolClass(
    val id: String,
    val name: String,
    val grade: Int,
)

data class ClassScheduleData(
    val schoolClass: SchoolClass,
    val plan: LocalSchedulePlan,
    val events: List<CustomEvent>,
    val dailySchedules: List<DailySchedule>,
) {
    fun validationError(): String? {
        if (plan.classId != schoolClass.id) return "Расписание не соответствует выбранному классу."
        plan.validationError()?.let { return it }
        events.firstOrNull { it.validationError() != null }?.let { return it.validationError() }
        dailySchedules.firstOrNull { it.validationError() != null }?.let { return it.validationError() }
        if (dailySchedules.map { it.date }.distinct().size != dailySchedules.size) {
            return "Для одного класса нельзя сохранить несколько изменений на одну дату."
        }
        return null
    }
}

object SchoolClasses {
    const val LEGACY_CLASS_ID = "grade-9a"

    val initial = listOf(
        SchoolClass("grade-5a", "5А", 5),
        SchoolClass("grade-5b", "5Б", 5),
        SchoolClass("grade-6a", "6А", 6),
        SchoolClass("grade-6b", "6Б", 6),
        SchoolClass("grade-7a", "7А", 7),
        SchoolClass("grade-7b", "7Б", 7),
        SchoolClass("grade-8a", "8А", 8),
        SchoolClass("grade-8b", "8Б", 8),
        SchoolClass("grade-8v", "8В", 8),
        SchoolClass("grade-9a", "9А", 9),
        SchoolClass("grade-9b", "9Б", 9),
        SchoolClass("grade-10", "10", 10),
        SchoolClass("grade-11", "11", 11),
    )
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
    val source: EventSource = EventSource.MANUAL,
    val externalId: String? = null,
    val profileId: Int? = null,
    val syncedAtMillis: Long? = null,
    val teacherNames: List<String> = emptyList(),
    val lessonTheme: String = "",
    val subjectId: Int? = null,
    val assignmentIds: List<Int> = emptyList(),
    val lessonNumber: Int? = null,
    val userModified: Boolean = false,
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
        val legacyWeekly = repeatFrequency == EventRepeatFrequency.WEEKLY && weekday != null
        if (repeatFrequency != EventRepeatFrequency.ONCE && firstDate == null && !legacyWeekly) {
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

    fun toLesson() = Lesson(
        subject = title,
        start = start,
        end = end,
        isEvent = source == EventSource.MANUAL,
        isNumberedLesson = source == EventSource.MANUAL || lessonNumber != null,
        lessonNumber = lessonNumber,
        id = id,
        source = source,
        externalId = externalId,
        profileId = profileId,
        teacherNames = teacherNames,
        lessonTheme = lessonTheme,
        subjectId = subjectId,
        assignmentIds = assignmentIds,
        syncedAtMillis = syncedAtMillis,
        userModified = userModified,
    )
}

enum class EventRepeatFrequency {
    ONCE,
    DAILY,
    WEEKLY,
    MONTHLY,
}

enum class EventSource {
    MANUAL,
    NETSCHOOL,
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
    val isLunchBreak: Boolean = false,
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

fun durationLabel(minutes: Long): String {
    val duration = minutes.coerceAtLeast(0)
    if (duration < 60) return minutesLabel(duration)

    fun unitLabel(value: Long, one: String, few: String, many: String): String {
        val remainder100 = value % 100
        val remainder10 = value % 10
        val unit = when {
            remainder100 in 11L..14L -> many
            remainder10 == 1L -> one
            remainder10 in 2L..4L -> few
            else -> many
        }
        return "$value $unit"
    }

    val hours = duration / 60
    val remainingMinutes = duration % 60
    if (duration < 24 * 60) {
        return buildList {
            add(unitLabel(hours, "час", "часа", "часов"))
            if (remainingMinutes > 0) add(minutesLabel(remainingMinutes))
        }.joinToString(" ")
    }

    val days = duration / (24 * 60)
    val remainingHours = (duration % (24 * 60)) / 60
    return buildList {
        add(unitLabel(days, "день", "дня", "дней"))
        if (remainingHours > 0) add(unitLabel(remainingHours, "час", "часа", "часов"))
    }.joinToString(" ")
}

data class DailySlot(
    val number: Int,
    val start: LocalTime,
    val end: LocalTime,
    val subject: String?,
    val room: String? = null,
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
        return null
    }
}

data class LessonBell(
    val start: LocalTime,
    val end: LocalTime,
    val isNumberedLesson: Boolean = true,
)

fun LessonBell.shift(minutes: Long) = copy(
    start = start.plusMinutes(minutes),
    end = end.plusMinutes(minutes),
)

data class BellSchedule(
    val id: String,
    val name: String,
    val bells: List<LessonBell>,
) {
    fun validationError(): String? {
        if (id.isBlank()) return "У расписания звонков отсутствует идентификатор."
        if (name.isBlank()) return "У расписания звонков должно быть название."
        if (bells.isEmpty()) return "Добавь хотя бы один урок в расписание «$name»."
        bells.forEachIndexed { index, bell ->
            if (!bell.end.isAfter(bell.start)) {
                return "Окончание урока ${index + 1} должно быть позже начала."
            }
            if (index > 0 && bell.start.isBefore(bells[index - 1].end)) {
                return "Урок ${index + 1} пересекается с предыдущим интервалом."
            }
        }
        return null
    }
}

data class LocalSchedulePlan(
    val schedules: List<BellSchedule>,
    val defaultScheduleId: String,
    val weekdayScheduleIds: Map<DayOfWeek, String>,
    val dateScheduleIds: Map<LocalDate, String>,
    val subjectsByDay: Map<DayOfWeek, List<String>>,
    val lessonDetailsByDay: Map<DayOfWeek, List<LessonDetails>> = emptyMap(),
    val classId: String = "legacy",
) {
    fun validationError(): String? {
        if (schedules.isEmpty()) return "Добавь хотя бы одно расписание звонков."
        if (schedules.map { it.id }.distinct().size != schedules.size) {
            return "Идентификаторы расписаний звонков должны быть уникальными."
        }
        if (schedules.map { it.name.trim().lowercase() }.distinct().size != schedules.size) {
            return "Названия расписаний звонков должны быть уникальными."
        }
        val default = schedules.firstOrNull { it.id == defaultScheduleId }
            ?: return "Выбранное расписание по умолчанию отсутствует."
        schedules.forEach { schedule ->
            schedule.validationError()?.let { return it }
        }
        if (weekdayScheduleIds.values.any { id -> schedules.none { it.id == id } } ||
            dateScheduleIds.values.any { id -> schedules.none { it.id == id } }
        ) {
            return "Для дня недели или даты выбрано удалённое расписание."
        }
        val lessonDetails = lessonDetailsByDay.values.flatten()
        lessonDetails.firstOrNull {
            it.id.isBlank() || it.lessonNumber?.let { number -> number < 1 } == true
        }?.let {
            return "У каждого урока должен быть идентификатор и корректный номер."
        }
        if (lessonDetails.map(LessonDetails::id).distinct().size != lessonDetails.size) {
            return "Идентификаторы уроков должны быть уникальными."
        }
        if (default.bells.isEmpty()) return "Расписание по умолчанию должно содержать хотя бы один урок."
        return null
    }

    fun scheduleFor(date: LocalDate): BellSchedule {
        val id = dateScheduleIds[date] ?: weekdayScheduleIds[date.dayOfWeek] ?: defaultScheduleId
        return schedules.firstOrNull { it.id == id }
            ?: schedules.first { it.id == defaultScheduleId }
    }

    fun lessonsFor(date: LocalDate): List<Lesson> {
        if (!SchoolCalendar.isSchoolDay(date)) return emptyList()
        val daySubjects = subjectsByDay[date.dayOfWeek] ?: return emptyList()
        val schedule = scheduleFor(date)
        val subjects = daySubjects
        val details = lessonDetailsByDay[date.dayOfWeek].orEmpty()
        var lessonNumber = 0
        return schedule.bells.mapIndexed { index, bell ->
            if (bell.isNumberedLesson) lessonNumber++
            val detail = details.getOrNull(index)
            Lesson(
                subject = subjects.getOrNull(index).orEmpty(),
                start = bell.start,
                end = bell.end,
                isNumberedLesson = bell.isNumberedLesson,
                lessonNumber = detail?.lessonNumber ?: lessonNumber.takeIf { bell.isNumberedLesson },
                id = detail?.id ?: stableLessonId(
                    classId,
                    date.dayOfWeek,
                    index,
                    subjects.getOrNull(index).orEmpty(),
                ),
                room = detail?.room,
                status = detail?.status ?: LessonStatus.SCHEDULED,
            )
        }.filter {
            it.subject.isNotBlank() ||
                it.status == LessonStatus.CANCELLED ||
                it.isNumberedLesson
        }
    }

    fun weekLessons(day: DayOfWeek): List<Lesson> =
        lessonsFor(LocalDate.of(2024, 1, 1).with(day))

    fun toLegacyText(): String = buildString {
        DayOfWeek.entries.forEach { day ->
            val lessons = weekLessons(day)
            if (lessons.isEmpty()) return@forEach
            appendLine(day.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.forLanguageTag("ru"))
                .replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("ru")) })
            lessons.forEach { lesson ->
                val subject = if (
                    lesson.status == LessonStatus.CANCELLED && lesson.subject.isBlank()
                ) {
                    ""
                } else {
                    when {
                        lesson.isNumberedLesson -> lesson.subject.ifBlank { "Урок ${lesson.lessonNumber}" }
                        lesson.subject.equals("Линейка", ignoreCase = true) -> lesson.subject
                        lesson.subject.startsWith("0.") -> lesson.subject
                        else -> "0. ${lesson.subject.ifBlank { "Урок" }}"
                    }
                }
                val status = when (lesson.status) {
                    LessonStatus.SCHEDULED -> ""
                    LessonStatus.REPLACED -> " [Заменён]"
                    LessonStatus.CANCELLED -> " [Отменён]"
                }
                val number = lesson.lessonNumber?.takeIf { lesson.isNumberedLesson }
                    ?.let { " [№$it]" }.orEmpty()
                val room = lesson.room?.takeIf(String::isNotBlank)?.let { " — Кабинет $it" }.orEmpty()
                appendLine("${formatTime(lesson.start)}-${formatTime(lesson.end)} — $subject$number$status$room")
            }
        }
    }.trimEnd()

    companion object {
        fun fromWeek(
            week: Map<DayOfWeek, List<Lesson>>,
            classId: String = "legacy",
        ): LocalSchedulePlan {
            val profilesBySignature = linkedMapOf<List<LessonBell>, BellSchedule>()
            val weekdayScheduleIds = mutableMapOf<DayOfWeek, String>()
            val subjectsByDay = mutableMapOf<DayOfWeek, List<String>>()
            val lessonDetailsByDay = mutableMapOf<DayOfWeek, List<LessonDetails>>()
            val russian = java.util.Locale.forLanguageTag("ru")

            DayOfWeek.entries.forEach { day ->
                val lessons = week[day].orEmpty().sortedBy { it.start }
                if (lessons.isEmpty()) return@forEach
                val bells = lessons.map { LessonBell(it.start, it.end, it.isNumberedLesson) }
                val profile = profilesBySignature.getOrPut(bells) {
                    val id = java.util.UUID.randomUUID().toString()
                    val name = day.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, russian)
                        .replaceFirstChar { it.titlecase(russian) }
                    BellSchedule(id, name, bells)
                }
                weekdayScheduleIds[day] = profile.id
                subjectsByDay[day] = lessons.map { it.subject }
                lessonDetailsByDay[day] = lessons.mapIndexed { index, lesson ->
                    LessonDetails(
                        id = lesson.id.ifBlank {
                            UUID.nameUUIDFromBytes(
                                "$classId:${day.name}:$index:${lesson.start}:${lesson.end}".toByteArray(),
                            ).toString()
                        },
                        room = lesson.room,
                        status = lesson.status,
                        lessonNumber = lesson.lessonNumber,
                    )
                }
            }

            val schedules = profilesBySignature.values.toList()
            val default = schedules.firstOrNull()
                ?: BellSchedule(
                    id = java.util.UUID.randomUUID().toString(),
                    name = "Обычное",
                    bells = emptyList(),
                )
            return LocalSchedulePlan(
                schedules = schedules.ifEmpty { listOf(default) },
                defaultScheduleId = default.id,
                weekdayScheduleIds = weekdayScheduleIds,
                dateScheduleIds = emptyMap(),
                subjectsByDay = subjectsByDay,
                lessonDetailsByDay = lessonDetailsByDay,
                classId = classId,
            )
        }
    }
}

fun LocalSchedulePlan.independentCopyForClass(classId: String): LocalSchedulePlan = copy(
    schedules = schedules.map { it.copy(bells = it.bells.toList()) },
    weekdayScheduleIds = weekdayScheduleIds.toMap(),
    dateScheduleIds = dateScheduleIds.toMap(),
    subjectsByDay = subjectsByDay.mapValues { (_, subjects) -> subjects.toList() },
    lessonDetailsByDay = lessonDetailsByDay.mapValues { (_, details) ->
        details.map { it.copy(id = UUID.randomUUID().toString()) }
    },
    classId = classId,
)

fun LocalSchedulePlan.withStandardZeroLessons(classId: String): LocalSchedulePlan {
    val newSubjects = subjectsByDay.toMutableMap()
    val newDetails = lessonDetailsByDay.toMutableMap()
    val newSchedules = schedules.map { it.copy(bells = it.bells.toList()) }.toMutableList()
    val mondayId = weekdayScheduleIds[DayOfWeek.MONDAY]
    val tuesdayId = weekdayScheduleIds[DayOfWeek.TUESDAY]

    fun ensureDay(
        day: DayOfWeek,
        subjectsToAdd: List<String>,
        bellsToAdd: List<LessonBell>,
    ) {
        val scheduleId = if (day == DayOfWeek.MONDAY) mondayId else tuesdayId
        val schedule = newSchedules.firstOrNull { it.id == scheduleId } ?: return
        val oldSubjects = newSubjects[day].orEmpty()
        val subjectNames = subjectsToAdd.map { it.lowercase(Locale.forLanguageTag("ru")).replace(Regex("[0.]\\s*"), "") }
        val removeIndexes = oldSubjects.indices.filter { index ->
            val subject = oldSubjects[index].lowercase(Locale.forLanguageTag("ru"))
                .replace(Regex("""^0\.\s*"""), "")
            subjectNames.any { subject.contains(it) }
        }.toSet()
        val subjects = subjectsToAdd + oldSubjects.filterIndexed { index, _ -> index !in removeIndexes }

        val removeBellIndexes = if (removeIndexes.isNotEmpty()) removeIndexes.take(schedule.bells.size).toSet() else emptySet()
        val bells = bellsToAdd + schedule.bells.filterIndexed { index, _ -> index !in removeBellIndexes }

        val oldDetails = newDetails[day].orEmpty()
        val detailsToAdd = subjectsToAdd.indices.map { index ->
            LessonDetails(
                id = UUID.nameUUIDFromBytes("$classId:${day.name}:zero:$index".toByteArray()).toString(),
                lessonNumber = null,
                status = LessonStatus.SCHEDULED,
            )
        }
        val details = detailsToAdd + oldDetails.filterIndexed { index, _ -> index !in removeBellIndexes }

        newSubjects[day] = subjects
        newDetails[day] = details
        val scheduleIndex = newSchedules.indexOfFirst { it.id == schedule.id }
        if (scheduleIndex >= 0) {
            newSchedules[scheduleIndex] = schedule.copy(bells = bells)
        }
    }

    ensureDay(
        DayOfWeek.MONDAY,
        listOf("Линейка", "0. Разговоры о важном"),
        listOf(
            LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 10), false),
            LessonBell(LocalTime.of(8, 15), LocalTime.of(8, 45), false),
        ),
    )
    ensureDay(
        DayOfWeek.TUESDAY,
        listOf("0. Россия - мои горизонты"),
        listOf(LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 30), false)),
    )

    return copy(
        schedules = newSchedules,
        subjectsByDay = newSubjects,
        lessonDetailsByDay = newDetails,
        classId = classId,
    )
}

fun reorderSubjects(subjects: List<String>, fromIndex: Int, toIndex: Int): List<String> {
    require(fromIndex in subjects.indices && toIndex in subjects.indices) {
        "Subject positions are outside the list."
    }
    if (fromIndex == toIndex) return subjects
    return subjects.toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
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
            val numberedLessonNumbers = numberedLessonIndices(regular)
            val entries = regular.mapIndexedNotNull { index, lesson ->
                val lessonNumber = numberedLessonNumbers[index]
                    ?: return@mapIndexedNotNull lesson
                when (val change = changes[lessonNumber]) {
                    null -> lesson
                    else -> lesson.copy(
                        subject = change.subject ?: lesson.subject,
                        room = change.room ?: lesson.room,
                        status = if (change.subject == null) LessonStatus.CANCELLED else LessonStatus.REPLACED,
                    )
                }
            }.filter { it.status != LessonStatus.CANCELLED } +
                events.filter { it.occursOn(date) }.map { it.toLesson() }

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

    fun findLessonOrderIssues(week: Map<DayOfWeek, List<Lesson>>): List<String> =
        buildList {
            week.forEach { (day, lessons) ->
                val numbered = lessons.filter { it.isNumberedLesson }.sortedBy { it.start }
                val numbers = numbered.mapIndexed { index, lesson ->
                    lesson.lessonNumber ?: index + 1
                }
                val name = day.getDisplayName(
                    java.time.format.TextStyle.FULL_STANDALONE,
                    java.util.Locale.forLanguageTag("ru"),
                ).replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("ru")) }
                numbers.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { duplicate ->
                    add("$name: номер №$duplicate указан нескольким урокам.")
                }
                val issueIndex = numbers.zipWithNext().indexOfFirst { (first, second) -> second < first }
                if (issueIndex >= 0) {
                    add("$name: №${numbers[issueIndex]} идёт по времени перед №${numbers[issueIndex + 1]}.")
                }
            }
        }
}

data class ClassroomConflict(
    val room: String,
    val firstClass: String,
    val firstLesson: String,
    val secondClass: String,
    val secondLesson: String,
    val date: LocalDate,
    val start: LocalTime,
    val end: LocalTime,
)

object ClassScheduleConflictValidator {
    fun findRoomConflicts(schedules: List<ClassScheduleData>): List<ClassroomConflict> {
        val sampleMonday = LocalDate.of(2026, 2, 2)
        val dates = ((0L..13L).map(sampleMonday::plusDays) +
            schedules.flatMap { data ->
                data.dailySchedules.map { it.date } +
                    data.events.mapNotNull { it.date } +
                    data.events.mapNotNull { it.repeatFrom }
            }).distinct().sorted()
        val planners = schedules.associate { data ->
            data.schoolClass.id to Planner(
                DayOfWeek.entries.associateWith(data.plan::weekLessons),
                data.events,
                data.dailySchedules,
                data.plan,
            )
        }
        val conflicts = mutableListOf<ClassroomConflict>()
        val uniquePairs = mutableSetOf<String>()
        dates.forEach { date ->
            val entries = schedules.flatMap { data ->
                planners.getValue(data.schoolClass.id).lessonsOn(date)
                    .filter { it.status != LessonStatus.CANCELLED }
                    .mapNotNull { lesson ->
                        val rooms = lesson.room.orEmpty()
                            .split(Regex("[/,]"))
                            .map(String::trim)
                            .filter(String::isNotEmpty)
                            .associateBy(
                                keySelector = { it.uppercase(java.util.Locale.ROOT) },
                                valueTransform = { it },
                            )
                        if (rooms.isEmpty()) null else Triple(data.schoolClass, lesson, rooms)
                    }
            }
            entries.forEachIndexed { index, (firstClass, firstLesson, firstRooms) ->
                for (otherIndex in index + 1 until entries.size) {
                    val (secondClass, secondLesson, secondRooms) = entries[otherIndex]
                    if (firstClass.id == secondClass.id) continue
                    val start = maxOf(firstLesson.start, secondLesson.start)
                    val end = minOf(firstLesson.end, secondLesson.end)
                    if (start >= end) continue
                    firstRooms.keys.intersect(secondRooms.keys).forEach { roomKey ->
                        val conflict = ClassroomConflict(
                            room = firstRooms.getValue(roomKey),
                            firstClass = firstClass.name,
                            firstLesson = firstLesson.displayName,
                            secondClass = secondClass.name,
                            secondLesson = secondLesson.displayName,
                            date = date,
                            start = start,
                            end = end,
                        )
                        val pairKey = listOf(
                            conflict.room.uppercase(java.util.Locale.ROOT),
                            conflict.firstClass,
                            conflict.secondClass,
                            conflict.firstLesson,
                            conflict.secondLesson,
                            conflict.start.toString(),
                            conflict.end.toString(),
                        ).joinToString("|")
                        if (uniquePairs.add(pairKey)) conflicts += conflict
                    }
                }
            }
        }
        return conflicts.distinct()
    }

    fun describeRoomConflicts(conflicts: List<ClassroomConflict>): String =
        conflicts.take(8).joinToString("\n") { conflict ->
            "${conflict.firstClass}: ${conflict.firstLesson} · ${conflict.secondClass}: " +
                "${conflict.secondLesson} · кабинет ${conflict.room} · " +
                "${conflict.date} ${formatTime(conflict.start)}–${formatTime(conflict.end)}"
        } + if (conflicts.size > 8) "\n…и ещё ${conflicts.size - 8}" else ""
}

data class DailyScheduleParseResult(
    val schedule: DailySchedule?,
    val errors: List<String>,
)

object DailyScheduleParser {
    private val headerRegex = Regex("""^(.+?)\s+(\d{2}\.\d{2}\.\d{2})$""")
    private val lessonRegex = Regex("""^(\d+)\.\s*(.+)$""")
    private val roomSuffix = Regex("""^(.*?)\s*(?:-|–|—)?\s*кабинет\s+(.+)$""", RegexOption.IGNORE_CASE)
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
        val numberedLessons = week[weekday].orEmpty().sortedBy { it.start }
            .filter { it.isNumberedLesson }
        val dayLessons = numberedLessons.mapIndexed { index, lesson ->
            (lesson.lessonNumber ?: index + 1) to lesson
        }.toMap()
        if (dayLessons.size != numberedLessons.size) {
            return DailyScheduleParseResult(null, listOf("В обычном расписании повторяется номер урока."))
        }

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
            val (subject, room) = parseRoomSuffix(match.groupValues[2].trim(), roomSuffix)
            if (number == null || number !in dayLessons) {
                errors += "Строка ${index + 1}: для этого дня нет урока с таким номером."
                continue
            }
            if (!seen.add(number)) {
                errors += "Строка ${index + 1}: номер урока $number повторяется."
                continue
            }
            val time = dayLessons.getValue(number)
            slots += DailySlot(
                number,
                time.start,
                time.end,
                subject.takeUnless { it.equals("нет", true) },
                room,
            )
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
    private val localSchedulePlan: LocalSchedulePlan? = null,
) {
    private val dailySchedulesByDate = dailySchedules.associateBy { it.date }

    /** Типовая неделя без пользовательских событий. */
    fun weekLessons(day: DayOfWeek): List<Lesson> =
        localSchedulePlan?.weekLessons(day) ?: week[day].orEmpty()

    fun lessonsOn(date: LocalDate): List<Lesson> {
        val regular = localSchedulePlan?.lessonsFor(date) ?: if (SchoolCalendar.isSchoolDay(date)) {
            week[date.dayOfWeek].orEmpty()
        } else {
            emptyList()
        }
        val changes = dailySchedulesByDate[date]
            ?.slots
            ?.associateBy { it.number }
            .orEmpty()
        val numberedLessonNumbers = numberedLessonIndices(regular)
        val lessons = regular.mapIndexedNotNull { index, lesson ->
            val lessonNumber = numberedLessonNumbers[index]
                ?: return@mapIndexedNotNull lesson
            when (val change = changes[lessonNumber]) {
                null -> lesson
                else -> lesson.copy(
                    subject = change.subject ?: lesson.subject,
                    room = change.room ?: lesson.room,
                    status = if (change.subject == null) LessonStatus.CANCELLED else LessonStatus.REPLACED,
                )
            }
        }
        val extra = events.filter { it.occursOn(date) }.map { it.toLesson() }
        return (lessons.filter { it.status != LessonStatus.CANCELLED } + extra).sortedBy { it.start }
    }

    fun compute(now: LocalDateTime): ScheduleState {
        val today = now.toLocalDate()
        val time = now.toLocalTime()
        val todays = lessonsOn(today)
        val activeToday = todays.filter { it.status != LessonStatus.CANCELLED }
        val regularLessonsToday = activeToday.filterNot { it.isEvent }
        val todayHoliday = SchoolCalendar.breakOn(today)
        val todayReason = when {
            todayHoliday != null -> TodayReason.HOLIDAY
            today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY ->
                TodayReason.WEEKEND
            regularLessonsToday.isEmpty() -> TodayReason.NO_LESSONS
            !time.isBefore(regularLessonsToday.maxOf { it.end }) -> TodayReason.LESSONS_FINISHED
            else -> null
        }

        val chronologicalNext = activeToday
            .filter { it.start > time }
            .minByOrNull { it.start }
        if (chronologicalNext?.isEvent == true) {
            return ScheduleState(
                chronologicalNext,
                false,
                "Сегодня",
                activeToday
                    .dropWhile { it != chronologicalNext }
                    .drop(1)
                    .take(2),
                isBreak = activeToday
                    .filter { !it.isEvent && it.end <= chronologicalNext.start }
                    .isNotEmpty(),
                remainingMinutes = minutesRemaining(now, today.atTime(chronologicalNext.start)),
                phaseEnd = today.atTime(chronologicalNext.start),
                todayReason = todayReason,
                todayHolidayName = todayHoliday?.name,
            )
        }

        val current = activeToday.firstOrNull { time >= it.start && time < it.end }
        if (current != null) {
            val later = activeToday.dropWhile { it != current }.drop(1).take(2)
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
            val laterToday = activeToday.filter { it.start >= emptyCurrentSlot.end }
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

        val explicitLunch = when (today.dayOfWeek) {
            DayOfWeek.MONDAY -> time >= LocalTime.of(11, 40) && time < LocalTime.of(11, 55)
            DayOfWeek.THURSDAY -> time >= LocalTime.of(10, 25) && time < LocalTime.of(10, 45)
            else -> false
        }
        if (explicitLunch) {
            val nextLesson = activeToday.firstOrNull { it.start > time }
                ?: activeToday.firstOrNull()
            val end = when (today.dayOfWeek) {
                DayOfWeek.MONDAY -> LocalTime.of(11, 55)
                DayOfWeek.THURSDAY -> LocalTime.of(10, 45)
                else -> time
            }
            if (nextLesson != null) {
                return ScheduleState(
                    nextLesson,
                    false,
                    "Сегодня",
                    activeToday.dropWhile { it != nextLesson }.drop(1).take(2),
                    isBreak = true,
                    isLunchBreak = true,
                    remainingMinutes = minutesRemaining(now, today.atTime(end)),
                    phaseEnd = today.atTime(end),
                    todayReason = todayReason,
                    todayHolidayName = todayHoliday?.name,
                )
            }
        }

        for (offset in 0..7) {
            val day = today.plusDays(offset.toLong())
            val lessons = lessonsOn(day).filter { it.status != LessonStatus.CANCELLED }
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
                        val numberedPeriods = (
                            todays.filter { !it.isEvent && it.isNumberedLesson }.map { it.end } +
                                todayChanges?.slots.orEmpty()
                                    .filter { it.subject == null }
                                    .map { it.end }
                            ).sorted()
                        val numberedPeriodsBeforeBreak = numberedPeriods.count {
                            today.atTime(it) <= previousEnd
                        }
                        val lunchAfterLesson = if (
                            today.dayOfWeek == DayOfWeek.MONDAY ||
                            today.dayOfWeek == DayOfWeek.THURSDAY
                        ) {
                            3
                        } else {
                            4
                        }
                        return ScheduleState(
                            nextLesson,
                            false,
                            "Сегодня",
                            lessons.dropWhile { it != nextLesson }.drop(1).take(2),
                            isBreak = true,
                            isLunchBreak = numberedPeriodsBeforeBreak == lunchAfterLesson &&
                                numberedPeriods.getOrNull(lunchAfterLesson - 1)
                                    ?.let(today::atTime) == previousEnd &&
                                nextLesson.isNumberedLesson && !nextLesson.isEvent,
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
     * Ближайший момент обновления виджета: минутный тик при ожидании или занятии сегодня,
     * граница записи расписания либо полночь.
     */
    fun nextRefresh(now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate()
        val midnight = today.plusDays(1).atStartOfDay()
        val todayChanges = if (SchoolCalendar.isSchoolDay(today)) dailySchedulesByDate[today] else null
        val state = compute(now)
        val boundaries = (
            lessonsOn(today).filter { it.status != LessonStatus.CANCELLED }
                .flatMap { listOf(it.start, it.end) } +
                todayChanges?.slots.orEmpty().flatMap { listOf(it.start, it.end) }
            ).map { today.atTime(it) }
            .filter { it.isAfter(now) }
        val boundaryHit =
            lessonsOn(today).filter { it.status != LessonStatus.CANCELLED }
                .any { it.start == now.toLocalTime() || it.end == now.toLocalTime() } ||
                todayChanges?.slots.orEmpty().any {
                    it.start == now.toLocalTime() || it.end == now.toLocalTime()
                }
        val minuteBoundary = when {
            state.primaryIsCurrent || state.isBreak ||
                (state.primary != null && state.dayLabel == "Сегодня") ->
                now.withSecond(0).withNano(0).plusMinutes(1)
            boundaryHit -> now.plusMinutes(1)
            else -> null
        }
        return (boundaries + midnight + listOfNotNull(minuteBoundary))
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
        """^(\d{1,2})[:.](\d{2})\s*(?:-|–|—)\s*(\d{1,2})[:.](\d{2})\s*(?:-|–|—|:)?\s*(.+)$"""
    )
    private val roomSuffix = Regex("""^(.*?)\s*(?:-|–|—)?\s*кабинет\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val statusSuffix = Regex("""(?:^|\s+)\[(отменён|заменён)]$""", RegexOption.IGNORE_CASE)
    private val numberSuffix = Regex("""(?:^|\s+)\[№(\d+)]$""")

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
            val (subjectWithStatus, room) = parseRoomSuffix(m.groupValues[5].trim(), roomSuffix)
            val statusMatch = statusSuffix.find(subjectWithStatus)
            val subject = if (statusMatch == null) subjectWithStatus else {
                subjectWithStatus.removeRange(statusMatch.range).trim()
            }
            val status = when (statusMatch?.groupValues?.get(1)?.lowercase()) {
                "отменён" -> LessonStatus.CANCELLED
                "заменён" -> LessonStatus.REPLACED
                else -> LessonStatus.SCHEDULED
            }
            val numberMatch = numberSuffix.find(subject)
            val subjectWithoutNumber = if (numberMatch == null) subject else {
                subject.removeRange(numberMatch.range).trim()
            }
            val explicitLessonNumber = numberMatch?.groupValues?.get(1)?.toIntOrNull()
            if (numberMatch != null && (explicitLessonNumber == null || explicitLessonNumber < 1)) {
                errors += "Строка $lineNo: некорректный номер урока «$line»"
                continue
            }
            val isZeroLesson = subjectWithoutNumber.matches(Regex("""^0\.\s*.+$"""))
            week.getOrPut(day) { mutableListOf() }.add(
                Lesson(
                    subject = subjectWithoutNumber,
                    start = start,
                    end = end,
                    isNumberedLesson = !isZeroLesson &&
                        !subjectWithoutNumber.equals("Линейка", ignoreCase = true),
                    lessonNumber = explicitLessonNumber,
                    room = room,
                    status = status,
                ),
            )
        }

        val sorted = week.mapValues { (_, lessons) ->
            var lessonNumber = 0
            lessons.sortedBy { it.start }.map { lesson ->
                if (!lesson.isNumberedLesson) {
                    lesson
                } else {
                    lessonNumber++
                    lesson.copy(lessonNumber = lesson.lessonNumber ?: lessonNumber)
                }
            }
        }
        return ParseResult(sorted, errors)
    }
}

private fun parseRoomSuffix(value: String, regex: Regex): Pair<String, String?> {
    val match = regex.matchEntire(value) ?: return value to null
    val subject = match.groupValues[1].trim().trimEnd('-', '–', '—').trim()
    val room = match.groupValues[2].trim()
    return subject to room.takeIf(String::isNotBlank)
}

private fun numberedLessonIndices(lessons: List<Lesson>): Map<Int, Int> =
    lessons.indices
        .filter { lessons[it].isNumberedLesson }
        .mapIndexed { numberIndex, lessonIndex ->
            lessonIndex to (lessons[lessonIndex].lessonNumber ?: numberIndex + 1)
        }
        .toMap()

object Schedule {
    private data class BellTime(val start: LocalTime, val end: LocalTime)

    private val regularBellTimes = mapOf(
        DayOfWeek.TUESDAY to listOf(
            BellTime(LocalTime.of(8, 0), LocalTime.of(8, 40)),
            BellTime(LocalTime.of(8, 55), LocalTime.of(9, 35)),
            BellTime(LocalTime.of(9, 55), LocalTime.of(10, 35)),
            BellTime(LocalTime.of(10, 55), LocalTime.of(11, 35)),
            BellTime(LocalTime.of(11, 50), LocalTime.of(12, 30)),
            BellTime(LocalTime.of(12, 40), LocalTime.of(13, 20)),
            BellTime(LocalTime.of(13, 30), LocalTime.of(14, 10)),
        ),
        DayOfWeek.WEDNESDAY to listOf(
            BellTime(LocalTime.of(8, 0), LocalTime.of(8, 40)),
            BellTime(LocalTime.of(8, 55), LocalTime.of(9, 35)),
            BellTime(LocalTime.of(9, 55), LocalTime.of(10, 35)),
            BellTime(LocalTime.of(10, 55), LocalTime.of(11, 35)),
            BellTime(LocalTime.of(11, 50), LocalTime.of(12, 30)),
            BellTime(LocalTime.of(12, 40), LocalTime.of(13, 20)),
            BellTime(LocalTime.of(13, 30), LocalTime.of(14, 10)),
        ),
        DayOfWeek.FRIDAY to listOf(
            BellTime(LocalTime.of(8, 0), LocalTime.of(8, 40)),
            BellTime(LocalTime.of(8, 55), LocalTime.of(9, 35)),
            BellTime(LocalTime.of(9, 55), LocalTime.of(10, 35)),
            BellTime(LocalTime.of(10, 55), LocalTime.of(11, 35)),
            BellTime(LocalTime.of(11, 50), LocalTime.of(12, 30)),
            BellTime(LocalTime.of(12, 40), LocalTime.of(13, 20)),
            BellTime(LocalTime.of(13, 30), LocalTime.of(14, 10)),
        ),
    )

    private val mondayLineup = BellTime(LocalTime.of(8, 0), LocalTime.of(8, 10))
    private val mondayZeroLesson = BellTime(LocalTime.of(8, 15), LocalTime.of(8, 45))
    private val mondayBellTimes = listOf(
        BellTime(LocalTime.of(9, 0), LocalTime.of(9, 40)),
        BellTime(LocalTime.of(10, 0), LocalTime.of(10, 40)),
        BellTime(LocalTime.of(11, 0), LocalTime.of(11, 40)),
        BellTime(LocalTime.of(11, 55), LocalTime.of(12, 35)),
        BellTime(LocalTime.of(12, 45), LocalTime.of(13, 25)),
        BellTime(LocalTime.of(13, 35), LocalTime.of(14, 15)),
    )
    private val tuesdayZeroLesson = BellTime(LocalTime.of(8, 0), LocalTime.of(8, 30))
    private val tuesdayBellTimes = listOf(
        BellTime(LocalTime.of(8, 45), LocalTime.of(9, 25)),
        BellTime(LocalTime.of(9, 45), LocalTime.of(10, 25)),
        BellTime(LocalTime.of(10, 45), LocalTime.of(11, 25)),
        BellTime(LocalTime.of(11, 40), LocalTime.of(12, 20)),
        BellTime(LocalTime.of(12, 35), LocalTime.of(13, 15)),
        BellTime(LocalTime.of(13, 25), LocalTime.of(14, 5)),
        BellTime(LocalTime.of(14, 15), LocalTime.of(14, 55)),
    )
    private val thursdayZeroLesson = BellTime(LocalTime.of(8, 0), LocalTime.of(8, 30))
    private val thursdayBellTimes = listOf(
        BellTime(LocalTime.of(8, 45), LocalTime.of(9, 25)),
        BellTime(LocalTime.of(9, 45), LocalTime.of(10, 25)),
        BellTime(LocalTime.of(10, 45), LocalTime.of(11, 25)),
        BellTime(LocalTime.of(11, 40), LocalTime.of(12, 20)),
        BellTime(LocalTime.of(12, 35), LocalTime.of(13, 15)),
        BellTime(LocalTime.of(13, 25), LocalTime.of(14, 5)),
    )

    fun synchronizeBellTimes(text: String): String {
        val parsed = ScheduleParser.parse(text)
        if (parsed.errors.isNotEmpty() || parsed.lessonCount == 0) return text

        fun Lesson.at(time: BellTime): Lesson = copy(
            start = time.start,
            end = time.end,
        )

        fun isNamedAs(subject: String, expected: String): Boolean =
            subject.replaceFirst(Regex("""^0\.\s*"""), "")
                .trim()
                .equals(expected, ignoreCase = true)

        fun normalizedSubject(subject: String): String =
            if (subject.equals("Английский", ignoreCase = true) ||
                subject.equals("Английский язык", ignoreCase = true)
            ) {
                "Иностранный язык"
            } else {
                subject
            }

        val synchronizedWeek = mutableMapOf<DayOfWeek, List<Lesson>>()
        val weekdays = listOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        )
        weekdays.forEach { day ->
            val lessons = parsed.week[day].orEmpty()
                .map { it.copy(subject = normalizedSubject(it.subject)) }
                .sortedBy { it.start }
            synchronizedWeek[day] = when (day) {
                DayOfWeek.MONDAY -> {
                    val lineupIndex = lessons.indexOfFirst { isNamedAs(it.subject, "Линейка") }
                    val zeroIndex = lessons.indexOfFirst { isNamedAs(it.subject, "Разговоры о важном") }
                    val lineup = lessons.getOrNull(lineupIndex)
                        ?.copy(subject = "Линейка", isNumberedLesson = false)
                        ?: Lesson("Линейка", mondayLineup.start, mondayLineup.end, isNumberedLesson = false)
                    val zeroLesson = lessons.getOrNull(zeroIndex)
                        ?.copy(subject = "0. Разговоры о важном", isNumberedLesson = false)
                        ?.at(mondayZeroLesson)
                        ?: Lesson(
                            "0. Разговоры о важном",
                            mondayZeroLesson.start,
                            mondayZeroLesson.end,
                            isNumberedLesson = false,
                        )
                    val regular = lessons.filterIndexed { index, lesson ->
                        index != lineupIndex && index != zeroIndex &&
                            !isNamedAs(lesson.subject, "Линейка") &&
                            !isNamedAs(lesson.subject, "Разговоры о важном")
                    }
                    listOf(lineup.at(mondayLineup), zeroLesson) +
                        regular.mapIndexedNotNull { index, lesson ->
                            mondayBellTimes.getOrNull(index)?.let(lesson::at)
                        }
                }

                DayOfWeek.TUESDAY -> {
                    val zeroIndex = lessons.indexOfFirst {
                        isNamedAs(it.subject, "Россия - мои горизонты") ||
                            isNamedAs(it.subject, "Россия — мои горизонты")
                    }
                    val zeroLesson = lessons.getOrNull(zeroIndex)
                        ?.copy(subject = "0. Россия - мои горизонты", isNumberedLesson = false)
                        ?.at(tuesdayZeroLesson)
                        ?: Lesson(
                            "0. Россия - мои горизонты",
                            tuesdayZeroLesson.start,
                            tuesdayZeroLesson.end,
                            isNumberedLesson = false,
                        )
                    val regular = lessons.filterIndexed { index, lesson ->
                        index != zeroIndex &&
                            !isNamedAs(lesson.subject, "Россия - мои горизонты") &&
                            !isNamedAs(lesson.subject, "Россия — мои горизонты")
                    }
                    listOf(zeroLesson) + regular.mapIndexedNotNull { index, lesson ->
                        tuesdayBellTimes.getOrNull(index)?.let(lesson::at)
                    }
                }

                DayOfWeek.THURSDAY -> {
                    val zeroIndex = lessons.indexOfFirst {
                        isNamedAs(it.subject, "Россия - мои горизонты") ||
                            isNamedAs(it.subject, "Россия — мои горизонты")
                    }
                    val zeroLesson = lessons.getOrNull(zeroIndex)
                        ?.copy(subject = "0. Россия - мои горизонты", isNumberedLesson = false)
                        ?.at(thursdayZeroLesson)
                        ?: Lesson(
                            "0. Россия - мои горизонты",
                            thursdayZeroLesson.start,
                            thursdayZeroLesson.end,
                            isNumberedLesson = false,
                        )
                    val regular = lessons.filterIndexed { index, lesson ->
                        index != zeroIndex &&
                            !isNamedAs(lesson.subject, "Россия - мои горизонты") &&
                            !isNamedAs(lesson.subject, "Россия — мои горизонты")
                    }
                    listOf(zeroLesson) + regular.mapIndexedNotNull { index, lesson ->
                        thursdayBellTimes.getOrNull(index)?.let(lesson::at)
                    }
                }

                else -> lessons.mapIndexedNotNull { index, lesson ->
                    regularBellTimes[day]?.getOrNull(index)?.let(lesson::at)
                }
            }.sortedBy { it.start }
        }
        listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY).forEach { day ->
            parsed.week[day]?.let { lessons ->
                synchronizedWeek[day] = lessons.map {
                    it.copy(subject = normalizedSubject(it.subject))
                }.sortedBy(Lesson::start)
            }
        }

        return buildString {
            appendLine("Расписание")
            synchronizedWeek.forEach { (day, lessons) ->
                appendLine(dayNames.getValue(day))
                lessons.forEach { lesson ->
                    appendLine("${formatTime(lesson.start)}-${formatTime(lesson.end)} — ${lesson.subject}")
                }
            }
        }.trimEnd()
    }

    private val dayNames = mapOf(
        DayOfWeek.MONDAY to "Понедельник",
        DayOfWeek.TUESDAY to "Вторник",
        DayOfWeek.WEDNESDAY to "Среда",
        DayOfWeek.THURSDAY to "Четверг",
        DayOfWeek.FRIDAY to "Пятница",
        DayOfWeek.SATURDAY to "Суббота",
        DayOfWeek.SUNDAY to "Воскресенье",
    )

    /** Расписание по умолчанию (то же, что пользователь вставляет в приложении). */
    val DEFAULT_TEXT: String = """
        Расписание
        Понедельник
        8:00-8:10 — Линейка
        8:15-8:45 — 0. Разговоры о важном
        9:00-9:40 — Иностранный язык
        10:00-10:40 — Алгебра
        11:00-11:40 — ОБЗР
        11:55-12:35 — Русский язык
        12:45-13:25 — География
        13:35-14:15 — Физкультура
        Вторник
        8:00-8:30 — 0. Россия - мои горизонты
        8:45-9:25 — Биология
        9:45-10:25 — Физика
        10:45-11:25 — Труд
        11:40-12:20 — История
        12:35-13:15 — Химия
        13:25-14:05 — Геометрия
        14:15-14:55 — Русский язык
        Среда
        8:00-8:40 — Алгебра
        8:55-9:35 — Физика
        9:55-10:35 — Обществознание
        10:55-11:35 — Литература
        11:50-12:30 — Физкультура
        12:40-13:20 — География
        13:30-14:10 — Иностранный язык
        Четверг
        8:00-8:30 — 0. Россия - мои горизонты
        8:45-9:25 — Алгебра
        9:45-10:25 — Иностранный язык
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
