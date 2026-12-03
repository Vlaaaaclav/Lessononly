package ru.lessonwidget

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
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

@Entity(tableName = "local_schedule_plan")
data class LocalSchedulePlanEntity(
    @PrimaryKey val id: Int = 0,
    val payloadJson: String,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putNetSchoolCache(cache: NetSchoolCacheEntity)

    @Query("SELECT * FROM local_schedule_plan WHERE id = 0")
    suspend fun getLocalSchedulePlan(): LocalSchedulePlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLocalSchedulePlan(plan: LocalSchedulePlanEntity)

    @Query("DELETE FROM local_schedule_plan")
    suspend fun clearLocalSchedulePlan()
}

@Database(
    entities = [
        ScheduleEntity::class,
        EventEntity::class,
        DailyScheduleEntity::class,
        ChangeHistoryEntity::class,
        NetSchoolCacheEntity::class,
        LocalSchedulePlanEntity::class,
    ],
    version = 6,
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
    }
}

object DatabaseStore {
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
                stored?.payloadJson?.toLocalSchedulePlan()
            } catch (error: JSONException) {
                android.util.Log.w("LocalSchedulePlan", "Saved schedule JSON is invalid; rebuilding from legacy schedule.", error)
                null
            } catch (error: DateTimeParseException) {
                android.util.Log.w("LocalSchedulePlan", "Saved schedule time is invalid; rebuilding from legacy schedule.", error)
                null
            } catch (error: IllegalArgumentException) {
                android.util.Log.w("LocalSchedulePlan", "Saved schedule values are invalid; rebuilding from legacy schedule.", error)
                null
            }
            val validationError = parsed?.validationError()
            if (parsed != null && validationError == null) {
                parsed
            } else {
                if (validationError != null) {
                    android.util.Log.w(
                        "LocalSchedulePlan",
                        "Saved schedule plan failed validation; rebuilding from legacy schedule: $validationError",
                    )
                }
                if (stored != null) dao.clearLocalSchedulePlan()
                val text = dao.getSchedule()?.text ?: Schedule.DEFAULT_TEXT
                val parsed = ScheduleParser.parse(text)
                val week = if (parsed.errors.isEmpty() && parsed.lessonCount > 0) {
                    parsed.week
                } else {
                    ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
                }
                LocalSchedulePlan.fromWeek(week).also { plan ->
                    dao.putLocalSchedulePlan(LocalSchedulePlanEntity(payloadJson = plan.toJson().toString()))
                }
            }
        }.also { localSchedulePlanCache = it }
    }

    fun saveLocalSchedulePlan(context: Context, plan: LocalSchedulePlan) {
        require(plan.validationError() == null) { plan.validationError() ?: "Расписание некорректно." }
        write(context) {
            it.putLocalSchedulePlan(LocalSchedulePlanEntity(payloadJson = plan.toJson().toString()))
        }
        localSchedulePlanCache = plan
    }

    fun localSchedulePlanJson(context: Context): String =
        localSchedulePlan(context).toJson().toString()

    fun parseLocalSchedulePlan(json: String): LocalSchedulePlan =
        json.toLocalSchedulePlan()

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
        return read(context) { it.getDailySchedules().map { schedule -> schedule.toModel() } }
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
        write(context) { it.putHistory(ChangeHistoryEntity(snapshotJson = snapshot)) }
    }

    fun history(context: Context): String? =
        read(context) { it.getHistory()?.snapshotJson }

    fun clearHistory(context: Context) {
        write(context) { it.clearHistory() }
    }

    fun netSchoolCache(context: Context, category: String): String? =
        read(context) { it.getNetSchoolCache(category)?.payloadJson }

    fun saveNetSchoolCache(context: Context, category: String, payloadJson: String) {
        write(context) {
            it.putNetSchoolCache(
                NetSchoolCacheEntity(
                    category = category,
                    payloadJson = payloadJson,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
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
                    LocalSchedulePlanEntity(payloadJson = localSchedulePlan.toJson().toString()),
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
    )

    private fun DailySchedule.toEntity() = DailyScheduleEntity(
        date = date.toString(),
        slotsJson = JSONArray().apply {
            slots.forEach { slot ->
                put(JSONObject().apply {
                    put("number", slot.number)
                    put("start", slot.start.toString())
                    put("end", slot.end.toString())
                    if (slot.subject != null) put("subject", slot.subject)
                })
            }
        }.toString(),
    )

    private fun DailyScheduleEntity.toModel(): DailySchedule {
        val slots = JSONArray(slotsJson)
        return DailySchedule(
            date = LocalDate.parse(date),
            slots = (0 until slots.length()).map { index ->
                val slot = slots.getJSONObject(index)
                DailySlot(
                    number = slot.getInt("number"),
                    start = LocalTime.parse(slot.getString("start")),
                    end = LocalTime.parse(slot.getString("end")),
                    subject = slot.optString("subject").takeIf { it.isNotEmpty() },
                )
            },
        )
    }

    private fun LocalSchedulePlan.toJson() = JSONObject().apply {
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
        return LocalSchedulePlan(
            schedules = schedules,
            defaultScheduleId = json.getString("defaultScheduleId"),
            weekdayScheduleIds = weekdays,
            dateScheduleIds = dates,
            subjectsByDay = subjects,
        ).also { plan ->
            require(plan.validationError() == null) {
                plan.validationError() ?: "Сохранённое расписание некорректно."
            }
        }
    }
}
