package com.oni3xe.opsync.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * A local task. It is never written to CalendarContract and it never posts a notification.
 * [dueUtc] is optional (null means no due date).
 */
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    @ColumnInfo(name = "importance", defaultValue = "NORMAL")
    val importance: Importance = Importance.NORMAL,
    @ColumnInfo(name = "due_utc") val dueUtc: Long? = null,
    @ColumnInfo(defaultValue = "0") val completed: Boolean = false,
    val created: Long = System.currentTimeMillis(),
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY completed, due_utc IS NULL, due_utc, title")
    fun observeAll(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun byId(id: Long): Task?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: Task): Long

    @Update
    suspend fun update(task: Task)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)
}

object TaskBoard {
    fun open(tasks: List<Task>): List<Task> =
        tasks.filter { !it.completed }.sortedWith(compareBy({ it.dueUtc == null }, { it.dueUtc ?: Long.MAX_VALUE }, { it.title }))

    fun done(tasks: List<Task>): List<Task> =
        tasks.filter { it.completed }.sortedBy { it.title }

    fun toggle(task: Task): Task = task.copy(completed = !task.completed)

    fun validate(task: Task): List<String> {
        val errors = mutableListOf<String>()
        if (task.title.isBlank()) errors += "Title is required"
        return errors
    }
}

/** Result of [TaskRepository.save]. [id] is the stored row when [errors] is empty, otherwise 0. */
data class TaskWrite(val errors: List<String>, val id: Long = 0L)

/** Room only. This type has no system-calendar dependency. */
class TaskRepository(private val dao: TaskDao) {
    val tasks: Flow<List<Task>> = dao.observeAll()

    suspend fun save(task: Task): TaskWrite {
        val clean = task.copy(title = task.title.trim(), notes = task.notes)
        val errors = TaskBoard.validate(clean)
        if (errors.isNotEmpty()) return TaskWrite(errors)
        val id = if (clean.id == 0L) dao.insert(clean.copy(id = 0)) else {
            dao.update(clean)
            clean.id
        }
        return TaskWrite(emptyList(), id)
    }

    suspend fun setCompleted(id: Long, completed: Boolean) {
        val current = dao.byId(id) ?: return
        if (current.completed != completed) dao.update(current.copy(completed = completed))
    }

    suspend fun delete(id: Long) {
        dao.delete(id)
    }
}
