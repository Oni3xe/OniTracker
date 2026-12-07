package com.oni3xe.opsync.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oni3xe.opsync.calendar.SystemCalendar
import com.oni3xe.opsync.data.AccentChoices
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventRepository
import com.oni3xe.opsync.data.IcsExport
import com.oni3xe.opsync.data.IcsFiles
import com.oni3xe.opsync.data.IcsImport
import com.oni3xe.opsync.data.IcsParser
import com.oni3xe.opsync.data.OpSyncDb
import com.oni3xe.opsync.data.Prefs
import com.oni3xe.opsync.data.Task
import com.oni3xe.opsync.data.TaskRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val system = SystemCalendar(app)
    private val prefs = Prefs(app)
    val repo = EventRepository(OpSyncDb.get(app), system, prefs)

    private val tasksRepo = TaskRepository(OpSyncDb.get(app).tasks())
    val events = repo.visibleEvents.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val calendars = repo.calendars.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tasks = tasksRepo.tasks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _accents = MutableStateFlow(prefs.accents)
    val accents = _accents.asStateFlow()

    fun setAccents(next: AccentChoices) {
        prefs.accents = next
        _accents.value = next
    }

    fun saveTask(task: Task, onResult: (List<String>, Long) -> Unit) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { tasksRepo.save(task) }
            onResult(saved.errors, saved.id)
        }
    }

    fun setTaskCompleted(id: Long, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { tasksRepo.setCompleted(id, completed) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { tasksRepo.delete(id) }
    }

    /** Writes the visible events as an .ics. The URI comes from the system document picker. */
    fun exportTo(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = IcsExport.write(events.value)
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(text.toByteArray(Charsets.UTF_8))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "ics export failed", e)
            }
        }
    }

    private val _granted = MutableStateFlow(system.hasPermission())
    val granted = _granted.asStateFlow()

    private var refreshJob: Job? = null

    fun checkPermission(): Boolean = system.hasPermission().also { _granted.value = it }

    /**
     * Debounced: bursts of ContentObserver callbacks collapse into one reconcile. Cancelling only
     * ever hits the debounce delay; once a refresh starts it runs to completion (NonCancellable in
     * the repository), on the IO dispatcher.
     */
    fun refresh() {
        checkPermission()
        // Only the delay is cancellable: repo.refresh() runs inside withContext(NonCancellable),
        // so cancelling a job that already started reconciling lets it finish.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(Dispatchers.IO) {
            delay(300)
            repo.refresh()
        }
    }

    fun save(e: Event, targetCalendarId: Long?, onResult: (List<String>, Long) -> Unit) {
        viewModelScope.launch {
            val errs = withContext(Dispatchers.IO) { repo.save(e, targetCalendarId) }
            val id = if (errs.isEmpty()) withContext(Dispatchers.IO) { repo.idForUid(e.uid) } else 0L
            onResult(errs, id)
        }
    }

    fun delete(e: Event, onResult: (List<String>) -> Unit) {
        viewModelScope.launch {
            val errs = withContext(Dispatchers.IO) { repo.delete(e) }
            onResult(errs)
        }
    }

    fun setSyncEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { repo.setSyncEnabled(id, enabled) }
    }

    private val _cloudBackup = MutableStateFlow(prefs.cloudBackupOptIn)
    val cloudBackup = _cloudBackup.asStateFlow()

    fun setCloudBackup(enabled: Boolean) {
        prefs.cloudBackupOptIn = enabled
        _cloudBackup.value = enabled
    }

    private val _import = MutableStateFlow<ImportUi>(ImportUi.Idle)
    val importUi = _import.asStateFlow()
    private var importJob: Job? = null

    /** File picker, or a VIEW/SEND content URI. Read through ContentResolver only. */
    fun stageImport(uri: Uri) {
        importJob?.cancel()
        importJob = viewModelScope.launch {
            _import.value = ImportUi.Working
            val ui = withContext(Dispatchers.IO) { stage(uri) }
            if (isActive) _import.value = ui
        }
    }

    fun confirmImport() {
        val ready = _import.value as? ImportUi.Ready ?: return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            _import.value = ImportUi.Working
            val ui = withContext(Dispatchers.IO) {
                try {
                    ImportUi.Done(repo.commitImport(ready.calendar))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "ics commit failed", e)
                    ImportUi.Failed("Import failed.")
                }
            }
            if (isActive) _import.value = ui
        }
    }

    fun dismissImport() {
        importJob?.cancel()
        _import.value = ImportUi.Idle
    }

    /** HUD error for a URI this app will not read. Does not open the stream. */
    fun failImport(message: String) {
        importJob?.cancel()
        _import.value = ImportUi.Failed(message)
    }

    private suspend fun stage(uri: Uri): ImportUi = try {
        val bytes = IcsFiles.read(getApplication<Application>().contentResolver, uri)
        val job = coroutineContext
        when (val parsed = IcsParser.parse(IcsFiles.text(bytes), ZoneId.systemDefault(), bytes.size) { !job.isActive }) {
            is IcsParser.Result.Rejected -> ImportUi.Failed(parsed.message)
            is IcsParser.Result.Ok -> ImportUi.Ready(parsed.calendar, repo.planImport(parsed.calendar))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IcsFiles.TooBig) {
        ImportUi.Failed("File is larger than 1 MB.")
    } catch (e: IcsFiles.BadScheme) {
        ImportUi.Failed(e.message ?: IcsFiles.ONLY_CONTENT)
    } catch (e: Exception) {
        Log.w(TAG, "ics read failed", e)
        ImportUi.Failed("Could not read that file.")
    }

    private companion object { const val TAG = "OpSync" }
}

sealed interface ImportUi {
    data object Idle : ImportUi
    data object Working : ImportUi
    data class Ready(val calendar: IcsParser.Calendar, val plan: IcsImport.Plan) : ImportUi
    data class Failed(val message: String) : ImportUi
    data class Done(val plan: IcsImport.Plan) : ImportUi
}
