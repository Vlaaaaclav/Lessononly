package ru.lessonwidget

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import java.util.Locale

data class NetSchoolSchoolYear(
    val id: Int,
    val name: String,
    val startDate: String,
    val endDate: String,
)

data class NetSchoolTerm(
    val id: Int,
    val name: String,
    val current: Boolean,
    val startDate: String? = null,
    val endDate: String? = null,
)

data class NetSchoolTermMark(
    val termId: Int,
    val termName: String,
    val mark: String?,
    val averageMark: Double?,
)

data class NetSchoolSubjectGrade(
    val subjectId: Int,
    val subjectName: String,
    val termMarks: List<NetSchoolTermMark>,
)

data class NetSchoolAssignment(
    val id: Int,
    val title: String,
    val typeId: Int,
    val typeName: String,
    val dueDate: String,
    val description: String,
    val result: Double?,
    val periodId: Int? = null,
)

data class NetSchoolLesson(
    val classMeetingId: Int,
    val date: String,
    val number: Int,
    val startTime: String,
    val endTime: String,
    val room: String,
    val subjectName: String,
    val assignments: List<NetSchoolAssignment>,
    val subjectId: Int = 0,
    val teacherNames: List<String> = emptyList(),
    val lessonTheme: String = "",
    val attendance: String? = null,
)

data class NetSchoolDashboard(
    val schoolYears: List<NetSchoolSchoolYear>,
    val selectedYearId: Int?,
    val terms: List<NetSchoolTerm>,
    val selectedTermId: Int?,
    val subjectGrades: List<NetSchoolSubjectGrade>,
    val lessons: List<NetSchoolLesson>,
)

data class NetSchoolDashboardResult(
    val dashboard: NetSchoolDashboard,
    val isFromCache: Boolean,
    val updatedAt: Long,
    val warning: String? = null,
    val profileId: Int? = null,
    val failure: NetSchoolAuthException? = null,
)

data class NetSchoolScheduleResult(
    val lessons: List<NetSchoolLesson>,
    val isFromCache: Boolean,
    val updatedAt: Long,
    val profileId: Int,
    val warning: String? = null,
)

internal data class NetSchoolGradeEntry(
    val lesson: NetSchoolLesson,
    val assignment: NetSchoolAssignment,
)

internal data class NetSchoolHomeworkEntry(
    val lesson: NetSchoolLesson,
    val assignment: NetSchoolAssignment,
)

object NetSchoolScheduleSync {
    data class Result(
        val events: List<CustomEvent>,
        val importedCount: Int,
        val updatedCount: Int,
        val removedCount: Int,
    )

    fun merge(
        existing: List<CustomEvent>,
        incoming: List<NetSchoolLesson>,
        profileId: Int,
        startDate: LocalDate,
        endDate: LocalDate,
        syncedAtMillis: Long,
    ): Result {
        val incomingByExternalId = incoming.mapNotNull { lesson ->
            val date = lesson.date.take(10).toLocalDateOrNull() ?: return@mapNotNull null
            val start = lesson.startTime.take(5).toLocalTimeOrNull()
            val end = lesson.endTime.take(5).toLocalTimeOrNull()
            if (lesson.classMeetingId <= 0 || date.isBefore(startDate) || date.isAfter(endDate) ||
                start == null || end == null || !end.isAfter(start)
            ) {
                null
            } else {
                lesson.classMeetingId.toString() to lesson.toImportedEvent(
                    profileId = profileId,
                    date = date,
                    start = start,
                    end = end,
                    syncedAtMillis = syncedAtMillis,
                )
            }
        }.toMap().toMutableMap()

        var importedCount = 0
        var updatedCount = 0
        var removedCount = 0
        val output = mutableListOf<CustomEvent>()

        existing.forEach { event ->
            val isManagedInRange = event.source == EventSource.NETSCHOOL &&
                event.profileId == profileId &&
                event.date != null &&
                !event.date.isBefore(startDate) &&
                !event.date.isAfter(endDate)
            if (!isManagedInRange) {
                output += event
                return@forEach
            }
            val incomingEvent = incomingByExternalId[event.externalId]
            if (incomingEvent == null) {
                if (event.userModified) {
                    output += event
                } else {
                    removedCount++
                }
            } else {
                event.externalId?.let(incomingByExternalId::remove)
                val merged = if (event.userModified) {
                    incomingEvent.copy(
                        id = event.id,
                        title = event.title,
                        date = event.date,
                        start = event.start,
                        end = event.end,
                        userModified = true,
                    )
                } else {
                    incomingEvent.copy(id = event.id)
                }
                output += merged
                updatedCount++
            }
        }

        incomingByExternalId.values.forEach { event ->
            output += event
            importedCount++
        }

        return Result(output, importedCount, updatedCount, removedCount)
    }

