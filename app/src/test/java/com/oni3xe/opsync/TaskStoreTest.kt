package com.oni3xe.opsync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.oni3xe.opsync.data.OpSyncDb
import com.oni3xe.opsync.data.Task
import com.oni3xe.opsync.data.TaskRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/** Local tasks: add, optional due date, check, uncheck, delete. No network and no calendar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TaskStoreTest {
    @Test fun addCheckDueDateAndDelete() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OpSyncDb::class.java).build()
        try {
            val repo = TaskRepository(db.tasks())
            val due = LocalDate.parse("2026-12-20").atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val wrote = repo.save(Task(title = "  Buy milk  ", dueUtc = due))
            assertEquals(emptyList<String>(), wrote.errors)
            assertTrue(wrote.id != 0L)
            assertEquals(listOf("Title is required"), repo.save(Task(title = " ")).errors)
            val saved = db.tasks().observeAll().first().single()
            assertEquals("Buy milk", saved.title)
            assertEquals(due, saved.dueUtc)
            assertFalse(saved.completed)
            repo.setCompleted(saved.id, true)
            assertTrue(db.tasks().observeAll().first().single().completed)
            repo.setCompleted(saved.id, false)
            assertFalse(db.tasks().observeAll().first().single().completed)
            repo.delete(saved.id)
            assertTrue(db.tasks().observeAll().first().isEmpty())
        } finally {
            db.close()
        }
    }
}
