package ru.lessonwidget;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import javax.annotation.processing.Generated;
import kotlin.Unit;
import kotlin.coroutines.Continuation;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class LessonDao_Impl implements LessonDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<ScheduleEntity> __insertionAdapterOfScheduleEntity;

  private final EntityInsertionAdapter<EventEntity> __insertionAdapterOfEventEntity;

  private final EntityInsertionAdapter<DailyScheduleEntity> __insertionAdapterOfDailyScheduleEntity;

  private final EntityInsertionAdapter<ChangeHistoryEntity> __insertionAdapterOfChangeHistoryEntity;

  private final EntityInsertionAdapter<NetSchoolCacheEntity> __insertionAdapterOfNetSchoolCacheEntity;

  private final EntityInsertionAdapter<NetSchoolHomeworkStatusEntity> __insertionAdapterOfNetSchoolHomeworkStatusEntity;

  private final EntityInsertionAdapter<LocalSchedulePlanEntity> __insertionAdapterOfLocalSchedulePlanEntity;

  private final EntityInsertionAdapter<SchoolClassEntity> __insertionAdapterOfSchoolClassEntity;

  private final EntityInsertionAdapter<SchoolClassEntity> __insertionAdapterOfSchoolClassEntity_1;

  private final EntityInsertionAdapter<ClassScheduleEntity> __insertionAdapterOfClassScheduleEntity;

  private final EntityInsertionAdapter<LegacyPayloadBackupEntity> __insertionAdapterOfLegacyPayloadBackupEntity;

  private final SharedSQLiteStatement __preparedStmtOfClearEvents;

  private final SharedSQLiteStatement __preparedStmtOfClearDailySchedules;

  private final SharedSQLiteStatement __preparedStmtOfClearHistory;

  private final SharedSQLiteStatement __preparedStmtOfClearNetSchoolCache;

  private final SharedSQLiteStatement __preparedStmtOfDeleteNetSchoolHomeworkStatus;

  private final SharedSQLiteStatement __preparedStmtOfClearNetSchoolHomeworkStatuses;

  private final SharedSQLiteStatement __preparedStmtOfClearLocalSchedulePlan;

  public LessonDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfScheduleEntity = new EntityInsertionAdapter<ScheduleEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `schedule` (`id`,`text`) VALUES (?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ScheduleEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getText());
      }
    };
    this.__insertionAdapterOfEventEntity = new EntityInsertionAdapter<EventEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `events` (`id`,`title`,`start`,`end`,`date`,`weekday`,`repeatFrequency`,`repeatWeekdays`,`repeatFrom`,`repeatUntil`,`excludedDates`) VALUES (?,?,?,?,?,?,?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final EventEntity entity) {
        statement.bindString(1, entity.getId());
        statement.bindString(2, entity.getTitle());
        statement.bindString(3, entity.getStart());
        statement.bindString(4, entity.getEnd());
        if (entity.getDate() == null) {
          statement.bindNull(5);
        } else {
          statement.bindString(5, entity.getDate());
        }
        if (entity.getWeekday() == null) {
          statement.bindNull(6);
        } else {
          statement.bindString(6, entity.getWeekday());
        }
        statement.bindString(7, entity.getRepeatFrequency());
        statement.bindString(8, entity.getRepeatWeekdays());
        if (entity.getRepeatFrom() == null) {
          statement.bindNull(9);
        } else {
          statement.bindString(9, entity.getRepeatFrom());
        }
        if (entity.getRepeatUntil() == null) {
          statement.bindNull(10);
        } else {
          statement.bindString(10, entity.getRepeatUntil());
        }
        statement.bindString(11, entity.getExcludedDates());
      }
    };
    this.__insertionAdapterOfDailyScheduleEntity = new EntityInsertionAdapter<DailyScheduleEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `daily_schedules` (`date`,`slotsJson`) VALUES (?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final DailyScheduleEntity entity) {
        statement.bindString(1, entity.getDate());
        statement.bindString(2, entity.getSlotsJson());
      }
    };
    this.__insertionAdapterOfChangeHistoryEntity = new EntityInsertionAdapter<ChangeHistoryEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `change_history` (`id`,`snapshotJson`) VALUES (?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ChangeHistoryEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getSnapshotJson());
      }
    };
    this.__insertionAdapterOfNetSchoolCacheEntity = new EntityInsertionAdapter<NetSchoolCacheEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `netschool_cache` (`category`,`payloadJson`,`updatedAt`) VALUES (?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final NetSchoolCacheEntity entity) {
        statement.bindString(1, entity.getCategory());
        statement.bindString(2, entity.getPayloadJson());
        statement.bindLong(3, entity.getUpdatedAt());
      }
    };
    this.__insertionAdapterOfNetSchoolHomeworkStatusEntity = new EntityInsertionAdapter<NetSchoolHomeworkStatusEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `netschool_homework_status` (`profileId`,`assignmentKey`,`completed`,`updatedAt`) VALUES (?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final NetSchoolHomeworkStatusEntity entity) {
        statement.bindLong(1, entity.getProfileId());
        statement.bindString(2, entity.getAssignmentKey());
        final int _tmp = entity.getCompleted() ? 1 : 0;
        statement.bindLong(3, _tmp);
        statement.bindLong(4, entity.getUpdatedAt());
      }
    };
    this.__insertionAdapterOfLocalSchedulePlanEntity = new EntityInsertionAdapter<LocalSchedulePlanEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `local_schedule_plan` (`id`,`payloadJson`) VALUES (?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final LocalSchedulePlanEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getPayloadJson());
      }
    };
    this.__insertionAdapterOfSchoolClassEntity = new EntityInsertionAdapter<SchoolClassEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR IGNORE INTO `school_classes` (`id`,`name`,`grade`,`sortOrder`) VALUES (?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final SchoolClassEntity entity) {
        statement.bindString(1, entity.getId());
        statement.bindString(2, entity.getName());
        statement.bindLong(3, entity.getGrade());
        statement.bindLong(4, entity.getSortOrder());
      }
    };
    this.__insertionAdapterOfSchoolClassEntity_1 = new EntityInsertionAdapter<SchoolClassEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `school_classes` (`id`,`name`,`grade`,`sortOrder`) VALUES (?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final SchoolClassEntity entity) {
        statement.bindString(1, entity.getId());
        statement.bindString(2, entity.getName());
        statement.bindLong(3, entity.getGrade());
        statement.bindLong(4, entity.getSortOrder());
      }
    };
    this.__insertionAdapterOfClassScheduleEntity = new EntityInsertionAdapter<ClassScheduleEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR REPLACE INTO `class_schedules` (`classId`,`payloadJson`) VALUES (?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ClassScheduleEntity entity) {
        statement.bindString(1, entity.getClassId());
        statement.bindString(2, entity.getPayloadJson());
      }
    };
    this.__insertionAdapterOfLegacyPayloadBackupEntity = new EntityInsertionAdapter<LegacyPayloadBackupEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR IGNORE INTO `legacy_payload_backups` (`kind`,`recordId`,`payloadJson`,`archivedAt`) VALUES (?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final LegacyPayloadBackupEntity entity) {
        statement.bindString(1, entity.getKind());
        statement.bindString(2, entity.getRecordId());
        statement.bindString(3, entity.getPayloadJson());
        statement.bindLong(4, entity.getArchivedAt());
      }
    };
    this.__preparedStmtOfClearEvents = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM events";
        return _query;
      }
    };
    this.__preparedStmtOfClearDailySchedules = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM daily_schedules";
        return _query;
      }
    };
    this.__preparedStmtOfClearHistory = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM change_history";
        return _query;
      }
    };
    this.__preparedStmtOfClearNetSchoolCache = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM netschool_cache WHERE category LIKE 'netschool-dashboard:%'";
        return _query;
      }
    };
    this.__preparedStmtOfDeleteNetSchoolHomeworkStatus = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM netschool_homework_status WHERE profileId = ? AND assignmentKey = ?";
        return _query;
      }
    };
    this.__preparedStmtOfClearNetSchoolHomeworkStatuses = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM netschool_homework_status";
        return _query;
      }
    };
    this.__preparedStmtOfClearLocalSchedulePlan = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "DELETE FROM local_schedule_plan";
        return _query;
      }
    };
  }

  @Override
  public Object putSchedule(final ScheduleEntity schedule,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfScheduleEntity.insert(schedule);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putEvents(final List<EventEntity> events,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfEventEntity.insert(events);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putDailySchedules(final List<DailyScheduleEntity> schedules,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfDailyScheduleEntity.insert(schedules);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putHistory(final ChangeHistoryEntity history,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfChangeHistoryEntity.insert(history);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putNetSchoolCache(final NetSchoolCacheEntity cache,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfNetSchoolCacheEntity.insert(cache);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putNetSchoolHomeworkStatus(final NetSchoolHomeworkStatusEntity status,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfNetSchoolHomeworkStatusEntity.insert(status);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putLocalSchedulePlan(final LocalSchedulePlanEntity plan,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfLocalSchedulePlanEntity.insert(plan);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putSchoolClasses(final List<SchoolClassEntity> classes,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfSchoolClassEntity.insert(classes);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putSchoolClass(final SchoolClassEntity schoolClass,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfSchoolClassEntity_1.insert(schoolClass);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putClassSchedule(final ClassScheduleEntity schedule,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfClassScheduleEntity.insert(schedule);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object putClassSchedules(final List<ClassScheduleEntity> schedules,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfClassScheduleEntity.insert(schedules);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object archiveLegacyPayload(final LegacyPayloadBackupEntity backup,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __insertionAdapterOfLegacyPayloadBackupEntity.insert(backup);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object clearEvents(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearEvents.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearEvents.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearDailySchedules(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearDailySchedules.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearDailySchedules.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearHistory(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearHistory.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearHistory.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearNetSchoolCache(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearNetSchoolCache.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearNetSchoolCache.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object deleteNetSchoolHomeworkStatus(final int profileId, final String assignmentKey,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfDeleteNetSchoolHomeworkStatus.acquire();
        int _argIndex = 1;
        _stmt.bindLong(_argIndex, profileId);
        _argIndex = 2;
        _stmt.bindString(_argIndex, assignmentKey);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfDeleteNetSchoolHomeworkStatus.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearNetSchoolHomeworkStatuses(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearNetSchoolHomeworkStatuses.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearNetSchoolHomeworkStatuses.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object clearLocalSchedulePlan(final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfClearLocalSchedulePlan.acquire();
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfClearLocalSchedulePlan.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Object getSchedule(final Continuation<? super ScheduleEntity> $completion) {
    final String _sql = "SELECT * FROM schedule WHERE id = 0";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<ScheduleEntity>() {
      @Override
      @Nullable
      public ScheduleEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfText = CursorUtil.getColumnIndexOrThrow(_cursor, "text");
          final ScheduleEntity _result;
          if (_cursor.moveToFirst()) {
            final int _tmpId;
            _tmpId = _cursor.getInt(_cursorIndexOfId);
            final String _tmpText;
            _tmpText = _cursor.getString(_cursorIndexOfText);
            _result = new ScheduleEntity(_tmpId,_tmpText);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getEvents(final Continuation<? super List<EventEntity>> $completion) {
    final String _sql = "SELECT * FROM events ORDER BY start";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<EventEntity>>() {
      @Override
      @NonNull
      public List<EventEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfTitle = CursorUtil.getColumnIndexOrThrow(_cursor, "title");
          final int _cursorIndexOfStart = CursorUtil.getColumnIndexOrThrow(_cursor, "start");
          final int _cursorIndexOfEnd = CursorUtil.getColumnIndexOrThrow(_cursor, "end");
          final int _cursorIndexOfDate = CursorUtil.getColumnIndexOrThrow(_cursor, "date");
          final int _cursorIndexOfWeekday = CursorUtil.getColumnIndexOrThrow(_cursor, "weekday");
          final int _cursorIndexOfRepeatFrequency = CursorUtil.getColumnIndexOrThrow(_cursor, "repeatFrequency");
          final int _cursorIndexOfRepeatWeekdays = CursorUtil.getColumnIndexOrThrow(_cursor, "repeatWeekdays");
          final int _cursorIndexOfRepeatFrom = CursorUtil.getColumnIndexOrThrow(_cursor, "repeatFrom");
          final int _cursorIndexOfRepeatUntil = CursorUtil.getColumnIndexOrThrow(_cursor, "repeatUntil");
          final int _cursorIndexOfExcludedDates = CursorUtil.getColumnIndexOrThrow(_cursor, "excludedDates");
          final List<EventEntity> _result = new ArrayList<EventEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final EventEntity _item;
            final String _tmpId;
            _tmpId = _cursor.getString(_cursorIndexOfId);
            final String _tmpTitle;
            _tmpTitle = _cursor.getString(_cursorIndexOfTitle);
            final String _tmpStart;
            _tmpStart = _cursor.getString(_cursorIndexOfStart);
            final String _tmpEnd;
            _tmpEnd = _cursor.getString(_cursorIndexOfEnd);
            final String _tmpDate;
            if (_cursor.isNull(_cursorIndexOfDate)) {
              _tmpDate = null;
            } else {
              _tmpDate = _cursor.getString(_cursorIndexOfDate);
            }
            final String _tmpWeekday;
            if (_cursor.isNull(_cursorIndexOfWeekday)) {
              _tmpWeekday = null;
            } else {
              _tmpWeekday = _cursor.getString(_cursorIndexOfWeekday);
            }
            final String _tmpRepeatFrequency;
            _tmpRepeatFrequency = _cursor.getString(_cursorIndexOfRepeatFrequency);
            final String _tmpRepeatWeekdays;
            _tmpRepeatWeekdays = _cursor.getString(_cursorIndexOfRepeatWeekdays);
            final String _tmpRepeatFrom;
            if (_cursor.isNull(_cursorIndexOfRepeatFrom)) {
              _tmpRepeatFrom = null;
            } else {
              _tmpRepeatFrom = _cursor.getString(_cursorIndexOfRepeatFrom);
            }
            final String _tmpRepeatUntil;
            if (_cursor.isNull(_cursorIndexOfRepeatUntil)) {
              _tmpRepeatUntil = null;
            } else {
              _tmpRepeatUntil = _cursor.getString(_cursorIndexOfRepeatUntil);
            }
            final String _tmpExcludedDates;
            _tmpExcludedDates = _cursor.getString(_cursorIndexOfExcludedDates);
            _item = new EventEntity(_tmpId,_tmpTitle,_tmpStart,_tmpEnd,_tmpDate,_tmpWeekday,_tmpRepeatFrequency,_tmpRepeatWeekdays,_tmpRepeatFrom,_tmpRepeatUntil,_tmpExcludedDates);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getDailySchedules(
      final Continuation<? super List<DailyScheduleEntity>> $completion) {
    final String _sql = "SELECT * FROM daily_schedules ORDER BY date";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<DailyScheduleEntity>>() {
      @Override
      @NonNull
      public List<DailyScheduleEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfDate = CursorUtil.getColumnIndexOrThrow(_cursor, "date");
          final int _cursorIndexOfSlotsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "slotsJson");
          final List<DailyScheduleEntity> _result = new ArrayList<DailyScheduleEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final DailyScheduleEntity _item;
            final String _tmpDate;
            _tmpDate = _cursor.getString(_cursorIndexOfDate);
            final String _tmpSlotsJson;
            _tmpSlotsJson = _cursor.getString(_cursorIndexOfSlotsJson);
            _item = new DailyScheduleEntity(_tmpDate,_tmpSlotsJson);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getHistory(final Continuation<? super ChangeHistoryEntity> $completion) {
    final String _sql = "SELECT * FROM change_history WHERE id = 0";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<ChangeHistoryEntity>() {
      @Override
      @Nullable
      public ChangeHistoryEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfSnapshotJson = CursorUtil.getColumnIndexOrThrow(_cursor, "snapshotJson");
          final ChangeHistoryEntity _result;
          if (_cursor.moveToFirst()) {
            final int _tmpId;
            _tmpId = _cursor.getInt(_cursorIndexOfId);
            final String _tmpSnapshotJson;
            _tmpSnapshotJson = _cursor.getString(_cursorIndexOfSnapshotJson);
            _result = new ChangeHistoryEntity(_tmpId,_tmpSnapshotJson);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getNetSchoolCache(final String category,
      final Continuation<? super NetSchoolCacheEntity> $completion) {
    final String _sql = "SELECT * FROM netschool_cache WHERE category = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, category);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<NetSchoolCacheEntity>() {
      @Override
      @Nullable
      public NetSchoolCacheEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfCategory = CursorUtil.getColumnIndexOrThrow(_cursor, "category");
          final int _cursorIndexOfPayloadJson = CursorUtil.getColumnIndexOrThrow(_cursor, "payloadJson");
          final int _cursorIndexOfUpdatedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAt");
          final NetSchoolCacheEntity _result;
          if (_cursor.moveToFirst()) {
            final String _tmpCategory;
            _tmpCategory = _cursor.getString(_cursorIndexOfCategory);
            final String _tmpPayloadJson;
            _tmpPayloadJson = _cursor.getString(_cursorIndexOfPayloadJson);
            final long _tmpUpdatedAt;
            _tmpUpdatedAt = _cursor.getLong(_cursorIndexOfUpdatedAt);
            _result = new NetSchoolCacheEntity(_tmpCategory,_tmpPayloadJson,_tmpUpdatedAt);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getNetSchoolHomeworkStatuses(final int profileId,
      final Continuation<? super List<NetSchoolHomeworkStatusEntity>> $completion) {
    final String _sql = "SELECT * FROM netschool_homework_status WHERE profileId = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindLong(_argIndex, profileId);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<NetSchoolHomeworkStatusEntity>>() {
      @Override
      @NonNull
      public List<NetSchoolHomeworkStatusEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfProfileId = CursorUtil.getColumnIndexOrThrow(_cursor, "profileId");
          final int _cursorIndexOfAssignmentKey = CursorUtil.getColumnIndexOrThrow(_cursor, "assignmentKey");
          final int _cursorIndexOfCompleted = CursorUtil.getColumnIndexOrThrow(_cursor, "completed");
          final int _cursorIndexOfUpdatedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "updatedAt");
          final List<NetSchoolHomeworkStatusEntity> _result = new ArrayList<NetSchoolHomeworkStatusEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final NetSchoolHomeworkStatusEntity _item;
            final int _tmpProfileId;
            _tmpProfileId = _cursor.getInt(_cursorIndexOfProfileId);
            final String _tmpAssignmentKey;
            _tmpAssignmentKey = _cursor.getString(_cursorIndexOfAssignmentKey);
            final boolean _tmpCompleted;
            final int _tmp;
            _tmp = _cursor.getInt(_cursorIndexOfCompleted);
            _tmpCompleted = _tmp != 0;
            final long _tmpUpdatedAt;
            _tmpUpdatedAt = _cursor.getLong(_cursorIndexOfUpdatedAt);
            _item = new NetSchoolHomeworkStatusEntity(_tmpProfileId,_tmpAssignmentKey,_tmpCompleted,_tmpUpdatedAt);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getLocalSchedulePlan(
      final Continuation<? super LocalSchedulePlanEntity> $completion) {
    final String _sql = "SELECT * FROM local_schedule_plan WHERE id = 0";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<LocalSchedulePlanEntity>() {
      @Override
      @Nullable
      public LocalSchedulePlanEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfPayloadJson = CursorUtil.getColumnIndexOrThrow(_cursor, "payloadJson");
          final LocalSchedulePlanEntity _result;
          if (_cursor.moveToFirst()) {
            final int _tmpId;
            _tmpId = _cursor.getInt(_cursorIndexOfId);
            final String _tmpPayloadJson;
            _tmpPayloadJson = _cursor.getString(_cursorIndexOfPayloadJson);
            _result = new LocalSchedulePlanEntity(_tmpId,_tmpPayloadJson);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getSchoolClasses(final Continuation<? super List<SchoolClassEntity>> $completion) {
    final String _sql = "SELECT * FROM school_classes ORDER BY grade, sortOrder";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<SchoolClassEntity>>() {
      @Override
      @NonNull
      public List<SchoolClassEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfGrade = CursorUtil.getColumnIndexOrThrow(_cursor, "grade");
          final int _cursorIndexOfSortOrder = CursorUtil.getColumnIndexOrThrow(_cursor, "sortOrder");
          final List<SchoolClassEntity> _result = new ArrayList<SchoolClassEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final SchoolClassEntity _item;
            final String _tmpId;
            _tmpId = _cursor.getString(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final int _tmpGrade;
            _tmpGrade = _cursor.getInt(_cursorIndexOfGrade);
            final int _tmpSortOrder;
            _tmpSortOrder = _cursor.getInt(_cursorIndexOfSortOrder);
            _item = new SchoolClassEntity(_tmpId,_tmpName,_tmpGrade,_tmpSortOrder);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getClassSchedule(final String classId,
      final Continuation<? super ClassScheduleEntity> $completion) {
    final String _sql = "SELECT * FROM class_schedules WHERE classId = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindString(_argIndex, classId);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<ClassScheduleEntity>() {
      @Override
      @Nullable
      public ClassScheduleEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfClassId = CursorUtil.getColumnIndexOrThrow(_cursor, "classId");
          final int _cursorIndexOfPayloadJson = CursorUtil.getColumnIndexOrThrow(_cursor, "payloadJson");
          final ClassScheduleEntity _result;
          if (_cursor.moveToFirst()) {
            final String _tmpClassId;
            _tmpClassId = _cursor.getString(_cursorIndexOfClassId);
            final String _tmpPayloadJson;
            _tmpPayloadJson = _cursor.getString(_cursorIndexOfPayloadJson);
            _result = new ClassScheduleEntity(_tmpClassId,_tmpPayloadJson);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @Override
  public Object getClassSchedules(
      final Continuation<? super List<ClassScheduleEntity>> $completion) {
    final String _sql = "SELECT * FROM class_schedules";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<List<ClassScheduleEntity>>() {
      @Override
      @NonNull
      public List<ClassScheduleEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfClassId = CursorUtil.getColumnIndexOrThrow(_cursor, "classId");
          final int _cursorIndexOfPayloadJson = CursorUtil.getColumnIndexOrThrow(_cursor, "payloadJson");
          final List<ClassScheduleEntity> _result = new ArrayList<ClassScheduleEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final ClassScheduleEntity _item;
            final String _tmpClassId;
            _tmpClassId = _cursor.getString(_cursorIndexOfClassId);
            final String _tmpPayloadJson;
            _tmpPayloadJson = _cursor.getString(_cursorIndexOfPayloadJson);
            _item = new ClassScheduleEntity(_tmpClassId,_tmpPayloadJson);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