    private fun NetSchoolLesson.toImportedEvent(
        profileId: Int,
        date: LocalDate,
        start: LocalTime,
        end: LocalTime,
        syncedAtMillis: Long,
    ) = CustomEvent(
        id = "netschool-$profileId-$classMeetingId",
        title = subjectName.trim().ifEmpty { "Занятие" },
        start = start,
        end = end,
        date = date,
        weekday = null,
        repeatFrequency = EventRepeatFrequency.ONCE,
        source = EventSource.NETSCHOOL,
        externalId = classMeetingId.toString(),
        profileId = profileId,
        syncedAtMillis = syncedAtMillis,
        teacherNames = teacherNames,
        lessonTheme = lessonTheme,
        subjectId = subjectId.takeIf { it > 0 },
        assignmentIds = assignments.map(NetSchoolAssignment::id).filter { it > 0 },
        lessonNumber = number.takeIf { it > 0 },
    )

    private fun String.toLocalDateOrNull(): LocalDate? =
        try {
            LocalDate.parse(take(10), java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (_: DateTimeParseException) {
            null
        }

    private fun String.toLocalTimeOrNull(): LocalTime? =
        try {
            LocalTime.parse(take(5))
        } catch (_: Exception) {
            null
        }
}

internal object NetSchoolDiaryLogic {
    fun grades(dashboard: NetSchoolDashboard): List<NetSchoolGradeEntry> =
        dashboard.lessons.flatMap { lesson ->
            lesson.assignments.filter { it.result?.isFinite() == true }.map { assignment ->
                NetSchoolGradeEntry(lesson, assignment)
            }
        }

    fun homework(dashboard: NetSchoolDashboard): List<NetSchoolHomeworkEntry> =
        dashboard.lessons.flatMap { lesson ->
            lesson.assignments.filter(::isHomework).map { assignment ->
                NetSchoolHomeworkEntry(lesson, assignment)
            }
        }

    fun isHomework(assignment: NetSchoolAssignment): Boolean =
        assignment.typeId == HOMEWORK_TYPE_ID ||
            assignment.typeName.contains("домаш", ignoreCase = true)

    fun assignmentInTerm(
        entry: NetSchoolGradeEntry,
        term: NetSchoolTerm,
    ): Boolean? {
        entry.assignment.periodId?.let { return it == term.id }
        val date = parseDate(entry.lesson.date) ?: return null
        return termContainsDate(term, date)
    }

    fun homeworkInTerm(
        entry: NetSchoolHomeworkEntry,
        term: NetSchoolTerm,
    ): Boolean? {
        entry.assignment.periodId?.let { return it == term.id }
        val date = parseDate(entry.lesson.date)
            ?: parseDate(entry.assignment.dueDate)
            ?: return null
        return termContainsDate(term, date)
    }

    fun homeworkKey(entry: NetSchoolHomeworkEntry): String {
        val assignment = entry.assignment
        return if (assignment.id > 0) {
            "assignment:${assignment.id}"
        } else {
            listOf(
                "meeting:${entry.lesson.classMeetingId}",
                "type:${assignment.typeId}",
                "due:${assignment.dueDate}",
                "title:${assignment.title}",
                "description:${assignment.description}",
            ).joinToString("|")
        }
    }

    fun termContainsDate(term: NetSchoolTerm, date: LocalDate): Boolean? {
        val start = term.startDate?.let(::parseDate) ?: return null
        val end = term.endDate?.let(::parseDate) ?: return null
        return !date.isBefore(start) && !date.isAfter(end)
    }

    private fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value.take(10), DATE_FORMAT)
    } catch (_: DateTimeParseException) {
        null
    }

    private const val HOMEWORK_TYPE_ID = 3
    private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
}

class NetSchoolDataException(
    message: String,
    cause: Throwable? = null,
) : NetSchoolAuthException(message, cause)

