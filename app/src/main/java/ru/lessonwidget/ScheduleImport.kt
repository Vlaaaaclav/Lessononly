package ru.lessonwidget

import java.time.DayOfWeek

enum class ScheduleImportSource {
    OCR,
    TEXT,
    MANUAL,
    NETSCHOOL,
}

enum class ScheduleImportStrategy {
    REPLACE,
    MERGE,
    ADD_MISSING,
}

data class ScheduleImportCandidate(
    val source: ScheduleImportSource,
    val classId: String,
    val week: Map<DayOfWeek, List<Lesson>>,
)

data class ScheduleImportPreview(
    val candidate: ScheduleImportCandidate,
    val duplicateIssues: List<String>,
    val conflictIssues: List<String>,
    val orderIssues: List<String>,
    val validationIssue: String?,
) {
    val hasBlockingIssues: Boolean
        get() = validationIssue != null
}

object ScheduleImportEngine {
    fun candidateFromText(
        text: String,
        classId: String,
        source: ScheduleImportSource = ScheduleImportSource.TEXT,
    ): ScheduleImportCandidate {
        val parsed = ScheduleParser.parse(text)
        require(parsed.errors.isEmpty()) {
            parsed.errors.take(8).joinToString("\n")
        }
        require(parsed.lessonCount > 0) { "Не найдено ни одного урока." }
        require(!SchoolCalendar.hasWeekendLessons(parsed.week)) {
            "Импорт расписания с уроками в субботу или воскресенье не поддерживается."
        }
        return ScheduleImportCandidate(source, classId, parsed.week)
    }

    fun candidateFromNetSchool(
        lessons: List<NetSchoolLesson>,
        classId: String,
        plan: LocalSchedulePlan,
    ): ScheduleImportCandidate {
        val week = DayOfWeek.entries.associateWith { mutableListOf<Lesson>() }.toMutableMap()
        lessons.forEach { source ->
            val date = runCatching { java.time.LocalDate.parse(source.date) }.getOrNull() ?: return@forEach
            val start = java.time.LocalTime.parse(source.startTime)
            val end = java.time.LocalTime.parse(source.endTime)
            week.getOrPut(date.dayOfWeek) { mutableListOf() }.add(
                Lesson(
                    subject = source.subjectName,
                    start = start,
                    end = end,
                    lessonNumber = source.number,
                    room = source.room.takeIf(String::isNotBlank),
                ),
            )
        }
        require(week.values.any { it.isNotEmpty() }) { "NetSchool не содержит импортируемых уроков." }
        return ScheduleImportCandidate(ScheduleImportSource.NETSCHOOL, classId, week)
    }

    fun preview(
        current: ClassScheduleData,
        candidate: ScheduleImportCandidate,
        strategy: ScheduleImportStrategy,
    ): ScheduleImportPreview {
        val merged = mergeWeek(current.plan.weekMap(), candidate.week, strategy)
        val plan = LocalSchedulePlan.fromWeek(merged, candidate.classId)
        val validationIssue = plan.validationError()
            ?: if (candidate.classId != current.schoolClass.id) {
                "Импортируемый класс не соответствует выбранному."
            } else {
                null
            }
        val duplicates = candidate.week.entries.flatMap { (day, lessons) ->
            val repeated = lessons.groupingBy { it.lessonNumber }.eachCount().filterValues { it > 1 }
            val name = dayName(day)
            repeated.keys.map { number -> "$name: номер №$number встречается несколько раз." }
        }
        val conflictIssues = ScheduleConflictValidator
            .findConflicts(merged, current.events, current.dailySchedules)
            .map { "${it.date}: ${it.first} пересекается с ${it.second}." }
        val orderIssues = ScheduleConflictValidator.findLessonOrderIssues(merged)
        return ScheduleImportPreview(candidate, duplicates, conflictIssues, orderIssues, validationIssue)
    }

    fun apply(
        current: ClassScheduleData,
        preview: ScheduleImportPreview,
        strategy: ScheduleImportStrategy,
    ): ClassScheduleData {
        require(preview.validationIssue == null) {
            preview.validationIssue ?: "Расписание не прошло проверку."
        }
        val merged = mergeWeek(current.plan.weekMap(), preview.candidate.week, strategy)
        val plan = LocalSchedulePlan.fromWeek(merged, preview.candidate.classId)
        require(plan.validationError() == null) {
            plan.validationError() ?: "Расписание не прошло проверку."
        }
        return current.copy(plan = plan)
    }

    private fun mergeWeek(
        current: Map<DayOfWeek, List<Lesson>>,
        incoming: Map<DayOfWeek, List<Lesson>>,
        strategy: ScheduleImportStrategy,
    ): Map<DayOfWeek, List<Lesson>> = DayOfWeek.entries.associateWith { day ->
        val existing = current[day].orEmpty()
        val additions = incoming[day].orEmpty()
        when (strategy) {
            ScheduleImportStrategy.REPLACE -> additions.sortedBy { it.start }
            ScheduleImportStrategy.ADD_MISSING -> {
                val existingKeys = existing.map(::lessonKey).toSet()
                (existing + additions.filterNot { lessonKey(it) in existingKeys })
                    .sortedBy { it.start }
            }
            ScheduleImportStrategy.MERGE -> {
                val incomingByNumber = additions
                    .filter { it.lessonNumber != null }
                    .associateBy { it.lessonNumber }
                existing.map { lesson ->
                    val replacement = lesson.lessonNumber?.let(incomingByNumber::get)
                    when {
                        replacement == null -> lesson
                        lesson.subject.isBlank() && replacement.subject.isNotBlank() -> lesson.copy(subject = replacement.subject)
                        else -> replacement.copy(
                            id = lesson.id,
                            subject = replacement.subject.ifBlank { lesson.subject },
                            room = replacement.room?.takeIf(String::isNotBlank)
                                ?: lesson.room,
                        )
                    }
                }.let { merged ->
                    val existingNumbers = merged.mapNotNull { it.lessonNumber }.toSet()
                    merged + additions.filter { it.lessonNumber != null && it.lessonNumber !in existingNumbers }
                }.sortedBy { it.start }
            }
        }
    }

    private fun lessonKey(lesson: Lesson): String =
        "${lesson.lessonNumber ?: lesson.start}:${lesson.subject.trim().lowercase()}:${lesson.room.orEmpty()}"

    private fun LocalSchedulePlan.weekMap(): Map<DayOfWeek, List<Lesson>> =
        DayOfWeek.entries.associateWith(::weekLessons)

    private fun dayName(day: DayOfWeek): String = day.getDisplayName(
        java.time.format.TextStyle.FULL_STANDALONE,
        java.util.Locale.forLanguageTag("ru"),
    ).replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("ru")) }
}
