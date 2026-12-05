package ru.lessonwidget

import android.content.Context
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.util.UUID

object ClassScheduleRepository {
    private const val KEY_LEGACY_ROOMS_MIGRATED = "legacy_9a_rooms_migrated"

    @Volatile
    private var initialized = false
    @Volatile
    private var schoolClassesCache: List<SchoolClass>? = null
    private val schedulesCache = mutableMapOf<String, ClassScheduleData>()

    fun invalidateInitialization() {
        synchronized(this) {
            initialized = false
            schoolClassesCache = null
        }
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            val needsLegacyRoomsMigration =
                !AppSettings.boolean(appContext, KEY_LEGACY_ROOMS_MIGRATED, false)
            DatabaseStore.ensureSchoolClasses(appContext)
            val classes = DatabaseStore.schoolClasses(appContext)
            val savedClassIds = DatabaseStore.allClassSchedules(appContext)
                .mapTo(mutableSetOf()) { it.schoolClass.id }
            val missingClasses = classes.filterNot {
                it.id == SchoolClasses.LEGACY_CLASS_ID || it.id in savedClassIds
            }
            val legacyScheduleMissing = SchoolClasses.LEGACY_CLASS_ID !in savedClassIds
            val legacyPlan = DatabaseStore.localSchedulePlan(appContext)
            val imported = if (needsLegacyRoomsMigration || legacyScheduleMissing || missingClasses.isNotEmpty()) {
                loadInitialSchedules(appContext)
            } else {
                emptyMap()
            }
            if (legacyScheduleMissing) {
                DatabaseStore.saveClassSchedule(
                    appContext,
                    initialSchedule(
                        appContext,
                        classes.first { it.id == SchoolClasses.LEGACY_CLASS_ID },
                        legacyPlan,
                        imported,
                    ),
                )
            }

            missingClasses.forEach { schoolClass ->
                DatabaseStore.saveClassSchedule(
                    appContext,
                    initialSchedule(appContext, schoolClass, legacyPlan, imported),
                )
            }
            if (needsLegacyRoomsMigration) {
                DatabaseStore.classSchedule(appContext, SchoolClasses.LEGACY_CLASS_ID)?.let { legacy ->
                    val updated = mergeProvidedRooms(
                        legacy,
                        imported[SchoolClasses.LEGACY_CLASS_ID].orEmpty(),
                    )
                    if (updated != legacy) DatabaseStore.saveClassSchedule(appContext, updated)
                }
                AppSettings.put(appContext, KEY_LEGACY_ROOMS_MIGRATED, true)
            }
            schoolClassesCache = classes
            initialized = true
        }
    }

    fun classes(context: Context): List<SchoolClass> {
        ensureInitialized(context)
        schoolClassesCache?.let { return it }
        return DatabaseStore.schoolClasses(context).also { schoolClassesCache = it }
    }

    fun schedule(context: Context, classId: String): ClassScheduleData {
        ensureInitialized(context)
        synchronized(this) {
            schedulesCache[classId]?.let { return it }
            DatabaseStore.classSchedule(context, classId)?.let {
                val normalized = it.copy(
                    plan = it.plan.withStandardZeroLessons(classId).withStableDetails(classId),
                )
                schedulesCache[classId] = normalized
                if (normalized != it) save(context, normalized)
                return normalized
            }
            val schoolClass = DatabaseStore.schoolClasses(context)
                .firstOrNull { it.id == classId }
                ?: throw IllegalArgumentException("Выбранный класс не найден.")
            val legacyPlan = DatabaseStore.localSchedulePlan(context)
            val imported = if (classId == SchoolClasses.LEGACY_CLASS_ID) {
                emptyMap()
            } else {
                loadInitialSchedules(context)
            }
            val restored = initialSchedule(context, schoolClass, legacyPlan, imported)
            android.util.Log.w(
                "ClassScheduleRepository",
                "Missing schedule for ${schoolClass.id}; recreating the missing record.",
            )
            DatabaseStore.saveClassSchedule(context, restored)
            schedulesCache[classId] = restored
            return restored
        }
    }

    fun schedules(context: Context): List<ClassScheduleData> {
        ensureInitialized(context)
        return DatabaseStore.allClassSchedules(context)
    }

    fun save(context: Context, data: ClassScheduleData) {
        ensureInitialized(context)
        synchronized(this) {
            DatabaseStore.saveClassSchedule(context, data)
            schedulesCache[data.schoolClass.id] = data
            if (schoolClassesCache?.none { it == data.schoolClass } == true) {
                schoolClassesCache = null
            }
        }
    }

    fun addClass(context: Context, schoolClass: SchoolClass) {
        ensureInitialized(context)
        val source = schedule(context, Store.selectedClassId(context))
        val plan = source.plan
            .copy(subjectsByDay = emptyMap(), lessonDetailsByDay = emptyMap())
            .withStandardZeroLessons(schoolClass.id)
            .withStableDetails(schoolClass.id)
        DatabaseStore.addSchoolClass(context, schoolClass)
        val data = ClassScheduleData(schoolClass, plan, emptyList(), emptyList())
        save(context, data)
        synchronized(this) {
            schoolClassesCache = null
        }
    }

    private data class ImportedLesson(
        val number: Int,
        val subject: String,
        val room: String?,
        val cancelled: Boolean,
    )

    private fun initialSchedule(
        context: Context,
        schoolClass: SchoolClass,
        legacyPlan: LocalSchedulePlan,
        imported: Map<String, Map<DayOfWeek, List<ImportedLesson>>>,
    ): ClassScheduleData {
        if (schoolClass.id == SchoolClasses.LEGACY_CLASS_ID) {
            val legacy = ClassScheduleData(
                schoolClass = schoolClass,
                plan = legacyPlan.withStableDetails(SchoolClasses.LEGACY_CLASS_ID),
                events = DatabaseStore.events(context),
                dailySchedules = DatabaseStore.dailySchedules(context),
            )
            return mergeProvidedRooms(
                legacy,
                imported[SchoolClasses.LEGACY_CLASS_ID].orEmpty(),
            )
        }

        val week = imported[schoolClass.id]?.let {
            buildWeek(schoolClass.id, legacyPlan, it)
        }.orEmpty()
        val plan = if (week.isEmpty()) {
            legacyPlan.copy(subjectsByDay = emptyMap(), lessonDetailsByDay = emptyMap())
                .withStableDetails(schoolClass.id)
        } else {
            LocalSchedulePlan.fromWeek(week, schoolClass.id)
        }
        return ClassScheduleData(schoolClass, plan, emptyList(), emptyList())
    }

    private fun mergeProvidedRooms(
        data: ClassScheduleData,
        importedWeek: Map<DayOfWeek, List<ImportedLesson>>,
    ): ClassScheduleData {
        if (data.schoolClass.id != SchoolClasses.LEGACY_CLASS_ID || importedWeek.isEmpty()) {
            return data
        }

        val plan = data.plan
        val detailsByDay = plan.lessonDetailsByDay.toMutableMap()
        var changed = false
        importedWeek.forEach { (day, importedLessons) ->
            val subjects = plan.subjectsByDay[day].orEmpty()
            val existingDetails = plan.lessonDetailsByDay[day].orEmpty()
            val details = existingDetails.toMutableList()
            val bellSchedule = plan.scheduleFor(java.time.LocalDate.of(2024, 1, 1).with(day))
            while (details.size < bellSchedule.bells.size) {
                val index = details.size
                details += LessonDetails(
                    id = UUID.nameUUIDFromBytes(
                        "${SchoolClasses.LEGACY_CLASS_ID}:${day.name}:$index:${subjects.getOrNull(index).orEmpty()}"
                            .toByteArray(),
                    ).toString(),
                )
            }
            val importedByNumber = importedLessons
                .filter { !it.room.isNullOrBlank() }
                .associateBy { it.number }
            var lessonNumber = 0
            bellSchedule.bells.forEachIndexed { index, bell ->
                if (bell.isNumberedLesson) lessonNumber++
                val detail = details.getOrNull(index) ?: return@forEachIndexed
                if (!detail.room.isNullOrBlank()) return@forEachIndexed
                val subject = subjects.getOrNull(index)?.trim().orEmpty()
                val imported = importedByNumber[detail.lessonNumber ?: lessonNumber]
                    ?: return@forEachIndexed
                if (!subject.equals(imported.subject.trim(), ignoreCase = true)) return@forEachIndexed
                details[index] = detail.copy(room = imported.room)
            }
            if (details != existingDetails) {
                detailsByDay[day] = details
                changed = true
            }
        }

        return if (changed) data.copy(
            plan = plan.copy(lessonDetailsByDay = detailsByDay),
        ) else data
    }

    private fun loadInitialSchedules(context: Context): Map<String, Map<DayOfWeek, List<ImportedLesson>>> {
        val json = context.assets.open("class_schedules.json").bufferedReader().use { it.readText() }
        val schedules = JSONObject(json).getJSONObject("schedules")
        val idsByName = SchoolClasses.initial.associate { it.name to it.id }
        return schedules.keys().asSequence().mapNotNull { name ->
            val classId = idsByName[name] ?: return@mapNotNull null
            val dayJson = schedules.getJSONObject(name)
            val week = DayOfWeek.entries.mapNotNull { day ->
                dayJson.optJSONArray(day.name)?.let { lessons ->
                    day to (0 until lessons.length()).map { index ->
                        val lesson = lessons.getJSONObject(index)
                        ImportedLesson(
                            number = lesson.getInt("number"),
                            subject = lesson.optString("subject"),
                            room = lesson.optString("room").takeIf(String::isNotBlank),
                            cancelled = lesson.optBoolean("cancelled"),
                        )
                    }
                }
            }.toMap()
            classId to week
        }.toMap()
    }

    private fun buildWeek(
        classId: String,
        sourcePlan: LocalSchedulePlan,
        importedWeek: Map<DayOfWeek, List<ImportedLesson>>,
    ): Map<DayOfWeek, List<Lesson>> {
        val periodTimes = DayOfWeek.entries.associateWith { day ->
            sourcePlan.weekLessons(day)
                .filter { it.isNumberedLesson && it.lessonNumber != null }
                .associateBy { it.lessonNumber!! }
        }
        val week = mutableMapOf<DayOfWeek, List<Lesson>>()
        importedWeek.forEach { (day, importedLessons) ->
            val knownTimes = periodTimes[day].orEmpty()
            val highestNumber = importedLessons.maxOfOrNull { it.number } ?: return@forEach
            val times = mutableMapOf<Int, Pair<LocalTime, LocalTime>>()
            importedLessons.forEach { imported ->
                knownTimes[imported.number]?.let { times[imported.number] = it.start to it.end }
            }
            for (number in 1..highestNumber) {
                if (number in times) continue
                val otherDayTimes = periodTimes.values.firstNotNullOfOrNull { it[number] }
                    ?: throw IllegalStateException("Нет времени звонка для урока №$number.")
                val previous = times[number - 1]
                times[number] = if (previous == null) {
                    otherDayTimes.start to otherDayTimes.end
                } else {
                    val referenceDay = periodTimes.values.firstOrNull { number - 1 in it && number in it }
                    val previousReference = referenceDay?.get(number - 1)
                    val currentReference = referenceDay?.get(number)
                    val gap = if (previousReference != null && currentReference != null) {
                        Duration.between(previousReference.end, currentReference.start)
                    } else {
                        Duration.ZERO
                    }
                    val start = previous.second.plus(gap)
                    start to start.plus(Duration.between(otherDayTimes.start, otherDayTimes.end))
                }
            }
            week[day] = importedLessons.sortedBy { it.number }.map { imported ->
                val (start, end) = times.getValue(imported.number)
                Lesson(
                    subject = if (imported.cancelled) "" else imported.subject,
                    start = start,
                    end = end,
                    lessonNumber = imported.number,
                    id = UUID.nameUUIDFromBytes(
                        "$classId:${day.name}:${imported.number}".toByteArray(),
                    ).toString(),
                    room = imported.room,
                    status = if (imported.cancelled) LessonStatus.CANCELLED else LessonStatus.SCHEDULED,
                )
            }
        }
        return week
    }

    internal fun LocalSchedulePlan.withStableDetails(classId: String): LocalSchedulePlan {
        if (this.classId == classId && lessonDetailsByDay.isNotEmpty()) return this
        val details = DayOfWeek.entries.mapNotNull { day ->
            val lessons = weekLessons(day)
            if (lessons.isEmpty()) return@mapNotNull null
            day to lessons.mapIndexed { index, lesson ->
                LessonDetails(
                    id = if (this.classId == classId && lesson.id.isNotBlank()) {
                        lesson.id
                    } else {
                        UUID.nameUUIDFromBytes(
                            "$classId:${day.name}:$index:${lesson.start}:${lesson.end}".toByteArray(),
                        ).toString()
                    },
                    room = lesson.room,
                    status = lesson.status,
                    lessonNumber = lesson.lessonNumber,
                )
            }
        }.toMap()
        return copy(classId = classId, lessonDetailsByDay = details)
    }
}