class NetSchoolDataRepository(
    context: Context,
    private val auth: NetSchoolAuthRepository,
) {
    private val appContext = context.applicationContext
    private val api = NetSchoolApi()

    suspend fun loadSchedule(
        startDate: LocalDate,
        endDate: LocalDate,
    ): NetSchoolScheduleResult = withContext(Dispatchers.IO) {
        require(!endDate.isBefore(startDate)) { "Дата окончания раньше даты начала." }
        val session = auth.currentSession() ?: throw NetSchoolInvalidSessionException()
        val profileId = session.selectedProfileId ?: throw NetSchoolProfileNotSelectedException()
        val cacheKey = "netschool-schedule:$profileId:${startDate}:${endDate}"
        val cached = readScheduleCache(cacheKey, profileId)

        try {
            val lessons = auth.withAuthorizedSession { authorized ->
                val meetings = api.getArray(
                    authorized,
                    "api/mobile/classmeetings",
                    listOf(
                        "studentIds" to profileId.toString(),
                        "startDate" to "${startDate.format(DATE_FORMAT)}T00:00:00",
                        "endDate" to "${endDate.plusDays(1).format(DATE_FORMAT)}T00:00:00",
                    ),
                )
                NetSchoolPayloadParser.parseLessons(meetings)
            }.sortedWith(compareBy<NetSchoolLesson>({ it.date }, { it.startTime }, { it.number }))
            val updatedAt = System.currentTimeMillis()
            try {
                writeScheduleCache(cacheKey, profileId, lessons, updatedAt)
            } catch (_: Exception) {
                // The remote result is still valid if the local cache cannot be updated.
            }
            NetSchoolScheduleResult(
                lessons = lessons,
                isFromCache = false,
                updatedAt = updatedAt,
                profileId = profileId,
            )
        } catch (error: NetSchoolAuthException) {
            if (cached != null) {
                cached.copy(
                    isFromCache = true,
                    warning = error.message ?: "Не удалось обновить расписание NetSchool.",
                )
            } else {
                throw error
            }
        }
    }

    suspend fun loadDashboard(
        weekStart: LocalDate = currentWeekStart(),
        schoolYearId: Int? = null,
    ): NetSchoolDashboardResult = withContext(Dispatchers.IO) {
        val initialSession = auth.currentSession() ?: throw NetSchoolInvalidSessionException()
        val profileId = initialSession.selectedProfileId ?: throw NetSchoolProfileNotSelectedException()
        val week = weekStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val cacheKey = cacheKey(profileId, week, schoolYearId)
        var cacheWarning: String? = null
        val cached = try {
            readCached(cacheKey, profileId)
        } catch (e: NetSchoolAuthException) {
            cacheWarning = "Сохранённые данные не удалось расшифровать; загружаю их заново."
            null
        } catch (e: android.database.SQLException) {
            cacheWarning = "Не удалось прочитать сохранённый дневник; загружаю его заново."
            null
        }

        try {
            val dashboard = auth.withAuthorizedSession { session ->
                val yearsJson = api.getArray(
                    session,
                    "api/mobile/education",
                    listOf("studentId" to profileId.toString()),
                )
                val years = NetSchoolPayloadParser.parseSchoolYears(yearsJson)
                val selectedYear = chooseSchoolYear(years, schoolYearId)
                if (schoolYearId != null && selectedYear == null) {
                    throw NetSchoolDataException("Выбранный учебный год не найден в NetSchool.")
                }
                val terms = selectedYear?.let { year ->
                    NetSchoolPayloadParser.parseTerms(
                        api.getArray(
                            session,
                            "api/mobile/terms",
                            listOf(
                                "studentId" to profileId.toString(),
                                "schoolYearId" to year.id.toString(),
                            ),
                        ),
                    )
                }.orEmpty()
                val subjectNames = selectedYear?.let { year ->
                    NetSchoolPayloadParser.parseSubjects(
                        api.getArray(
                            session,
                            "api/mobile/subjects",
                            listOf(
                                "studentId" to profileId.toString(),
                                "schoolYearId" to year.id.toString(),
                            ),
                        ),
                    )
                }.orEmpty()
                val gradeTotals = selectedYear?.let { year ->
                    api.getArray(
                        session,
                        "api/mobile/totals",
                        listOf(
                            "studentId" to profileId.toString(),
                            "schoolYearId" to year.id.toString(),
                        ),
                    )
                } ?: JSONArray()
                val meetings = selectedYear?.let { year ->
                    val startDate = parseDate(year.startDate).format(DATE_FORMAT)
                    val endDate = parseDate(year.endDate).format(DATE_FORMAT)
                    NetSchoolPayloadParser.parseLessons(
                        api.getArray(
                            session,
                            "api/mobile/classmeetings",
                            listOf(
                                "studentIds" to profileId.toString(),
                                "startDate" to "${startDate}T00:00:00",
                                "endDate" to "${endDate}T00:00:00",
                            ),
                        ),
                        subjectNames,
                    )
                }.orEmpty()
                val assignmentJson = JSONArray()
                meetings.map { it.classMeetingId }.distinct().chunked(30).forEach { meetingIds ->
                    val batch = api.getArray(
                        session,
                        "api/mobile/assignments",
                        listOf("studentId" to profileId.toString()) +
                            meetingIds.map { "classmeetingId" to it.toString() },
                    )
                    for (index in 0 until batch.length()) {
                        batch.optJSONObject(index)?.let(assignmentJson::put)
                    }
                }
                NetSchoolPayloadParser.createDashboard(
                    years = years,
                    selectedYear = selectedYear,
                    terms = terms,
                    subjectNames = subjectNames,
                    gradeTotals = gradeTotals,
                    lessons = meetings,
                    assignments = assignmentJson,
                )
            }
            val updatedAt = System.currentTimeMillis()
            var cacheWriteWarning: String? = null
            try {
                writeCached(cacheKey, dashboard, updatedAt)
                if (schoolYearId == null && dashboard.selectedYearId != null) {
                    writeCached(
                        cacheKey(profileId, week, dashboard.selectedYearId),
                        dashboard,
                        updatedAt,
                    )
                }
            } catch (e: NetSchoolAuthException) {
                cacheWriteWarning =
                    e.message ?: "Не удалось сохранить дневник для работы без сети."
            }
            NetSchoolDashboardResult(
                dashboard = dashboard,
                isFromCache = false,
                updatedAt = updatedAt,
                warning = cacheWriteWarning ?: cacheWarning,
                profileId = profileId,
            )
        } catch (e: NetSchoolAuthException) {
            if (cached != null) {
                return@withContext cached.copy(
                    isFromCache = true,
                    warning = e.message ?: "Не удалось обновить данные NetSchool.",
                    failure = e,
                )
            }
            if (cacheWarning != null) {
                throw NetSchoolDataException(
                    "${e.message} $cacheWarning",
                    e,
                )
            }
            throw e
        }
    }

    suspend fun completedHomeworkKeys(profileId: Int): Set<String> = withContext(Dispatchers.IO) {
        require(profileId > 0) { "Профиль NetSchool некорректен." }
        try {
            DatabaseStore.netSchoolHomeworkStatuses(appContext, profileId)
        } catch (e: android.database.SQLException) {
            throw NetSchoolDataException("Не удалось прочитать локальные отметки заданий.", e)
        }
    }

    suspend fun setHomeworkCompleted(profileId: Int, key: String, completed: Boolean) =
        withContext(Dispatchers.IO) {
            require(profileId > 0) { "Профиль NetSchool некорректен." }
            require(key.isNotBlank()) { "Ключ домашнего задания не может быть пустым." }
            try {
                DatabaseStore.setNetSchoolHomeworkStatus(appContext, profileId, key, completed)
            } catch (e: android.database.SQLException) {
                throw NetSchoolDataException("Не удалось сохранить локальную отметку задания.", e)
            }
        }

    private fun chooseSchoolYear(
        years: List<NetSchoolSchoolYear>,
        requestedId: Int?,
    ): NetSchoolSchoolYear? {
        if (requestedId != null) return years.firstOrNull { it.id == requestedId }
        val today = LocalDate.now()
        return years.firstOrNull { year ->
            val start = parseDate(year.startDate)
            val end = parseDate(year.endDate)
            !today.isBefore(start) && !today.isAfter(end)
        } ?: years.maxByOrNull { parseDate(it.endDate) }
    }

    private fun readCached(category: String, profileId: Int): NetSchoolDashboardResult? {
        val cache = DatabaseStore.netSchoolCache(appContext, category) ?: return null
        val payload = auth.decryptCachePayload(cache)
        return NetSchoolDashboardResult(
            dashboard = NetSchoolPayloadParser.fromCache(payload),
            isFromCache = true,
            updatedAt = DatabaseStore.netSchoolCacheUpdatedAt(appContext, category)
                ?: throw NetSchoolInvalidResponseException(
                    IllegalStateException("Cached NetSchool data has no timestamp"),
                ),
            profileId = profileId,
        )
    }

    private fun writeCached(category: String, dashboard: NetSchoolDashboard, updatedAt: Long) {
        val encryptedPayload = auth.encryptCachePayload(NetSchoolPayloadParser.toCache(dashboard))
        try {
            DatabaseStore.saveNetSchoolCache(appContext, category, encryptedPayload, updatedAt)
        } catch (e: android.database.SQLException) {
            throw NetSchoolDataException("Не удалось сохранить дневник на устройстве.", e)
        }
    }

    private fun readScheduleCache(category: String, profileId: Int): NetSchoolScheduleResult? {
        return try {
            val cache = DatabaseStore.netSchoolCache(appContext, category) ?: return null
            val payload = auth.decryptCachePayload(cache)
            val array = JSONArray(payload)
            val lessons = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                NetSchoolLesson(
                    classMeetingId = item.optInt("classMeetingId"),
                    date = item.optString("date"),
                    number = item.optInt("number"),
                    startTime = item.optString("startTime"),
                    endTime = item.optString("endTime"),
                    room = item.optString("room"),
                    subjectName = item.optString("subjectName"),
                    assignments = emptyList(),
                    subjectId = item.optInt("subjectId"),
                    teacherNames = item.optString("teacherNames")
                        .split('|').filter(String::isNotBlank),
                    lessonTheme = item.optString("lessonTheme"),
                )
            }
            val updatedAt = DatabaseStore.netSchoolCacheUpdatedAt(appContext, category) ?: 0L
            NetSchoolScheduleResult(
                lessons = lessons,
                isFromCache = true,
                updatedAt = updatedAt,
                profileId = profileId,
            )
        } catch (_: JSONException) {
            null
        } catch (_: NetSchoolAuthException) {
            null
        }
    }

    private fun writeScheduleCache(
        category: String,
        profileId: Int,
        lessons: List<NetSchoolLesson>,
        updatedAt: Long,
    ) {
        val array = JSONArray().apply {
            lessons.forEach { lesson ->
                put(JSONObject().apply {
                    put("classMeetingId", lesson.classMeetingId)
                    put("date", lesson.date)
                    put("number", lesson.number)
                    put("startTime", lesson.startTime)
                    put("endTime", lesson.endTime)
                    put("room", lesson.room)
                    put("subjectName", lesson.subjectName)
                    put("subjectId", lesson.subjectId)
                    put("teacherNames", lesson.teacherNames.joinToString("|"))
                    put("lessonTheme", lesson.lessonTheme)
                })
            }
        }
        val encrypted = auth.encryptCachePayload(array.toString())
        DatabaseStore.saveNetSchoolCache(appContext, category, encrypted, updatedAt)
    }

    private fun cacheKey(profileId: Int, weekStart: LocalDate, yearId: Int?): String =
        "netschool-dashboard:$profileId:${weekStart.format(DATE_FORMAT)}:${yearId ?: "current"}"

    companion object {
        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

        fun currentWeekStart(): LocalDate =
            LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        private fun parseDate(value: String): LocalDate = try {
            LocalDate.parse(value.take(10), DATE_FORMAT)
        } catch (e: DateTimeParseException) {
            throw NetSchoolInvalidResponseException(e)
        }
    }
}

