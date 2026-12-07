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

/** Room checks migration 2→3 against the exported schemas and keeps the existing row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration2To3Test {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OpSyncDb::class.java,
    )

    @Test
    fun addsImportColumnsAndKeepsTheRow() {
        val created = helper.createDatabase(DB, 2)
        created.execSQL(
            """
            INSERT INTO events (
                id, uid, title, location, notes, dtstart_utc, dtend_utc, time_zone, all_day,
                source, sequence, last_modified, dirty, deleted
            ) VALUES (1, 'keep@opsync', 'Dentist', 'Clinic', '', 0, 3600000, 'UTC', 0, 'LOCAL', 2, 10, 1, 0)
            """.trimIndent(),
        )
        created.close()

        val migrated = helper.runMigrationsAndValidate(DB, 3, true, OpSyncDb.MIGRATION_2_3)
        migrated.query(
            "SELECT title, location, sequence, dirty, import_source, hand_edited FROM events WHERE id = 1",
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Dentist", c.getString(0))
            assertEquals("Clinic", c.getString(1))
            assertEquals(2L, c.getLong(2))
            assertEquals(1L, c.getLong(3))
            assertTrue(c.isNull(4))
            assertEquals(0L, c.getLong(5))
        }
        migrated.close()
    }

    private companion object {
        const val DB = "opsync-migration.db"
    }
}
