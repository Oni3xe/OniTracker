package com.oni3xe.opsync.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** A system calendar and whether the user opted in to syncing it. Stored locally only; default off. */
@Entity(tableName = "calendars")
data class CalendarChoice(
    @PrimaryKey val calendarId: Long,
    val displayName: String,
    val accountName: String,
    val writable: Boolean,
    /** Opt-in: only synced calendars are read from or written to through CalendarContract. */
    @ColumnInfo(name = "sync_enabled") val syncEnabled: Boolean = false,
)

@Dao
interface EventDao {
    /** Plain list, sorted by date. SYSTEM events show only while their calendar is synced. */
    @Query(
        """SELECT * FROM events WHERE deleted = 0 AND (source = 'LOCAL'
           OR system_calendar_id IN (SELECT calendarId FROM calendars WHERE sync_enabled = 1))
           ORDER BY dtstart_utc, title"""
    )
    fun observeVisible(): Flow<List<Event>>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun byId(id: Long): Event?

    @Query("SELECT * FROM events WHERE source = 'SYSTEM'")
    suspend fun systemEvents(): List<Event>

    @Query("SELECT * FROM events")
    suspend fun all(): List<Event>

    @Query("SELECT * FROM events WHERE uid = :uid")
    suspend fun byUid(uid: String): Event?

    @Query("SELECT * FROM events WHERE restored = 1 AND deleted = 0")
    suspend fun restored(): List<Event>

    /** Deletes made before a restored calendar is opted back in. Hidden from the list. */
    @Query("SELECT * FROM events WHERE deleted = 1 AND restored = 1")
    suspend fun deleteMarkers(): List<Event>

    @Query("SELECT * FROM events WHERE dirty = 1")
    suspend fun dirty(): List<Event>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(e: Event): Long

    @Update
    suspend fun update(e: Event)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendars ORDER BY accountName, displayName")
    fun observeAll(): Flow<List<CalendarChoice>>

    @Query("SELECT * FROM calendars")
    suspend fun all(): List<CalendarChoice>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(c: List<CalendarChoice>)

    @Query("DELETE FROM calendars WHERE calendarId NOT IN (:keep)")
    suspend fun deleteNotIn(keep: List<Long>)

    @Query("UPDATE calendars SET sync_enabled = 0")
    suspend fun disableAllSync()

    @Query("UPDATE calendars SET sync_enabled = :enabled WHERE calendarId = :id")
    suspend fun setSyncEnabled(id: Long, enabled: Boolean)
}

class Converters {
    @TypeConverter fun fromSource(s: EventSource): String = s.name
    @TypeConverter fun toSource(s: String): EventSource = EventSource.valueOf(s)
    @TypeConverter fun fromImportance(i: Importance): String = i.name
    @TypeConverter fun toImportance(s: String): Importance = Importance.parse(s)
}

@Database(entities = [Event::class, CalendarChoice::class, Task::class], version = 4, exportSchema = true)
@TypeConverters(Converters::class)
abstract class OpSyncDb : RoomDatabase() {
    abstract fun events(): EventDao
    abstract fun calendars(): CalendarDao
    abstract fun tasks(): TaskDao

    companion object {
        @Volatile private var instance: OpSyncDb? = null
        fun get(context: Context): OpSyncDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, OpSyncDb::class.java, "opsync.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build().also { instance = it }
        }

        /** v2: restore bookkeeping (restored flag, origin calendar key, needs-review flag). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN restored INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE events ADD COLUMN origin_calendar TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN needs_review INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v3: iCalendar import ownership (X-WR-CALNAME) and the hand-edit flag. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN import_source TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN hand_edited INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v4: local importance and countdown on events, plus the tasks table. Tasks never leave the device. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN importance TEXT NOT NULL DEFAULT 'NORMAL'")
                db.execSQL("ALTER TABLE events ADD COLUMN countdown INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tasks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `importance` TEXT NOT NULL DEFAULT 'NORMAL',
                        `due_utc` INTEGER,
                        `completed` INTEGER NOT NULL DEFAULT 0,
                        `created` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