internal object NetSchoolPayloadParser {
    fun parseSchoolYears(json: JSONArray): List<NetSchoolSchoolYear> = json.mapObjects { item ->
        if (item.optBoolean("isAddSchool")) return@mapObjects null
        val schoolYear = item.optJSONObject("schoolyear") ?: return@mapObjects null
        val id = schoolYear.optInt("id")
        if (id <= 0) return@mapObjects null
        NetSchoolSchoolYear(
            id = id,
            name = schoolYearName(optionalString(schoolYear, "name")),
            startDate = requiredString(schoolYear, "startDate"),
            endDate = requiredString(schoolYear, "endDate"),
        )
    }.sortedBy { it.startDate }

    fun parseTerms(json: JSONArray): List<NetSchoolTerm> = json.mapObjects { item ->
        val id = item.optInt("id")
        if (id <= 0) return@mapObjects null
        NetSchoolTerm(
            id = id,
            name = optionalString(item, "name") ?: "Период",
            current = item.optBoolean("current"),
            startDate = optionalString(item, "startDate"),
            endDate = optionalString(item, "endDate"),
        )
    }

    fun parseSubjects(json: JSONArray): Map<Int, String> = json.mapObjects { item ->
        val id = item.optInt("id")
        if (id <= 0) return@mapObjects null
        id to (normalizedLabel(optionalString(item, "name")) ?: "Предмет $id")
    }.toMap()

