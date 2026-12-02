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
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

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
}

@Database(
    entities = [
        ScheduleEntity::class,
        EventEntity::class,
        DailyScheduleEntity::class,
        ChangeHistoryEntity::class,
    ],
    version = 2,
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
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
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

    private suspend fun initialize(context: Context, dao: LessonDao) {
        if (dao.getSchedule() != null) return
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val schedule = legacy.getString(KEY_SCHEDULE, Schedule.DEFAULT_TEXT) ?: Schedule.DEFAULT_TEXT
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
        write(context) { it.putSchedule(ScheduleEntity(text = text)) }
        scheduleCache = text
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

    fun replaceAll(
        context: Context,
        schedule: String,
        events: List<CustomEvent>,
        dailySchedules: List<DailySchedule>,
    ) {
        write(context) { dao ->
            dao.putSchedule(ScheduleEntity(text = schedule))
            dao.clearEvents()
            dao.putEvents(events.map { event -> event.toEntity() })
            dao.clearDailySchedules()
            dao.putDailySchedules(dailySchedules.map { schedule -> schedule.toEntity() })
        }
        scheduleCache = schedule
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
}
