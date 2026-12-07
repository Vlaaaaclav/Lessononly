package ru.lessonwidget

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.ColumnInfo
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

@Entity(tableName = "schedule")
data class ScheduleEntity(
    @PrimaryKey val id: Int = 0,
    val text: String,
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val start: String,
    val end: String,
    val date: String?,
    val weekday: String?,
    @ColumnInfo(defaultValue = "'ONCE'") val repeatFrequency: String,
    val repeatWeekdays: String,
    val repeatFrom: String?,
    val repeatUntil: String?,
    val excludedDates: String,
    @ColumnInfo(defaultValue = "'MANUAL'") val source: String = "MANUAL",
    val externalId: String? = null,
    val profileId: Int? = null,
    val syncedAtMillis: Long? = null,
    val teacherNames: String = "",
    val lessonTheme: String = "",
    val subjectId: Int? = null,
    val assignmentIds: String = "",
    val lessonNumber: Int? = null,
    @ColumnInfo(defaultValue = "0") val userModified: Boolean = false,
)

@Entity(tableName = "daily_schedules")
data class DailyScheduleEntity(
    @PrimaryKey val date: String,
    val slotsJson: String,
)

@Entity(tableName = "change_history")
data class ChangeHistoryEntity(
    @PrimaryKey val id: Int = 0,
    val snapshotJson: String,
)

@Entity(tableName = "netschool_cache")
data class NetSchoolCacheEntity(
    @PrimaryKey val category: String,
    val payloadJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "netschool_homework_status", primaryKeys = ["profileId", "assignmentKey"])
data class NetSchoolHomeworkStatusEntity(
    val profileId: Int,
    val assignmentKey: String,
    val completed: Boolean,
    val updatedAt: Long,
)

@Entity(tableName = "local_schedule_plan")
data class LocalSchedulePlanEntity(
    @PrimaryKey val id: Int = 0,
    val payloadJson: String,
)

@Entity(tableName = "school_classes")
data class SchoolClassEntity(
    @PrimaryKey val id: String,
    val name: String,
    val grade: Int,
    val sortOrder: Int,
)