    fun parseLessons(
        json: JSONArray,
        subjectNames: Map<Int, String> = emptyMap(),
    ): List<NetSchoolLesson> = json.mapObjects { item ->
        val classMeetingId = item.optInt("classmeetingId")
        if (classMeetingId <= 0) return@mapObjects null
        val subjectId = item.optInt("subjectId")
        val teacherNames = item.optJSONArray("teachers")?.let { teachers ->
            (0 until teachers.length()).mapNotNull { index ->
                normalizedLabel(teachers.optJSONObject(index)?.let {
                    optionalString(it, "name")
                })
            }.distinct()
        }.orEmpty()
        NetSchoolLesson(
            classMeetingId = classMeetingId,
            date = requiredString(item, "day"),
            number = item.optInt("order"),
            startTime = timePart(optionalString(item, "startTime").orEmpty()),
            endTime = timePart(optionalString(item, "endTime").orEmpty()),
            room = normalizedLabel(optionalString(item, "roomName")).orEmpty(),
            subjectName = normalizedLabel(optionalString(item, "subjectName"))
                ?: subjectNames[subjectId]
                ?: if (subjectId > 0) "Предмет $subjectId" else "Занятие",
            assignments = emptyList(),
            subjectId = subjectId,
            teacherNames = teacherNames,
            lessonTheme = optionalString(item, "lessonTheme")?.trim().orEmpty(),
            attendance = optionalString(item, "attendance")?.trim(),
        )
    }.sortedWith(compareBy<NetSchoolLesson>({ it.date }, { it.number }))

