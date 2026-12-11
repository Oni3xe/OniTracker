package com.oni3xe.opsync.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import com.oni3xe.chromekit.HudWindow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.opsync.BuildConfig
import com.oni3xe.opsync.data.AccentPolicy
import com.oni3xe.opsync.data.LauncherPush
import com.oni3xe.opsync.ui.panels.DailyScreen
import com.oni3xe.opsync.ui.panels.MonthScreen
import com.oni3xe.opsync.ui.panels.OpSyncTabs
import com.oni3xe.opsync.ui.panels.PanelId
import com.oni3xe.opsync.ui.panels.Panels
import com.oni3xe.opsync.ui.timeline.TimelineScreen
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val CAL_PERMS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@Composable
fun OpSyncApp(vm: MainViewModel, onPermissionResult: () -> Unit) {
    OpSyncChrome {
        val accents by vm.accents.collectAsStateWithLifecycle()
        val launcher = rememberChromekitThemeState(allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
        val shown = AccentPolicy.afterLauncherPush(
            accents,
            launcher.shared?.let {
                LauncherPush(it.themeId, it.glass, it.shadow, it.wallpaperUri, it.background.value, it.blurStyle.value)
            },
        )
        CompositionLocalProvider(LocalAccents provides shown) {
            // Wallpaper/blur edge to edge behind the bars; tint + UI clipped inside the frame.
            // IME is consumed here so the dock stays on screen and the page above it shrinks.
            HudWindow(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
                    .padding(CybrTheme.tokens.spacing.s),
                backdrop = { ThemeBackdrop() },
            ) {
                ProvideHudGlitch { Shell(vm, onPermissionResult) }
            }
        }
    }
}

@Composable
private fun Shell(vm: MainViewModel, onPermissionResult: () -> Unit) {
    val granted by vm.granted.collectAsStateWithLifecycle()
    val import by vm.importUi.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf("main") }
    var editId by rememberSaveable { mutableLongStateOf(0L) }
    var taskId by rememberSaveable { mutableLongStateOf(0L) }
    var panelName by rememberSaveable { mutableStateOf(PanelId.TIMELINE.name) }
    var dayEpoch by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var tasksDone by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onPermissionResult()
    }
    val requestAccess = { launcher.launch(CAL_PERMS) }
    val openIcs = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.stageImport(uri)
    }
    val saveIcs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    LaunchedEffect(import) { if (import !is ImportUi.Idle) screen = "import" }
    val openEvent = { id: Long ->
        editId = id
        settings = false
        screen = "edit"
    }
    val openTask = { id: Long ->
        taskId = id
        settings = false
        screen = "task"
    }
    when (screen) {
        "import" -> ImportScreen(import, onConfirm = vm::confirmImport, onClose = {
            vm.dismissImport()
            screen = "main"
        })
        "edit" -> EditScreen(vm, editId, granted) { screen = "main" }
        "task" -> TaskEditScreen(vm, taskId) { screen = "main"; panelName = PanelId.TASKS.name }
        "calendars" -> CalendarsScreen(vm, granted, requestAccess) { screen = "main" }
        "search" -> SearchScreen(
            vm,
            onCreate = { openEvent(0L) },
            onOpen = { openEvent(it) },
            onBack = { screen = "main" },
        )
        else -> Main(
            vm = vm,
            panel = Panels.fromName(panelName),
            tasksDone = tasksDone,
            settings = settings,
            day = LocalDate.ofEpochDay(dayEpoch),
            month = runCatching { YearMonth.parse(monthKey) }.getOrElse { YearMonth.now() },
            granted = granted,
            onPanel = {
                panelName = it.name
                settings = false
            },
            onSettings = { settings = true },
            onNew = {
                settings = false
                if (Panels.fromName(panelName) == PanelId.TASKS) openTask(0L) else openEvent(0L)
            },
            onToggleDoneList = { tasksDone = it },
            onOpenEvent = { openEvent(it) },
            onOpenTask = { openTask(it) },
            onToggleTask = { task -> vm.setTaskCompleted(task.id, !task.completed) },
            onDay = { dayEpoch = it },
            onMonth = { monthKey = it },
            onSearch = { screen = "search"; settings = false },
            onImport = {
                openIcs.launch(arrayOf("text/calendar", "application/ics", "text/x-vcalendar", "*/*"))
            },
            onExport = { saveIcs.launch("onitracker.ics") },
            onSync = { screen = "calendars" },
        )
    }
}

@Composable
private fun Main(
    vm: MainViewModel,
    panel: PanelId,
    tasksDone: Boolean,
    settings: Boolean,
    day: LocalDate,
    month: YearMonth,
    granted: Boolean,
    onPanel: (PanelId) -> Unit,
    onSettings: () -> Unit,
    onNew: () -> Unit,
    onToggleDoneList: (Boolean) -> Unit,
    onOpenEvent: (Long) -> Unit,
    onOpenTask: (Long) -> Unit,
    onToggleTask: (com.oni3xe.opsync.data.Task) -> Unit,
    onDay: (Long) -> Unit,
    onMonth: (String) -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onSync: () -> Unit,
) {
    val events by vm.events.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val calendars by vm.calendars.collectAsStateWithLifecycle()
    val accents by vm.accents.collectAsStateWithLifecycle()
    val zone = ZoneId.systemDefault()
    val status = when {
        settings -> "SETTINGS"
        panel == PanelId.TASKS -> if (tasksDone) "DONE" else "TASKS"
        panel == PanelId.TIMELINE -> if (granted && calendars.any { it.syncEnabled }) "SYNC OK" else "LOCAL"
        panel == PanelId.DAILY -> "DAILY"
        else -> "MONTH"
    }
    HudShell(
        status = status,
        tabs = {
            OpSyncTabs(
                selected = panel,
                settingsSelected = settings,
                onPanel = onPanel,
                onSettings = onSettings,
            )
        },
        bottom = { MainDock(onSearch, onNew, onImport, onExport, onSync) },
    ) {
        Box(Modifier.fillMaxSize()) {
            when {
                settings -> SettingsPage(accents, vm::setAccents)
                panel == PanelId.TASKS -> TaskListBody(tasks, tasksDone, onOpenTask, onToggleTask, onToggleDoneList)
                panel == PanelId.DAILY -> DailyScreen(
                    events, day,
                    onPrev = { onDay(day.minusDays(1).toEpochDay()) },
                    onNext = { onDay(day.plusDays(1).toEpochDay()) },
                    onOpen = onOpenEvent,
                    zone = zone,
                )
                panel == PanelId.MONTHLY -> MonthScreen(
                    events, month, LocalDate.now(),
                    onPrev = { onMonth(month.minusMonths(1).toString()) },
                    onNext = { onMonth(month.plusMonths(1).toString()) },
                    onOpenDay = { picked ->
                        onDay(picked.toEpochDay())
                        onMonth(YearMonth.from(picked).toString())
                        onPanel(PanelId.DAILY)
                    },
                    zone = zone,
                )
                else -> TimelineScreen(events, onOpenEvent, zone)
            }
        }
    }
}
