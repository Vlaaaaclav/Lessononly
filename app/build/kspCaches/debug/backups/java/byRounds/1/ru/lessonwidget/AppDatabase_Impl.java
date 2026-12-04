package ru.lessonwidget;

import androidx.annotation.NonNull;
import androidx.room.DatabaseConfiguration;
import androidx.room.InvalidationTracker;
import androidx.room.RoomDatabase;
import androidx.room.RoomOpenHelper;
import androidx.room.migration.AutoMigrationSpec;
import androidx.room.migration.Migration;
import androidx.room.util.DBUtil;
import androidx.room.util.TableInfo;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.Generated;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class AppDatabase_Impl extends AppDatabase {
  private volatile LessonDao _lessonDao;

  @Override
  @NonNull
  protected SupportSQLiteOpenHelper createOpenHelper(@NonNull final DatabaseConfiguration config) {
    final SupportSQLiteOpenHelper.Callback _openCallback = new RoomOpenHelper(config, new RoomOpenHelper.Delegate(9) {
      @Override
      public void createAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `schedule` (`id` INTEGER NOT NULL, `text` TEXT NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `events` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `start` TEXT NOT NULL, `end` TEXT NOT NULL, `date` TEXT, `weekday` TEXT, `repeatFrequency` TEXT NOT NULL DEFAULT 'ONCE', `repeatWeekdays` TEXT NOT NULL, `repeatFrom` TEXT, `repeatUntil` TEXT, `excludedDates` TEXT NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `daily_schedules` (`date` TEXT NOT NULL, `slotsJson` TEXT NOT NULL, PRIMARY KEY(`date`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `change_history` (`id` INTEGER NOT NULL, `snapshotJson` TEXT NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `netschool_cache` (`category` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`category`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `local_schedule_plan` (`id` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `school_classes` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `grade` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `class_schedules` (`classId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`classId`), FOREIGN KEY(`classId`) REFERENCES `school_classes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )");
        db.execSQL("CREATE TABLE IF NOT EXISTS `legacy_payload_backups` (`kind` TEXT NOT NULL, `recordId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, `archivedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`, `recordId`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS `netschool_homework_status` (`profileId` INTEGER NOT NULL, `assignmentKey` TEXT NOT NULL, `completed` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `assignmentKey`))");
        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)");
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '69ef092982b1f60f411458790ebf47a5')");
      }

      @Override
      public void dropAllTables(@NonNull final SupportSQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS `schedule`");
        db.execSQL("DROP TABLE IF EXISTS `events`");
        db.execSQL("DROP TABLE IF EXISTS `daily_schedules`");
        db.execSQL("DROP TABLE IF EXISTS `change_history`");
        db.execSQL("DROP TABLE IF EXISTS `netschool_cache`");
        db.execSQL("DROP TABLE IF EXISTS `local_schedule_plan`");
        db.execSQL("DROP TABLE IF EXISTS `school_classes`");
        db.execSQL("DROP TABLE IF EXISTS `class_schedules`");
        db.execSQL("DROP TABLE IF EXISTS `legacy_payload_backups`");
        db.execSQL("DROP TABLE IF EXISTS `netschool_homework_status`");
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onDestructiveMigration(db);
          }
        }
      }

      @Override
      public void onCreate(@NonNull final SupportSQLiteDatabase db) {
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onCreate(db);
          }
        }
      }

      @Override
      public void onOpen(@NonNull final SupportSQLiteDatabase db) {
        mDatabase = db;
        db.execSQL("PRAGMA foreign_keys = ON");
        internalInitInvalidationTracker(db);
        final List<? extends RoomDatabase.Callback> _callbacks = mCallbacks;
        if (_callbacks != null) {
          for (RoomDatabase.Callback _callback : _callbacks) {
            _callback.onOpen(db);
          }
        }
      }

      @Override
      public void onPreMigrate(@NonNull final SupportSQLiteDatabase db) {
        DBUtil.dropFtsSyncTriggers(db);
      }

      @Override
      public void onPostMigrate(@NonNull final SupportSQLiteDatabase db) {
      }

      @Override
      @NonNull
      public RoomOpenHelper.ValidationResult onValidateSchema(
          @NonNull final SupportSQLiteDatabase db) {
        final HashMap<String, TableInfo.Column> _columnsSchedule = new HashMap<String, TableInfo.Column>(2);
        _columnsSchedule.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsSchedule.put("text", new TableInfo.Column("text", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysSchedule = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesSchedule = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoSchedule = new TableInfo("schedule", _columnsSchedule, _foreignKeysSchedule, _indicesSchedule);
        final TableInfo _existingSchedule = TableInfo.read(db, "schedule");
        if (!_infoSchedule.equals(_existingSchedule)) {
          return new RoomOpenHelper.ValidationResult(false, "schedule(ru.lessonwidget.ScheduleEntity).\n"
                  + " Expected:\n" + _infoSchedule + "\n"
                  + " Found:\n" + _existingSchedule);
        }
        final HashMap<String, TableInfo.Column> _columnsEvents = new HashMap<String, TableInfo.Column>(11);
        _columnsEvents.put("id", new TableInfo.Column("id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("title", new TableInfo.Column("title", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("start", new TableInfo.Column("start", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("end", new TableInfo.Column("end", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("date", new TableInfo.Column("date", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("weekday", new TableInfo.Column("weekday", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("repeatFrequency", new TableInfo.Column("repeatFrequency", "TEXT", true, 0, "'ONCE'", TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("repeatWeekdays", new TableInfo.Column("repeatWeekdays", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("repeatFrom", new TableInfo.Column("repeatFrom", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("repeatUntil", new TableInfo.Column("repeatUntil", "TEXT", false, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsEvents.put("excludedDates", new TableInfo.Column("excludedDates", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysEvents = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesEvents = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoEvents = new TableInfo("events", _columnsEvents, _foreignKeysEvents, _indicesEvents);
        final TableInfo _existingEvents = TableInfo.read(db, "events");
        if (!_infoEvents.equals(_existingEvents)) {
          return new RoomOpenHelper.ValidationResult(false, "events(ru.lessonwidget.EventEntity).\n"
                  + " Expected:\n" + _infoEvents + "\n"
                  + " Found:\n" + _existingEvents);
        }
        final HashMap<String, TableInfo.Column> _columnsDailySchedules = new HashMap<String, TableInfo.Column>(2);
        _columnsDailySchedules.put("date", new TableInfo.Column("date", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsDailySchedules.put("slotsJson", new TableInfo.Column("slotsJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysDailySchedules = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesDailySchedules = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoDailySchedules = new TableInfo("daily_schedules", _columnsDailySchedules, _foreignKeysDailySchedules, _indicesDailySchedules);
        final TableInfo _existingDailySchedules = TableInfo.read(db, "daily_schedules");
        if (!_infoDailySchedules.equals(_existingDailySchedules)) {
          return new RoomOpenHelper.ValidationResult(false, "daily_schedules(ru.lessonwidget.DailyScheduleEntity).\n"
                  + " Expected:\n" + _infoDailySchedules + "\n"
                  + " Found:\n" + _existingDailySchedules);
        }
        final HashMap<String, TableInfo.Column> _columnsChangeHistory = new HashMap<String, TableInfo.Column>(2);
        _columnsChangeHistory.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsChangeHistory.put("snapshotJson", new TableInfo.Column("snapshotJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysChangeHistory = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesChangeHistory = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoChangeHistory = new TableInfo("change_history", _columnsChangeHistory, _foreignKeysChangeHistory, _indicesChangeHistory);
        final TableInfo _existingChangeHistory = TableInfo.read(db, "change_history");
        if (!_infoChangeHistory.equals(_existingChangeHistory)) {
          return new RoomOpenHelper.ValidationResult(false, "change_history(ru.lessonwidget.ChangeHistoryEntity).\n"
                  + " Expected:\n" + _infoChangeHistory + "\n"
                  + " Found:\n" + _existingChangeHistory);
        }
        final HashMap<String, TableInfo.Column> _columnsNetschoolCache = new HashMap<String, TableInfo.Column>(3);
        _columnsNetschoolCache.put("category", new TableInfo.Column("category", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsNetschoolCache.put("payloadJson", new TableInfo.Column("payloadJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsNetschoolCache.put("updatedAt", new TableInfo.Column("updatedAt", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysNetschoolCache = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesNetschoolCache = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoNetschoolCache = new TableInfo("netschool_cache", _columnsNetschoolCache, _foreignKeysNetschoolCache, _indicesNetschoolCache);
        final TableInfo _existingNetschoolCache = TableInfo.read(db, "netschool_cache");
        if (!_infoNetschoolCache.equals(_existingNetschoolCache)) {
          return new RoomOpenHelper.ValidationResult(false, "netschool_cache(ru.lessonwidget.NetSchoolCacheEntity).\n"
                  + " Expected:\n" + _infoNetschoolCache + "\n"
                  + " Found:\n" + _existingNetschoolCache);
        }
        final HashMap<String, TableInfo.Column> _columnsLocalSchedulePlan = new HashMap<String, TableInfo.Column>(2);
        _columnsLocalSchedulePlan.put("id", new TableInfo.Column("id", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLocalSchedulePlan.put("payloadJson", new TableInfo.Column("payloadJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysLocalSchedulePlan = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesLocalSchedulePlan = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoLocalSchedulePlan = new TableInfo("local_schedule_plan", _columnsLocalSchedulePlan, _foreignKeysLocalSchedulePlan, _indicesLocalSchedulePlan);
        final TableInfo _existingLocalSchedulePlan = TableInfo.read(db, "local_schedule_plan");
        if (!_infoLocalSchedulePlan.equals(_existingLocalSchedulePlan)) {
          return new RoomOpenHelper.ValidationResult(false, "local_schedule_plan(ru.lessonwidget.LocalSchedulePlanEntity).\n"
                  + " Expected:\n" + _infoLocalSchedulePlan + "\n"
                  + " Found:\n" + _existingLocalSchedulePlan);
        }
        final HashMap<String, TableInfo.Column> _columnsSchoolClasses = new HashMap<String, TableInfo.Column>(4);
        _columnsSchoolClasses.put("id", new TableInfo.Column("id", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsSchoolClasses.put("name", new TableInfo.Column("name", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsSchoolClasses.put("grade", new TableInfo.Column("grade", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsSchoolClasses.put("sortOrder", new TableInfo.Column("sortOrder", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysSchoolClasses = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesSchoolClasses = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoSchoolClasses = new TableInfo("school_classes", _columnsSchoolClasses, _foreignKeysSchoolClasses, _indicesSchoolClasses);
        final TableInfo _existingSchoolClasses = TableInfo.read(db, "school_classes");
        if (!_infoSchoolClasses.equals(_existingSchoolClasses)) {
          return new RoomOpenHelper.ValidationResult(false, "school_classes(ru.lessonwidget.SchoolClassEntity).\n"
                  + " Expected:\n" + _infoSchoolClasses + "\n"
                  + " Found:\n" + _existingSchoolClasses);
        }
        final HashMap<String, TableInfo.Column> _columnsClassSchedules = new HashMap<String, TableInfo.Column>(2);
        _columnsClassSchedules.put("classId", new TableInfo.Column("classId", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsClassSchedules.put("payloadJson", new TableInfo.Column("payloadJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysClassSchedules = new HashSet<TableInfo.ForeignKey>(1);
        _foreignKeysClassSchedules.add(new TableInfo.ForeignKey("school_classes", "CASCADE", "NO ACTION", Arrays.asList("classId"), Arrays.asList("id")));
        final HashSet<TableInfo.Index> _indicesClassSchedules = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoClassSchedules = new TableInfo("class_schedules", _columnsClassSchedules, _foreignKeysClassSchedules, _indicesClassSchedules);
        final TableInfo _existingClassSchedules = TableInfo.read(db, "class_schedules");
        if (!_infoClassSchedules.equals(_existingClassSchedules)) {
          return new RoomOpenHelper.ValidationResult(false, "class_schedules(ru.lessonwidget.ClassScheduleEntity).\n"
                  + " Expected:\n" + _infoClassSchedules + "\n"
                  + " Found:\n" + _existingClassSchedules);
        }
        final HashMap<String, TableInfo.Column> _columnsLegacyPayloadBackups = new HashMap<String, TableInfo.Column>(4);
        _columnsLegacyPayloadBackups.put("kind", new TableInfo.Column("kind", "TEXT", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLegacyPayloadBackups.put("recordId", new TableInfo.Column("recordId", "TEXT", true, 2, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLegacyPayloadBackups.put("payloadJson", new TableInfo.Column("payloadJson", "TEXT", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsLegacyPayloadBackups.put("archivedAt", new TableInfo.Column("archivedAt", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysLegacyPayloadBackups = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesLegacyPayloadBackups = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoLegacyPayloadBackups = new TableInfo("legacy_payload_backups", _columnsLegacyPayloadBackups, _foreignKeysLegacyPayloadBackups, _indicesLegacyPayloadBackups);
        final TableInfo _existingLegacyPayloadBackups = TableInfo.read(db, "legacy_payload_backups");
        if (!_infoLegacyPayloadBackups.equals(_existingLegacyPayloadBackups)) {
          return new RoomOpenHelper.ValidationResult(false, "legacy_payload_backups(ru.lessonwidget.LegacyPayloadBackupEntity).\n"
                  + " Expected:\n" + _infoLegacyPayloadBackups + "\n"
                  + " Found:\n" + _existingLegacyPayloadBackups);
        }
        final HashMap<String, TableInfo.Column> _columnsNetschoolHomeworkStatus = new HashMap<String, TableInfo.Column>(4);
        _columnsNetschoolHomeworkStatus.put("profileId", new TableInfo.Column("profileId", "INTEGER", true, 1, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsNetschoolHomeworkStatus.put("assignmentKey", new TableInfo.Column("assignmentKey", "TEXT", true, 2, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsNetschoolHomeworkStatus.put("completed", new TableInfo.Column("completed", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        _columnsNetschoolHomeworkStatus.put("updatedAt", new TableInfo.Column("updatedAt", "INTEGER", true, 0, null, TableInfo.CREATED_FROM_ENTITY));
        final HashSet<TableInfo.ForeignKey> _foreignKeysNetschoolHomeworkStatus = new HashSet<TableInfo.ForeignKey>(0);
        final HashSet<TableInfo.Index> _indicesNetschoolHomeworkStatus = new HashSet<TableInfo.Index>(0);
        final TableInfo _infoNetschoolHomeworkStatus = new TableInfo("netschool_homework_status", _columnsNetschoolHomeworkStatus, _foreignKeysNetschoolHomeworkStatus, _indicesNetschoolHomeworkStatus);
        final TableInfo _existingNetschoolHomeworkStatus = TableInfo.read(db, "netschool_homework_status");
        if (!_infoNetschoolHomeworkStatus.equals(_existingNetschoolHomeworkStatus)) {
          return new RoomOpenHelper.ValidationResult(false, "netschool_homework_status(ru.lessonwidget.NetSchoolHomeworkStatusEntity).\n"
                  + " Expected:\n" + _infoNetschoolHomeworkStatus + "\n"
                  + " Found:\n" + _existingNetschoolHomeworkStatus);
        }
        return new RoomOpenHelper.ValidationResult(true, null);
      }
    }, "69ef092982b1f60f411458790ebf47a5", "c4cef72df26ca3a82d3add3bdb4c769d");
    final SupportSQLiteOpenHelper.Configuration _sqliteConfig = SupportSQLiteOpenHelper.Configuration.builder(config.context).name(config.name).callback(_openCallback).build();
    final SupportSQLiteOpenHelper _helper = config.sqliteOpenHelperFactory.create(_sqliteConfig);
    return _helper;
  }

  @Override
  @NonNull
  protected InvalidationTracker createInvalidationTracker() {
    final HashMap<String, String> _shadowTablesMap = new HashMap<String, String>(0);
    final HashMap<String, Set<String>> _viewTables = new HashMap<String, Set<String>>(0);
    return new InvalidationTracker(this, _shadowTablesMap, _viewTables, "schedule","events","daily_schedules","change_history","netschool_cache","local_schedule_plan","school_classes","class_schedules","legacy_payload_backups","netschool_homework_status");
  }

  @Override
  public void clearAllTables() {
    super.assertNotMainThread();
    final SupportSQLiteDatabase _db = super.getOpenHelper().getWritableDatabase();
    final boolean _supportsDeferForeignKeys = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP;
    try {
      if (!_supportsDeferForeignKeys) {
        _db.execSQL("PRAGMA foreign_keys = FALSE");
      }
      super.beginTransaction();
      if (_supportsDeferForeignKeys) {
        _db.execSQL("PRAGMA defer_foreign_keys = TRUE");
      }
      _db.execSQL("DELETE FROM `schedule`");
      _db.execSQL("DELETE FROM `events`");
      _db.execSQL("DELETE FROM `daily_schedules`");
      _db.execSQL("DELETE FROM `change_history`");
      _db.execSQL("DELETE FROM `netschool_cache`");
      _db.execSQL("DELETE FROM `local_schedule_plan`");
      _db.execSQL("DELETE FROM `school_classes`");
      _db.execSQL("DELETE FROM `class_schedules`");
      _db.execSQL("DELETE FROM `legacy_payload_backups`");
      _db.execSQL("DELETE FROM `netschool_homework_status`");
      super.setTransactionSuccessful();
    } finally {
      super.endTransaction();
      if (!_supportsDeferForeignKeys) {
        _db.execSQL("PRAGMA foreign_keys = TRUE");
      }
      _db.query("PRAGMA wal_checkpoint(FULL)").close();
      if (!_db.inTransaction()) {
        _db.execSQL("VACUUM");
      }
    }
  }

  @Override
  @NonNull
  protected Map<Class<?>, List<Class<?>>> getRequiredTypeConverters() {
    final HashMap<Class<?>, List<Class<?>>> _typeConvertersMap = new HashMap<Class<?>, List<Class<?>>>();
    _typeConvertersMap.put(LessonDao.class, LessonDao_Impl.getRequiredConverters());
    return _typeConvertersMap;
  }

  @Override
  @NonNull
  public Set<Class<? extends AutoMigrationSpec>> getRequiredAutoMigrationSpecs() {
    final HashSet<Class<? extends AutoMigrationSpec>> _autoMigrationSpecsSet = new HashSet<Class<? extends AutoMigrationSpec>>();
    return _autoMigrationSpecsSet;
  }

  @Override
  @NonNull
  public List<Migration> getAutoMigrations(
      @NonNull final Map<Class<? extends AutoMigrationSpec>, AutoMigrationSpec> autoMigrationSpecs) {
    final List<Migration> _autoMigrations = new ArrayList<Migration>();
    return _autoMigrations;
  }

  @Override
  public LessonDao lessonDao() {
    if (_lessonDao != null) {
      return _lessonDao;
    } else {
      synchronized(this) {
        if(_lessonDao == null) {
          _lessonDao = new LessonDao_Impl(this);
        }
        return _lessonDao;
      }
    }
  }
}