    fun createDashboard(
        years: List<NetSchoolSchoolYear>,
        selectedYear: NetSchoolSchoolYear?,
        terms: List<NetSchoolTerm>,
        subjectNames: Map<Int, String>,
        gradeTotals: JSONArray,
        lessons: List<NetSchoolLesson>,
        assignments: JSONArray,
    ): NetSchoolDashboard {
        val termMarksByLesson = assignments.mapObjects { item ->
            val classMeetingId = item.optInt("classmeetingId")
            if (classMeetingId <= 0) return@mapObjects null
            classMeetingId to NetSchoolAssignment(
                id = item.optInt("assignmentId"),
                title = optionalString(item, "assignmentName") ?: "Задание",
                typeId = item.optInt("assignmentTypeId"),
                typeName = optionalString(item, "assignmentTypeName").orEmpty(),
                dueDate = optionalString(item, "dueDate").orEmpty(),
                description = optionalString(item, "description").orEmpty(),
                result = item.optDouble("result").takeUnless { it.isNaN() },
                periodId = item.optInt("termId").takeIf { it > 0 },
            )
        }.groupBy({ it.first }, { it.second })
        val lessonsWithAssignments = lessons.map { lesson ->
            lesson.copy(assignments = termMarksByLesson[lesson.classMeetingId].orEmpty())
        }
        val grades = gradeTotals.mapObjects subjectLoop@ { subject ->
            val subjectId = subject.optInt("subjectId")
            if (subjectId <= 0) return@subjectLoop null
            val totals = subject.optJSONArray("termTotals") ?: JSONArray()
            val termMarks = totals.mapObjects termLoop@ { total ->
                val term = total.optJSONObject("term") ?: return@termLoop null
                val termId = term.optInt("id")
                if (termId <= 0) return@termLoop null
                val mark = total.optString("mark").takeIf {
                    it.isNotBlank() && it != "null"
                }
                val average = total.optDouble("avgMark").takeUnless { it.isNaN() }
                NetSchoolTermMark(
                    termId = termId,
                    termName = optionalString(term, "name") ?: "Период",
                    mark = mark,
                    averageMark = average,
                )
            }
            val subjectName = normalizedLabel(subjectNames[subjectId])
            if (!isDisplayableSubjectGrade(subjectId, subjectName, termMarks)) {
                return@subjectLoop null
            }
            NetSchoolSubjectGrade(
                subjectId = subjectId,
                subjectName = subjectName ?: "Предмет $subjectId",
                termMarks = termMarks,
            )
        }
        val currentTerm = terms.firstOrNull { it.current } ?: terms.firstOrNull()
        return NetSchoolDashboard(
            schoolYears = years,
            selectedYearId = selectedYear?.id,
            terms = terms,
            selectedTermId = currentTerm?.id,
            subjectGrades = grades,
            lessons = lessonsWithAssignments,
        )
    }

