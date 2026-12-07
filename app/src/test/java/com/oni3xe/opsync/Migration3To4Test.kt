package com.oni3xe.opsync

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.oni3xe.opsync.data.OpSyncDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Room checks migration 3→4 against the exported schema and keeps the existing row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration3To4Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OpSyncDb::class.java,
    )

    @Test
    fun addsFlagColumnsAndTasksAndKeepsTheRow() {
        val created = helper.createDatabase(DB, 3)
        created.execSQL(
            """
            INSERT INTO events (
                id, uid, title, location, notes, dtstart_utc, dtend_utc, time_zone, all_day,
                source, sequence, last_modified, dirty, deleted
            ) VALUES (1, 'keep@opsync', 'Dentist', 'Clinic', '', 0, 3600000, 'UTC', 0, 'LOCAL', 2, 10, 1, 0)
            """.trimIndent(),
        )
        created.close()

        val migrated = helper.runMigrationsAndValidate(DB, 4, true, OpSyncDb.MIGRATION_3_4)
        migrated.query("SELECT title, importance, countdown FROM events WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Dentist", c.getString(0))
            assertEquals("NORMAL", c.getString(1))
            assertEquals(0L, c.getLong(2))
        }
        migrated.query("SELECT COUNT(*) FROM tasks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.close()
    }

    /** Version stays 4. The countdown column and the tasks table are not dropped or rebuilt. */
    @Test
    fun version4KeepsCountdownBitAndTaskRow() {
        val created = helper.createDatabase(KEEP, 4)
        created.execSQL(
            """
            INSERT INTO events (
                id, uid, title, location, notes, dtstart_utc, dtend_utc, time_zone, all_day,
                source, sequence, last_modified, dirty, deleted, countdown
            ) VALUES (1, 'keep-flag@opsync', 'Keep', '', '', 0, 3600000, 'UTC', 0, 'LOCAL', 0, 1, 0, 0, 1)
            """.trimIndent(),
        )
        created.execSQL(
            """
            INSERT INTO tasks (id, title, notes, importance, due_utc, completed, created)
            VALUES (7, 'Pack', '', 'NORMAL', 42, 0, 5)
            """.trimIndent(),
        )
        created.close()

        val opened = helper.runMigrationsAndValidate(KEEP, 4, true)
        opened.query("SELECT countdown FROM events WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        opened.query("SELECT title, due_utc FROM tasks WHERE id = 7").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Pack", c.getString(0))
            assertEquals(42L, c.getLong(1))
        }
        opened.close()
    }

    private companion object {
        const val DB = "opsync-migration-4.db"
        const val KEEP = "opsync-v4-keep.db"
    }
}
