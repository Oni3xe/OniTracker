package com.oni3xe.opsync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudEditDock
import com.oni3xe.chromekit.HudForm
import com.oni3xe.chromekit.HudFormRow
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.HudListRow
import com.oni3xe.chromekit.hudPress
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.rememberHudPress
import com.oni3xe.chromekit.theme.ChromekitToggleRow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Importance
import com.oni3xe.opsync.data.Task
import com.oni3xe.opsync.data.TaskBoard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun TaskListBody(
    tasks: List<Task>,
    completed: Boolean,
    onOpen: (Long) -> Unit,
    onComplete: (Task) -> Unit,
    onShowCompleted: (Boolean) -> Unit,
) {
    val t = CybrTheme.tokens
    val rows = if (completed) TaskBoard.done(tasks) else TaskBoard.open(tasks)
    Column(Modifier.fillMaxSize().testTag("task-list")) {
        ChromekitToggleRow(
            "Show completed",
            completed,
            Modifier.padding(horizontal = t.spacing.gutter),
            onShowCompleted,
        )
        val listState = rememberLazyListState()
        HudList(
            rows,
            Modifier.weight(1f),
            key = { it.id },
            empty = if (completed) "// NO COMPLETED TASKS" else "// NO TASKS",
            state = listState,
            scrollbar = true,
        ) { task ->
            TaskRow(task, onOpen = { onOpen(task.id) }, onComplete = { onComplete(task) })
        }
    }
}

@Composable
private fun TaskRow(task: Task, onOpen: () -> Unit, onComplete: () -> Unit) {
    val t = CybrTheme.tokens
    val flag = task.importance.flag()
    val accent = LocalAccents.current.idFor(task.importance)?.resolve() ?: t.colors.text
    val due = task.dueUtc?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
    val subtitle = listOfNotNull(due, task.notes.ifBlank { null }).joinToString("  ").ifBlank { null }
    HudListRow(
        title = task.title,
        subtitle = subtitle,
        modifier = Modifier.testTag("task-row"),
        dimmed = task.completed,
        onClick = onOpen,
        leading = {
            Text(
                if (task.completed) "[x]" else "[ ]",
                style = t.type.label,
                color = if (task.completed) t.colors.cyan else t.colors.red,
                modifier = Modifier
                    .hudPress(rememberHudPress(), onClick = onComplete)
                    .testTag(if (task.completed) "task-done" else "task-open"),
            )
        },
        trailing = if (flag == null) null else {
            {
                Text(flag, style = t.type.label, color = accent, maxLines = 1, softWrap = false)
            }
        },
    )
}

@Composable
fun TaskEditScreen(vm: MainViewModel, id: Long, onDone: () -> Unit) {
    val t = CybrTheme.tokens
    var loaded by remember { mutableStateOf<Task?>(if (id == 0L) Task(title = "") else null) }
    var ready by remember { mutableStateOf(id == 0L) }
    LaunchedEffect(id) {
        if (id != 0L) {
            loaded = vm.tasks.value.firstOrNull { it.id == id }
            ready = true
        }
    }
    if (!ready) {
        val back = rememberHudBackGuard(dirty = false, onBack = onDone)
        HudShell(status = "TASK", bottom = {
            HudDock(HudDockEnd.Back(back), windowInsets = WindowInsets(0.dp))
        }) {}
        return
    }
    val base = loaded
    var savedId by rememberSaveable { mutableLongStateOf(base?.id ?: 0L) }
    var title by rememberSaveable { mutableStateOf(base?.title.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(base?.notes.orEmpty()) }
    var importanceName by rememberSaveable { mutableStateOf((base?.importance ?: Importance.NORMAL).name) }
    var due by rememberSaveable {
        mutableStateOf(
            base?.dueUtc?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }.orEmpty(),
        )
    }
    var errors by rememberSaveable { mutableStateOf("") }
    val draft = TaskDraft(title, notes, due, importanceName)
    var cleanKey by rememberSaveable { mutableStateOf(draft.key()) }
    val dirty = draft.key() != cleanKey
    val importance = Importance.parse(importanceName)

    fun save() {
        val dueUtc = if (due.isBlank()) null else runCatching {
            LocalDate.parse(due.trim()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
        if (due.isNotBlank() && dueUtc == null) {
            errors = "Check the due date"
            return
        }
        val existing = vm.tasks.value.firstOrNull { it.id == savedId }
        val next = (existing ?: Task(title = "")).copy(
            id = savedId,
            title = title,
            notes = notes,
            importance = importance,
            dueUtc = dueUtc,
            completed = existing?.completed ?: false,
        )
        val snapshot = draft.key()
        vm.saveTask(next) { errs, newId ->
            if (errs.isEmpty()) {
                savedId = newId
                cleanKey = snapshot
                errors = ""
            } else {
                errors = errs.joinToString(" ")
            }
        }
    }

    val back = rememberHudBackGuard(dirty, onDone)
    HudShell(
        status = if (savedId == 0L) "NEW TASK" else "TASK",
        bottom = {
            HudEditDock(
                onSave = { save() },
                back = back,
                onDelete = if (savedId != 0L) {
                    {
                        vm.deleteTask(savedId)
                        onDone()
                    }
                } else {
                    null
                },
                windowInsets = WindowInsets(0.dp),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(t.spacing.gutter)
                .testTag("task-form"),
        ) {
            HudForm {
                HudFormRow("Task") { OpsyncField(title, { title = it }, tag = "taskTitle") }
                HudFormRow("Notes", labelTop = true) { OpsyncField(notes, { notes = it }, tag = "taskNotes", minLines = 3, maxLines = 6) }
                HudFormRow("Due") { DateField(due, { due = it }, tag = "taskDue") }
            }
            Text("FLAG", style = t.type.section, color = t.colors.textMuted, modifier = Modifier.padding(top = t.spacing.m))
            Importance.entries.forEach { flag ->
                ChromekitToggleRow(flag.name.lowercase().replaceFirstChar { it.uppercase() }, importance == flag) {
                    importanceName = flag.name
                }
            }
            if (errors.isNotBlank()) Bang(errors)
        }
    }
}