    fun toCache(dashboard: NetSchoolDashboard): String = JSONObject()
        .put("schoolYears", JSONArray().apply {
            dashboard.schoolYears.forEach { year ->
                put(
                    JSONObject()
                        .put("id", year.id)
                        .put("name", year.name)
                        .put("startDate", year.startDate)
                        .put("endDate", year.endDate),
                )
            }
        })
        .put("selectedYearId", dashboard.selectedYearId)
        .put("terms", JSONArray().apply {
            dashboard.terms.forEach { term ->
                put(
                    JSONObject()
                        .put("id", term.id)
                        .put("name", term.name)
                        .put("current", term.current)
                        .put("startDate", term.startDate)
                        .put("endDate", term.endDate),
                )
            }
        })
        .put("selectedTermId", dashboard.selectedTermId)
        .put("subjectGrades", JSONArray().apply {
            dashboard.subjectGrades.forEach { subject ->
                put(
                    JSONObject()
                        .put("subjectId", subject.subjectId)
                        .put("subjectName", subject.subjectName)
                        .put("termMarks", JSONArray().apply {
                            subject.termMarks.forEach { mark ->
                                put(
                                    JSONObject()
                                        .put("termId", mark.termId)
                                        .put("termName", mark.termName)
                                        .put("mark", mark.mark)
                                        .put("averageMark", mark.averageMark),
                                )
                            }
                        }),
                )
            }
        })
        .put("lessons", JSONArray().apply {
            dashboard.lessons.forEach { lesson ->
                put(
                    JSONObject()
                        .put("classMeetingId", lesson.classMeetingId)
                        .put("date", lesson.date)
                        .put("number", lesson.number)
                        .put("startTime", lesson.startTime)
                        .put("endTime", lesson.endTime)
                        .put("room", lesson.room)
                        .put("subjectName", lesson.subjectName)
                        .put("subjectId", lesson.subjectId)
                        .put("teacherNames", JSONArray(lesson.teacherNames))
                        .put("lessonTheme", lesson.lessonTheme)
                        .put("attendance", lesson.attendance)
                        .put("assignments", JSONArray().apply {
                            lesson.assignments.forEach { assignment ->
                                put(
                                    JSONObject()
                                        .put("id", assignment.id)
                                        .put("title", assignment.title)
                                        .put("typeId", assignment.typeId)
                                        .put("typeName", assignment.typeName)
                                        .put("dueDate", assignment.dueDate)
                                        .put("description", assignment.description)
                                        .put("result", assignment.result)
                                        .put("periodId", assignment.periodId),
                                )
                            }
                        }),
                )
            }
        })
        .toString()