@Entity(
    tableName = "class_schedules",
    foreignKeys = [
        ForeignKey(
            entity = SchoolClassEntity::class,
            parentColumns = ["id"],
            childColumns = ["classId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ClassScheduleEntity(
    @PrimaryKey val classId: String,
    val payloadJson: String,
)

@Entity(tableName = "legacy_payload_backups", primaryKeys = ["kind", "recordId"])
data class LegacyPayloadBackupEntity(
    val kind: String,
    val recordId: String,
    val payloadJson: String,
    val archivedAt: Long,
)

@Dao
interface LessonDao {
    @Query("SELECT * FROM schedule WHERE id = 0")
    suspend fun getSchedule(): ScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSchedule(schedule: ScheduleEntity)

    @Query("SELECT * FROM events ORDER BY start")
    suspend fun getEvents(): List<EventEntity>

    @Query("DELETE FROM events")
    suspend fun clearEvents()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEvents(events: List<EventEntity>)

    @Query("SELECT * FROM daily_schedules ORDER BY date")
    suspend fun getDailySchedules(): List<DailyScheduleEntity>

    @Query("DELETE FROM daily_schedules")
    suspend fun clearDailySchedules()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDailySchedules(schedules: List<DailyScheduleEntity>)

    @Query("SELECT * FROM change_history WHERE id = 0")
    suspend fun getHistory(): ChangeHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHistory(history: ChangeHistoryEntity)

    @Query("DELETE FROM change_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM netschool_cache WHERE category = :category")
    suspend fun getNetSchoolCache(category: String): NetSchoolCacheEntity?

    @Query("DELETE FROM netschool_cache WHERE category LIKE 'netschool-dashboard:%'")
    suspend fun clearNetSchoolCache()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putNetSchoolCache(cache: NetSchoolCacheEntity)

    @Query("SELECT * FROM netschool_homework_status WHERE profileId = :profileId")
    suspend fun getNetSchoolHomeworkStatuses(profileId: Int): List<NetSchoolHomeworkStatusEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putNetSchoolHomeworkStatus(status: NetSchoolHomeworkStatusEntity)

    @Query(
        "DELETE FROM netschool_homework_status " +
            "WHERE profileId = :profileId AND assignmentKey = :assignmentKey",
    )
    suspend fun deleteNetSchoolHomeworkStatus(profileId: Int, assignmentKey: String)

    @Query("DELETE FROM netschool_homework_status")
    suspend fun clearNetSchoolHomeworkStatuses()

    @Query("SELECT * FROM local_schedule_plan WHERE id = 0")
    suspend fun getLocalSchedulePlan(): LocalSchedulePlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLocalSchedulePlan(plan: LocalSchedulePlanEntity)

    @Query("DELETE FROM local_schedule_plan")
    suspend fun clearLocalSchedulePlan()

    @Query("SELECT * FROM school_classes ORDER BY grade, sortOrder")
    suspend fun getSchoolClasses(): List<SchoolClassEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun putSchoolClasses(classes: List<SchoolClassEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSchoolClass(schoolClass: SchoolClassEntity)

    @Query("SELECT * FROM class_schedules WHERE classId = :classId")
    suspend fun getClassSchedule(classId: String): ClassScheduleEntity?

    @Query("SELECT * FROM class_schedules")
    suspend fun getClassSchedules(): List<ClassScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putClassSchedule(schedule: ClassScheduleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putClassSchedules(schedules: List<ClassScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun archiveLegacyPayload(backup: LegacyPayloadBackupEntity)
}

@Database(
    entities = [
        ScheduleEntity::class,
        EventEntity::class,
        DailyScheduleEntity::class,
        ChangeHistoryEntity::class,
        NetSchoolCacheEntity::class,
        LocalSchedulePlanEntity::class,
        SchoolClassEntity::class,
        ClassScheduleEntity::class,
        LegacyPayloadBackupEntity::class,
        NetSchoolHomeworkStatusEntity::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lessonDao(): LessonDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "lessonly.db",
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                ).build().also { instance = it }
            }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN repeatFrequency TEXT NOT NULL DEFAULT 'ONCE'")
                db.execSQL(
                    "UPDATE events SET repeatFrequency = 'WEEKLY' " +
                        "WHERE weekday IS NOT NULL OR repeatWeekdays != ''",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val oldSchedule = db.query("SELECT text FROM schedule WHERE id = 0").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
                if (oldSchedule != null) {
                    db.execSQL(
                        "UPDATE schedule SET text = ? WHERE id = 0",
                        arrayOf(Schedule.synchronizeBellTimes(oldSchedule)),
                    )
                }
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val oldSchedule = db.query("SELECT text FROM schedule WHERE id = 0").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
                if (oldSchedule != null) {
                    db.execSQL(
                        "UPDATE schedule SET text = ? WHERE id = 0",
                        arrayOf(Schedule.synchronizeBellTimes(oldSchedule)),
                    )
                }
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS netschool_cache (" +
                        "category TEXT PRIMARY KEY NOT NULL, " +
                        "payloadJson TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_schedule_plan (" +
                        "id INTEGER PRIMARY KEY NOT NULL, " +
                        "payloadJson TEXT NOT NULL)",
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS school_classes (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "grade INTEGER NOT NULL, " +
                        "sortOrder INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS class_schedules (" +
                        "classId TEXT NOT NULL PRIMARY KEY, " +
                        "payloadJson TEXT NOT NULL, " +
                        "FOREIGN KEY(classId) REFERENCES school_classes(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS legacy_payload_backups (" +
                        "kind TEXT NOT NULL, " +
                        "recordId TEXT NOT NULL, " +
                        "payloadJson TEXT NOT NULL, " +
                        "archivedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(kind, recordId))",
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS netschool_homework_status (" +
                        "profileId INTEGER NOT NULL, " +
                        "assignmentKey TEXT NOT NULL, " +
                        "completed INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(profileId, assignmentKey))",
                )
            }
        }
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
                db.execSQL("ALTER TABLE events ADD COLUMN externalId TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN profileId INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN syncedAtMillis INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN teacherNames TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE events ADD COLUMN lessonTheme TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE events ADD COLUMN subjectId INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN assignmentIds TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE events ADD COLUMN lessonNumber INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN userModified INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

object DatabaseStore {
    private const val CBOR_STORAGE_PREFIX = "lessonly:cbor:"
    private const val LEGACY_PREFS = "lessonwidget"
    private const val KEY_SCHEDULE = "schedule_text"
    private const val KEY_EVENTS = "events_json"
    private const val KEY_DAILY_SCHEDULES = "daily_schedules_json"
    private val initializationMutex = Mutex()
    @Volatile
    private var initialized = false
    @Volatile
    private var scheduleCache: String? = null
    @Volatile
    private var eventsCache: List<CustomEvent>? = null
    @Volatile
    private var dailySchedulesCache: List<DailySchedule>? = null
    @Volatile
    private var localSchedulePlanCache: LocalSchedulePlan? = null

    private suspend fun initialize(context: Context, dao: LessonDao) {
        if (dao.getSchedule() != null) return
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val schedule = legacy.getString(KEY_SCHEDULE, Schedule.DEFAULT_TEXT)
            ?.let(Schedule::synchronizeBellTimes)
            ?: Schedule.DEFAULT_TEXT
        val events = legacy.getString(KEY_EVENTS, null)?.let(::parseLegacyEvents).orEmpty()
        val dailySchedules = legacy.getString(KEY_DAILY_SCHEDULES, null)?.let(::parseLegacyDailySchedules).orEmpty()
        dao.putSchedule(ScheduleEntity(text = schedule))
        dao.putEvents(events)
        dao.putDailySchedules(dailySchedules)
    }

    private suspend fun ensureInitialized(context: Context, database: AppDatabase, dao: LessonDao) {
        if (initialized) return
        initializationMutex.withLock {
            if (!initialized) {
                database.withTransaction { initialize(context, dao) }
                initialized = true
            }
        }
    }

    private fun <T> read(context: Context, action: suspend (LessonDao) -> T): T = runBlocking {
        withContext(Dispatchers.IO) {
            val database = AppDatabase.get(context)
            val dao = database.lessonDao()
            ensureInitialized(context, database, dao)
            action(dao)
        }
    }

    private fun <T> write(context: Context, action: suspend (LessonDao) -> T): T = read(context) { dao ->
        AppDatabase.get(context).withTransaction { action(dao) }
    }

    fun scheduleText(context: Context): String {
        scheduleCache?.let { return it }
        return read(context) { it.getSchedule()?.text ?: Schedule.DEFAULT_TEXT }
            .also { scheduleCache = it }
    }

    fun saveScheduleText(context: Context, text: String) {
        write(context) {
            it.putSchedule(ScheduleEntity(text = text))
            it.clearLocalSchedulePlan()
        }
        scheduleCache = text
        localSchedulePlanCache = null
    }

    fun localSchedulePlan(context: Context): LocalSchedulePlan {
        localSchedulePlanCache?.let { return it }
        return write(context) { dao ->
            val stored = dao.getLocalSchedulePlan()
            val parsed = try {
                stored?.payloadJson?.let(::decodeLocalSchedulePlan)
            } catch (error: JSONException) {
                if (stored?.payloadJson?.startsWith(CBOR_STORAGE_PREFIX) == true) {
                    throw IllegalStateException("Двоичный план расписания повреждён; данные не изменены.", error)
                }
                android.util.Log.w("LocalSchedulePlan", "Saved schedule JSON is invalid; rebuilding from legacy schedule.", error)
                null
            } catch (error: DateTimeParseException) {
                if (stored?.payloadJson?.startsWith(CBOR_STORAGE_PREFIX) == true) {
                    throw IllegalStateException("Двоичный план расписания повреждён; данные не изменены.", error)
                }
                android.util.Log.w("LocalSchedulePlan", "Saved schedule time is invalid; rebuilding from legacy schedule.", error)
                null
            } catch (error: IllegalArgumentException) {
                if (stored?.payloadJson?.startsWith(CBOR_STORAGE_PREFIX) == true) {
                    throw IllegalStateException("Двоичный план расписания повреждён; данные не изменены.", error)
                }
                android.util.Log.w("LocalSchedulePlan", "Saved schedule values are invalid; rebuilding from legacy schedule.", error)
                null
            }
            val validationError = parsed?.validationError()
            if (stored?.payloadJson?.startsWith(CBOR_STORAGE_PREFIX) == true &&
                (parsed == null || validationError != null)
            ) {
                throw IllegalStateException(
                    "Двоичный план расписания не прошёл проверку; данные не изменены: " +
                        (validationError ?: "ошибка чтения."),
                )
            }
            if (parsed != null && validationError == null) {
                if (stored != null && !stored.payloadJson.startsWith(CBOR_STORAGE_PREFIX)) {
                    dao.archiveLegacyPayload(
                        LegacyPayloadBackupEntity(
                            kind = "local-schedule-plan",
                            recordId = "0",
                            payloadJson = stored.payloadJson,
                            archivedAt = System.currentTimeMillis(),
                        ),
                    )
                    dao.putLocalSchedulePlan(
                        LocalSchedulePlanEntity(
                            payloadJson = encodeStorageJson(
                                "local-schedule-plan",
                                JSONObject(stored.payloadJson),
                            ),
                        ),
                    )
                }
                parsed
            } else {
                if (validationError != null) {
                    android.util.Log.w(
                        "LocalSchedulePlan",
                        "Saved schedule plan failed validation; rebuilding from legacy schedule: $validationError",
                    )
                }
                if (stored != null) {
                    if (!stored.payloadJson.startsWith(CBOR_STORAGE_PREFIX)) {
                        dao.archiveLegacyPayload(
                            LegacyPayloadBackupEntity(
                                kind = "local-schedule-plan",
                                recordId = "0",
                                payloadJson = stored.payloadJson,
                                archivedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                    dao.clearLocalSchedulePlan()
                }
                val text = dao.getSchedule()?.text ?: Schedule.DEFAULT_TEXT
                val parsed = ScheduleParser.parse(text)
                val week = if (parsed.errors.isEmpty() && parsed.lessonCount > 0) {
                    parsed.week
                } else {
                    ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
                }
                LocalSchedulePlan.fromWeek(week).also { plan ->
                    dao.putLocalSchedulePlan(
                        LocalSchedulePlanEntity(payloadJson = encodeLocalSchedulePlan(plan)),
                    )
                }
            }
        }.also { localSchedulePlanCache = it }
    }

    fun saveLocalSchedulePlan(context: Context, plan: LocalSchedulePlan) {
        require(plan.validationError() == null) { plan.validationError() ?: "Расписание некорректно." }
        write(context) {
            it.putLocalSchedulePlan(LocalSchedulePlanEntity(payloadJson = encodeLocalSchedulePlan(plan)))
        }
        localSchedulePlanCache = plan
    }

    fun localSchedulePlanJson(context: Context): String =
        localSchedulePlan(context).toJson().toString()

    fun parseLocalSchedulePlan(json: String): LocalSchedulePlan =
        json.toLocalSchedulePlan()

    fun ensureSchoolClasses(context: Context) {
        write(context) { dao ->
            val known = dao.getSchoolClasses().associateBy { it.id }
            val classes = (SchoolClasses.initial.map { schoolClass ->
                known[schoolClass.id] ?: schoolClass.toEntity()
            } + known.values.filter { stored ->
                SchoolClasses.initial.none { it.id == stored.id }
            }).distinctBy { it.id }
            dao.putSchoolClasses(classes)
        }
    }

    fun schoolClasses(context: Context): List<SchoolClass> {
        ensureSchoolClasses(context)
        return read(context) { dao -> dao.getSchoolClasses().map { it.toModel() } }
    }

    fun classSchedule(context: Context, classId: String): ClassScheduleData? {
        ensureSchoolClasses(context)
        return write(context) { dao ->
            val schoolClass = dao.getSchoolClasses()
                .firstOrNull { it.id == classId }
                ?.toModel()
                ?: return@write null
            dao.getClassSchedule(classId)?.let { entity ->
                entity.toModel(schoolClass).also { model ->
                    if (!entity.payloadJson.startsWith(CBOR_STORAGE_PREFIX)) {
                        dao.archiveLegacyPayload(
                            LegacyPayloadBackupEntity(
                                kind = "class-schedule",
                                recordId = entity.classId,
                                payloadJson = entity.payloadJson,
                                archivedAt = System.currentTimeMillis(),
                            ),
                        )
                        dao.putClassSchedule(
                            entity.copy(
                                payloadJson = encodeStorageJson(
                                    "class-schedule",
                                    JSONObject(entity.payloadJson),
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun allClassSchedules(context: Context): List<ClassScheduleData> {
        ensureSchoolClasses(context)
        return write(context) { dao ->
            val classes = dao.getSchoolClasses().associateBy { it.id }
            val stored = dao.getClassSchedules()
            val models = stored.mapNotNull { entity ->
                classes[entity.classId]?.toModel()?.let { schoolClass ->
                    entity.toModel(schoolClass)
                }
            }
            val legacyPayloads = stored.filterNot {
                it.payloadJson.startsWith(CBOR_STORAGE_PREFIX)
            }
            if (legacyPayloads.isNotEmpty()) {
                legacyPayloads.forEach { entity ->
                    dao.archiveLegacyPayload(
                        LegacyPayloadBackupEntity(
                            kind = "class-schedule",
                            recordId = entity.classId,
                            payloadJson = entity.payloadJson,
                            archivedAt = System.currentTimeMillis(),
                        ),
                    )
                }
                dao.putClassSchedules(
                    legacyPayloads.map { entity ->
                        entity.copy(
                            payloadJson = encodeStorageJson(
                                "class-schedule",
                                JSONObject(entity.payloadJson),
                            ),
                        )
                    },
                )
            }
            models
        }
    }

    fun saveClassSchedule(context: Context, data: ClassScheduleData) {
        require(data.validationError() == null) {
            data.validationError() ?: "Расписание некорректно."
        }
        write(context) { dao ->
            dao.putSchoolClass(data.schoolClass.toEntity())
            dao.putClassSchedule(data.toEntity())
        }
    }

    fun saveClassSchedules(context: Context, schedules: List<ClassScheduleData>) {
        schedules.forEach { data ->
            require(data.validationError() == null) {
                data.validationError() ?: "Расписание некорректно."
            }
        }
        write(context) { dao ->
            dao.putSchoolClasses(schedules.map { it.schoolClass.toEntity() })
            dao.putClassSchedules(schedules.map { it.toEntity() })
        }
    }

    fun addSchoolClass(context: Context, schoolClass: SchoolClass) {
        require(schoolClass.id.isNotBlank() && schoolClass.name.isNotBlank() && schoolClass.grade > 0) {
            "У класса должны быть идентификатор, название и корректная параллель."
        }
        write(context) { dao -> dao.putSchoolClass(schoolClass.toEntity()) }
    }

    fun classSchedulePayload(data: ClassScheduleData): String =
        decodeStorageJson(data.toEntity().payloadJson, "class-schedule").toString()

    fun parseClassSchedulePayload(schoolClass: SchoolClass, payloadJson: String): ClassScheduleData =
        ClassScheduleEntity(schoolClass.id, payloadJson).toModel(schoolClass)

    fun clearLocalSchedulePlan(context: Context) {
        write(context) { it.clearLocalSchedulePlan() }
        localSchedulePlanCache = null
    }

    fun events(context: Context): List<CustomEvent> {
        eventsCache?.let { return it }
        return read(context) { it.getEvents().map { event -> event.toModel() } }
            .also { eventsCache = it }
    }

    fun saveEvents(context: Context, events: List<CustomEvent>) {
        write(context) {
            it.clearEvents()
            it.putEvents(events.map { event -> event.toEntity() })
        }
        eventsCache = events.toList()
    }

    fun dailySchedules(context: Context): List<DailySchedule> {
        dailySchedulesCache?.let { return it }
        return write(context) { dao ->
            val stored = dao.getDailySchedules()
            val models = stored.map { it.toModel() }
            val legacyPayloads = stored.filterNot {
                it.slotsJson.startsWith(CBOR_STORAGE_PREFIX)
            }
            if (legacyPayloads.isNotEmpty()) {
                legacyPayloads.forEach { entity ->
                    dao.archiveLegacyPayload(
                        LegacyPayloadBackupEntity(
                            kind = "daily-schedule-slots",
                            recordId = entity.date,
                            payloadJson = entity.slotsJson,
                            archivedAt = System.currentTimeMillis(),
                        ),
                    )
                }
                dao.putDailySchedules(
                    legacyPayloads.map { entity ->
                        entity.copy(
                            slotsJson = encodeStorageJson(
                                "daily-schedule-slots",
                                JSONObject().put("slots", JSONArray(entity.slotsJson)),
                            ),
                        )
                    },
                )
            }
            models
        }
            .also { dailySchedulesCache = it }
    }

    fun saveDailySchedules(context: Context, schedules: List<DailySchedule>) {
        write(context) {
            it.clearDailySchedules()
            it.putDailySchedules(schedules.map { schedule -> schedule.toEntity() })
        }
        dailySchedulesCache = schedules.toList()
    }

    fun saveHistory(context: Context, snapshot: String) {
        val encoded = encodeStorageJson("change-history", JSONObject(snapshot)).toString()
        write(context) { it.putHistory(ChangeHistoryEntity(snapshotJson = encoded)) }
    }

    fun history(context: Context): String? = write(context) { dao ->
        val stored = dao.getHistory() ?: return@write null
        if (stored.snapshotJson.startsWith(CBOR_STORAGE_PREFIX)) {
            decodeStorageJson(stored.snapshotJson, "change-history").toString()
        } else {
            dao.archiveLegacyPayload(
                LegacyPayloadBackupEntity(
                    kind = "change-history",
                    recordId = "0",
                    payloadJson = stored.snapshotJson,
                    archivedAt = System.currentTimeMillis(),
                ),
            )
            dao.putHistory(
                ChangeHistoryEntity(
                    snapshotJson = encodeStorageJson("change-history", JSONObject(stored.snapshotJson)),
                ),
            )
            stored.snapshotJson
        }
    }

    fun clearHistory(context: Context) {
        write(context) { it.clearHistory() }
    }

    fun netSchoolCache(context: Context, category: String): String? =
        read(context) { it.getNetSchoolCache(category)?.payloadJson }

    fun netSchoolCacheUpdatedAt(context: Context, category: String): Long? =
        read(context) { it.getNetSchoolCache(category)?.updatedAt }

    fun clearNetSchoolCache(context: Context) {
        write(context) { it.clearNetSchoolCache() }
    }

    fun saveNetSchoolCache(
        context: Context,
        category: String,
        payloadJson: String,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        write(context) {
            it.putNetSchoolCache(
                NetSchoolCacheEntity(
                    category = category,
                    payloadJson = payloadJson,
                    updatedAt = updatedAt,
                ),
            )
        }
    }

    fun netSchoolHomeworkStatuses(context: Context, profileId: Int): Set<String> =
        read(context) { dao ->
            dao.getNetSchoolHomeworkStatuses(profileId)
                .filter { it.completed }
                .mapTo(mutableSetOf()) { it.assignmentKey }
        }

    fun setNetSchoolHomeworkStatus(
        context: Context,
        profileId: Int,
        assignmentKey: String,
        completed: Boolean,
    ) {
        write(context) { dao ->
            if (completed) {
                dao.putNetSchoolHomeworkStatus(
                    NetSchoolHomeworkStatusEntity(
                        profileId = profileId,
                        assignmentKey = assignmentKey,
                        completed = true,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            } else {
                dao.deleteNetSchoolHomeworkStatus(profileId, assignmentKey)
            }
        }
    }

    fun clearNetSchoolHomeworkStatuses(context: Context) {
        write(context) { it.clearNetSchoolHomeworkStatuses() }
    }

    fun replaceAll(
        context: Context,
        schedule: String,
        events: List<CustomEvent>,
        dailySchedules: List<DailySchedule>,
        localSchedulePlan: LocalSchedulePlan? = null,
    ) {
        write(context) { dao ->
            dao.putSchedule(ScheduleEntity(text = schedule))
            if (localSchedulePlan == null) {
                dao.clearLocalSchedulePlan()
            } else {
                dao.putLocalSchedulePlan(
                    LocalSchedulePlanEntity(payloadJson = encodeLocalSchedulePlan(localSchedulePlan)),
                )
            }
            dao.clearEvents()
            dao.putEvents(events.map { event -> event.toEntity() })
            dao.clearDailySchedules()
            dao.putDailySchedules(dailySchedules.map { schedule -> schedule.toEntity() })
        }
        scheduleCache = schedule
        localSchedulePlanCache = localSchedulePlan
        eventsCache = events.toList()
        dailySchedulesCache = dailySchedules.toList()
    }

    private fun parseLegacyEvents(raw: String): List<EventEntity> {
        val array = JSONArray(raw)
        return (0 until array.length()).map { index ->
            val event = array.getJSONObject(index)
            val weekday = event.stringOrNull("weekday")
            val repeatFrequency = EventRepeatFrequency.entries.firstOrNull {
                it.name == event.optString("repeatFrequency")
            } ?: if (weekday != null) EventRepeatFrequency.WEEKLY else EventRepeatFrequency.ONCE
            EventEntity(
                id = event.getString("id"),
                title = event.getString("title"),
                start = event.getString("start"),
                end = event.getString("end"),
                date = event.stringOrNull("date"),
                weekday = weekday,
                repeatFrequency = repeatFrequency.name,
                repeatWeekdays = event.stringList("repeatWeekdays"),
                repeatFrom = event.stringOrNull("repeatFrom"),
                repeatUntil = event.stringOrNull("repeatUntil"),
                excludedDates = event.stringList("excludedDates"),
            )
        }
    }

    private fun JSONObject.stringList(key: String): String =
        optJSONArray(key)?.let { array ->
            (0 until array.length()).joinToString(",") { array.getString(it) }
        } ?: optString(key).takeIf { it.isNotEmpty() && it != "null" }.orEmpty()

    private fun JSONObject.stringOrNull(key: String): String? =
        optString(key).takeIf { it.isNotEmpty() && it != "null" }

    private fun parseLegacyDailySchedules(raw: String): List<DailyScheduleEntity> {
        val array = JSONArray(raw)
        return (0 until array.length()).map { index ->
            val schedule = array.getJSONObject(index)
            val slots = schedule.getJSONArray("slots")
            val slotsJson = JSONArray().apply {
                for (slotIndex in 0 until slots.length()) {
                    put(slots.getJSONObject(slotIndex))
                }
            }
            DailyScheduleEntity(schedule.getString("date"), slotsJson.toString())
        }
    }

    private fun CustomEvent.toEntity() = EventEntity(
        id = id,
        title = title,
        start = start.toString(),
        end = end.toString(),
        date = date?.toString(),
        weekday = weekday?.name,
        repeatFrequency = repeatFrequency.name,
        repeatWeekdays = repeatWeekdays.sortedBy { it.value }.joinToString(",") { it.name },
        repeatFrom = repeatFrom?.toString(),
        repeatUntil = repeatUntil?.toString(),
        excludedDates = excludedDates.sorted().joinToString(","),
        source = source.name,
        externalId = externalId,
        profileId = profileId,
        syncedAtMillis = syncedAtMillis,
        teacherNames = teacherNames.joinToString("|"),
        lessonTheme = lessonTheme,
        subjectId = subjectId,
        assignmentIds = assignmentIds.joinToString(","),
        lessonNumber = lessonNumber,
        userModified = userModified,
    )

    private fun EventEntity.toModel() = CustomEvent(
        id = id,
        title = title,
        start = LocalTime.parse(start),
        end = LocalTime.parse(end),
        date = date?.let(LocalDate::parse),
        weekday = weekday?.let(DayOfWeek::valueOf),
        repeatFrequency = EventRepeatFrequency.valueOf(repeatFrequency),
        repeatWeekdays = repeatWeekdays.split(',').filter(String::isNotBlank).map(DayOfWeek::valueOf).toSet(),
        repeatFrom = repeatFrom?.let(LocalDate::parse),
        repeatUntil = repeatUntil?.let(LocalDate::parse),
        excludedDates = excludedDates.split(',').filter(String::isNotBlank).map(LocalDate::parse).toSet(),
        source = EventSource.entries.firstOrNull { it.name == source } ?: EventSource.MANUAL,
        externalId = externalId,
        profileId = profileId,
        syncedAtMillis = syncedAtMillis,
        teacherNames = teacherNames.split('|').filter(String::isNotBlank),
        lessonTheme = lessonTheme,
        subjectId = subjectId,
        assignmentIds = assignmentIds.split(',').mapNotNull(String::toIntOrNull),
        lessonNumber = lessonNumber,
        userModified = userModified,
    )

    private fun DailySchedule.toEntity(): DailyScheduleEntity {
        val data = JSONObject().put("slots", JSONArray().apply {
            slots.forEach { slot ->
                put(JSONObject().apply {
                    put("number", slot.number)
                    put("start", slot.start.toString())
                    put("end", slot.end.toString())
                    if (slot.subject != null) put("subject", slot.subject)
                    slot.room?.let { put("room", it) }
                })
            }
        })
        return DailyScheduleEntity(
            date = date.toString(),
            slotsJson = encodeStorageJson("daily-schedule-slots", data),
        )
    }

    private fun DailyScheduleEntity.toModel(): DailySchedule {
        val slots = if (slotsJson.startsWith(CBOR_STORAGE_PREFIX)) {
            decodeStorageJson(slotsJson, "daily-schedule-slots").getJSONArray("slots")
        } else {
            JSONArray(slotsJson)
        }
        return DailySchedule(
            date = LocalDate.parse(date),
            slots = (0 until slots.length()).map { index ->
                val slot = slots.getJSONObject(index)
                DailySlot(
                    number = slot.getInt("number"),
                    start = LocalTime.parse(slot.getString("start")),
                    end = LocalTime.parse(slot.getString("end")),
                    subject = slot.optString("subject").takeIf { it.isNotEmpty() },
                    room = slot.optString("room").takeIf(String::isNotBlank),
                )
            },
        )
    }

    private fun LocalSchedulePlan.toJson() = JSONObject().apply {
        put("classId", classId)
        put("schedules", JSONArray().apply {
            schedules.forEach { schedule ->
                put(JSONObject().apply {
                    put("id", schedule.id)
                    put("name", schedule.name)
                    put("bells", JSONArray().apply {
                        schedule.bells.forEach { bell ->
                            put(JSONObject().apply {
                                put("start", bell.start.toString())
                                put("end", bell.end.toString())
                                put("numbered", bell.isNumberedLesson)
                            })
                        }
                    })
                })
            }
        })
        put("defaultScheduleId", defaultScheduleId)
        put("weekdayScheduleIds", JSONObject().apply {
            weekdayScheduleIds.forEach { (day, id) -> put(day.name, id) }
        })
        put("dateScheduleIds", JSONObject().apply {
            dateScheduleIds.forEach { (date, id) -> put(date.toString(), id) }
        })
        put("subjectsByDay", JSONObject().apply {
            subjectsByDay.forEach { (day, subjects) ->
                put(day.name, JSONArray(subjects))
            }
        })
        put("lessonDetailsByDay", JSONObject().apply {
            lessonDetailsByDay.forEach { (day, details) ->
                put(day.name, JSONArray().apply {
                    details.forEach { detail ->
                        put(JSONObject().apply {
                            put("id", detail.id)
                            detail.room?.let { put("room", it) }
                            put("status", detail.status.name)
                            detail.lessonNumber?.let { put("lessonNumber", it) }
                        })
                    }
                })
            }
        })
    }

    private fun SchoolClass.toEntity() =
        SchoolClassEntity(
            id = id,
            name = name,
            grade = grade,
            sortOrder = SchoolClasses.initial.indexOfFirst { it.id == id }
                .takeIf { it >= 0 } ?: Int.MAX_VALUE,
        )

    private fun SchoolClassEntity.toModel() = SchoolClass(id = id, name = name, grade = grade)

    private fun ClassScheduleData.toEntity(): ClassScheduleEntity {
        val data = JSONObject().apply {
            put("plan", plan.toJson())
            put("events", JSONArray().apply {
                events.forEach { event ->
                    val entity = event.toEntity()
                    put(JSONObject().apply {
                        put("id", entity.id)
                        put("title", entity.title)
                        put("start", entity.start)
                        put("end", entity.end)
                        entity.date?.let { put("date", it) }
                        entity.weekday?.let { put("weekday", it) }
                        put("repeatFrequency", entity.repeatFrequency)
                        put("repeatWeekdays", entity.repeatWeekdays)
                        entity.repeatFrom?.let { put("repeatFrom", it) }
                        entity.repeatUntil?.let { put("repeatUntil", it) }
                        put("excludedDates", entity.excludedDates)
                        put("source", entity.source)
                        entity.externalId?.let { put("externalId", it) }
                        entity.profileId?.let { put("profileId", it) }
                        entity.syncedAtMillis?.let { put("syncedAtMillis", it) }
                        put("teacherNames", entity.teacherNames)
                        put("lessonTheme", entity.lessonTheme)
                        entity.subjectId?.let { put("subjectId", it) }
                        put("assignmentIds", entity.assignmentIds)
                        entity.lessonNumber?.let { put("lessonNumber", it) }
                        put("userModified", entity.userModified)
                    })
                }
            })
            put("dailySchedules", JSONArray().apply {
                dailySchedules.forEach { schedule ->
                    val entity = schedule.toEntity()
                    put(JSONObject().apply {
                        put("date", entity.date)
                        put(
                            "slots",
                            decodeStorageJson(entity.slotsJson, "daily-schedule-slots")
                                .getJSONArray("slots"),
                        )
                    })
                }
            })
        }
        return ClassScheduleEntity(
            classId = schoolClass.id,
            payloadJson = encodeStorageJson("class-schedule", data),
        )
    }

    private fun ClassScheduleEntity.toModel(schoolClass: SchoolClass): ClassScheduleData {
        val json = decodeStorageJson(payloadJson, "class-schedule")
        val eventArray = json.getJSONArray("events")
        val dailyArray = json.getJSONArray("dailySchedules")
        return ClassScheduleData(
            schoolClass = schoolClass,
            plan = json.getJSONObject("plan").toString().toLocalSchedulePlan(),
            events = (0 until eventArray.length()).map { index ->
                val event = eventArray.getJSONObject(index)
                EventEntity(
                    id = event.getString("id"),
                    title = event.getString("title"),
                    start = event.getString("start"),
                    end = event.getString("end"),
                    date = event.stringOrNull("date"),
                    weekday = event.stringOrNull("weekday"),
                    repeatFrequency = event.optString("repeatFrequency", EventRepeatFrequency.ONCE.name),
                    repeatWeekdays = event.optString("repeatWeekdays"),
                    repeatFrom = event.stringOrNull("repeatFrom"),
                    repeatUntil = event.stringOrNull("repeatUntil"),
                    excludedDates = event.optString("excludedDates"),
                    source = event.optString("source", "MANUAL"),
                    externalId = event.stringOrNull("externalId"),
                    profileId = event.optInt("profileId").takeIf { it > 0 },
                    syncedAtMillis = event.optLong("syncedAtMillis").takeIf { it > 0 },
                    teacherNames = event.optString("teacherNames"),
                    lessonTheme = event.optString("lessonTheme"),
                    subjectId = event.optInt("subjectId").takeIf { it > 0 },
                    assignmentIds = event.optString("assignmentIds"),
                    lessonNumber = event.optInt("lessonNumber").takeIf { it > 0 },
                    userModified = event.optBoolean("userModified", false),
                ).toModel()
            },
            dailySchedules = (0 until dailyArray.length()).map { index ->
                val schedule = dailyArray.getJSONObject(index)
                DailyScheduleEntity(
                    date = schedule.getString("date"),
                    slotsJson = schedule.getJSONArray("slots").toString(),
                ).toModel()
            },
        )
    }

    private fun String.toLocalSchedulePlan(): LocalSchedulePlan {
        val json = JSONObject(this)
        val schedulesJson = json.getJSONArray("schedules")
        val schedules = (0 until schedulesJson.length()).map { index ->
            val item = schedulesJson.getJSONObject(index)
            val bellsJson = item.getJSONArray("bells")
            BellSchedule(
                id = item.getString("id"),
                name = item.getString("name"),
                bells = (0 until bellsJson.length()).map { bellIndex ->
                    val bell = bellsJson.getJSONObject(bellIndex)
                    LessonBell(
                        start = LocalTime.parse(bell.getString("start")),
                        end = LocalTime.parse(bell.getString("end")),
                        isNumberedLesson = bell.optBoolean("numbered", true),
                    )
                },
            )
        }
        val weekdayJson = json.getJSONObject("weekdayScheduleIds")
        val weekdays = DayOfWeek.entries.mapNotNull { day ->
            weekdayJson.optString(day.name).takeIf(String::isNotBlank)?.let { day to it }
        }.toMap()
        val dateJson = json.getJSONObject("dateScheduleIds")
        val dates = dateJson.keys().asSequence().associate { key ->
            LocalDate.parse(key) to dateJson.getString(key)
        }
        val subjectsJson = json.getJSONObject("subjectsByDay")
        val subjects = DayOfWeek.entries.mapNotNull { day ->
            subjectsJson.optJSONArray(day.name)?.let { array ->
                day to (0 until array.length()).map(array::getString)
            }
        }.toMap()
        val detailsJson = json.optJSONObject("lessonDetailsByDay")
        val details = DayOfWeek.entries.mapNotNull { day ->
            detailsJson?.optJSONArray(day.name)?.let { array ->
                day to (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    LessonDetails(
                        id = item.getString("id"),
                        room = item.optString("room").takeIf(String::isNotBlank),
                        status = LessonStatus.entries.firstOrNull {
                            it.name == item.optString("status")
                        } ?: LessonStatus.SCHEDULED,
                        lessonNumber = item.optInt("lessonNumber").takeIf { item.has("lessonNumber") },
                    )
                }
            }
        }.toMap()
        return LocalSchedulePlan(
            schedules = schedules,
            defaultScheduleId = json.getString("defaultScheduleId"),
            weekdayScheduleIds = weekdays,
            dateScheduleIds = dates,
            subjectsByDay = subjects,
            lessonDetailsByDay = details,
            classId = json.optString("classId").takeIf(String::isNotBlank) ?: "legacy",
        ).also { plan ->
            require(plan.validationError() == null) {
                plan.validationError() ?: "Сохранённое расписание некорректно."
            }
        }
    }

    private fun encodeLocalSchedulePlan(plan: LocalSchedulePlan): String =
        encodeStorageJson("local-schedule-plan", plan.toJson())

    private fun decodeLocalSchedulePlan(value: String): LocalSchedulePlan =
        if (value.startsWith(CBOR_STORAGE_PREFIX)) {
            decodeStorageJson(value, "local-schedule-plan").toString().toLocalSchedulePlan()
        } else {
            value.toLocalSchedulePlan()
        }

    private fun encodeStorageJson(type: String, data: JSONObject): String {
        val archive = LessonlyFileFormat.encode(
            mapOf(
                "storageType" to type,
                "data" to data.toCborMap(),
            ),
        )
        return CBOR_STORAGE_PREFIX + Base64.encodeToString(archive, Base64.NO_WRAP)
    }

    private fun decodeStorageJson(value: String, expectedType: String): JSONObject {
        if (!value.startsWith(CBOR_STORAGE_PREFIX)) return JSONObject(value)
        val archive = try {
            Base64.decode(value.removePrefix(CBOR_STORAGE_PREFIX), Base64.NO_WRAP)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Повреждённые двоичные данные расписания.", error)
        }
        val document = LessonlyFileFormat.decode(archive)
        require(document.payload["storageType"] == expectedType) {
            "Тип двоичных данных не совпадает с ожидаемым."
        }
        val data = document.payload["data"] as? Map<*, *>
            ?: throw IllegalArgumentException("В двоичных данных отсутствует полезная нагрузка.")
        return data.entries.associate { (key, nested) ->
            (key as? String ?: throw IllegalArgumentException("В двоичных данных найдено поле без имени.")) to nested
        }.toBackupJson()
    }
}