    fun fromCache(value: String): NetSchoolDashboard = try {
        val json = JSONObject(value)
        NetSchoolDashboard(
            schoolYears = json.getJSONArray("schoolYears").mapObjects { year ->
                NetSchoolSchoolYear(
                    id = year.getInt("id"),
                    name = year.getString("name"),
                    startDate = year.getString("startDate"),
                    endDate = year.getString("endDate"),
                )
            },
            selectedYearId = json.optInt("selectedYearId").takeIf { it > 0 },
            terms = json.getJSONArray("terms").mapObjects { term ->
                NetSchoolTerm(
                    id = term.getInt("id"),
                    name = term.getString("name"),
                    current = term.optBoolean("current"),
                    startDate = optionalString(term, "startDate"),
                    endDate = optionalString(term, "endDate"),
                )
            },
            selectedTermId = json.optInt("selectedTermId").takeIf { it > 0 },
            subjectGrades = json.getJSONArray("subjectGrades").mapObjects { subject ->
                NetSchoolSubjectGrade(
                    subjectId = subject.getInt("subjectId"),
                    subjectName = subject.getString("subjectName"),
                    termMarks = subject.getJSONArray("termMarks").mapObjects { mark ->
                        NetSchoolTermMark(
                            termId = mark.getInt("termId"),
                            termName = mark.getString("termName"),
                            mark = mark.optString("mark").takeIf { it.isNotBlank() && it != "null" },
                            averageMark = mark.optDouble("averageMark").takeUnless { it.isNaN() },
                        )
                    },
                )
            }.filter { subject ->
                isDisplayableSubjectGrade(
                    subject.subjectId,
                    subject.subjectName,
                    subject.termMarks,
                )
            },
            lessons = json.getJSONArray("lessons").mapObjects { lesson ->
                NetSchoolLesson(
                    classMeetingId = lesson.getInt("classMeetingId"),
                    date = lesson.getString("date"),
                    number = lesson.getInt("number"),
                    startTime = lesson.getString("startTime"),
                    endTime = lesson.getString("endTime"),
                    room = lesson.getString("room"),
                    subjectName = lesson.getString("subjectName"),
                    subjectId = lesson.optInt("subjectId"),
                    teacherNames = lesson.optJSONArray("teacherNames")?.let { teachers ->
                        (0 until teachers.length()).mapNotNull { index ->
                            teachers.optString(index).takeIf(String::isNotBlank)
                        }
                    }.orEmpty(),
                    lessonTheme = optionalString(lesson, "lessonTheme").orEmpty(),
                    attendance = optionalString(lesson, "attendance"),
                    assignments = lesson.getJSONArray("assignments").mapObjects { assignment ->
                        NetSchoolAssignment(
                            id = assignment.getInt("id"),
                            title = assignment.getString("title"),
                            typeId = assignment.optInt("typeId"),
                            typeName = assignment.getString("typeName"),
                            dueDate = assignment.getString("dueDate"),
                            description = assignment.getString("description"),
                            result = assignment.optDouble("result").takeUnless { it.isNaN() },
                            periodId = assignment.optInt("periodId").takeIf { it > 0 },
                        )
                    },
                )
            },
        )
    } catch (e: JSONException) {
        throw NetSchoolInvalidResponseException(e)
    }

    private fun requiredString(json: JSONObject, key: String): String = try {
        json.getString(key).also {
            if (it.isBlank() || it == "null") throw JSONException("Missing $key")
        }
    } catch (e: JSONException) {
        throw NetSchoolInvalidResponseException(e)
    }

    private fun optionalString(json: JSONObject, key: String): String? =
        json.optString(key).takeIf { it.isNotBlank() && it != "null" }

    private fun normalizedLabel(value: String?): String? =
        value?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "null" }

    private fun isDisplayableSubjectGrade(
        subjectId: Int,
        subjectName: String?,
        termMarks: List<NetSchoolTermMark>,
    ): Boolean {
        val name = normalizedLabel(subjectName)
        val hasReadableName = name != null && name != "Предмет $subjectId"
        val hasGrades = termMarks.any { mark ->
            mark.averageMark?.isFinite() == true || !mark.mark.isNullOrBlank()
        }
        return hasReadableName || hasGrades
    }

    private fun schoolYearName(value: String?): String {
        val name = normalizedLabel(value) ?: return "Учебный год"
        return if (name.endsWith("год", ignoreCase = true)) name else "$name учебный год"
    }

    private fun timePart(value: String): String = when {
        value.length >= 16 && value[10] == 'T' -> value.substring(11, 16)
        value.length >= 5 -> value.substring(0, 5)
        else -> value
    }

    private fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T?): List<T> =
        (0 until length()).mapNotNull { index ->
            val item = optJSONObject(index)
                ?: throw NetSchoolInvalidResponseException(
                    JSONException("Array item $index is not an object"),
                )
            transform(item)
        }

    private fun parseDate(value: String): LocalDate = try {
        LocalDate.parse(value.take(10), DateTimeFormatter.ISO_LOCAL_DATE)
    } catch (e: DateTimeParseException) {
        throw NetSchoolInvalidResponseException(e)
    }
}
