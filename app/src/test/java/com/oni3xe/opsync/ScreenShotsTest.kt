package com.oni3xe.opsync

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockAction
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudWindow
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.AccentChoices
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.IcsImport
import com.oni3xe.opsync.data.IcsParser
import com.oni3xe.opsync.data.Importance
import com.oni3xe.opsync.data.Task
import com.oni3xe.opsync.ui.CalendarsScreen
import com.oni3xe.opsync.ui.EditScreen
import com.oni3xe.opsync.ui.HudShell
import com.oni3xe.opsync.ui.ImportScreen
import com.oni3xe.opsync.ui.ImportUi
import com.oni3xe.opsync.ui.MainDock
import com.oni3xe.opsync.ui.MainViewModel
import com.oni3xe.opsync.ui.OpSyncChrome
import com.oni3xe.opsync.ui.ProvideHudGlitch
import com.oni3xe.opsync.ui.SearchBody
import com.oni3xe.opsync.ui.SettingsPage
import com.oni3xe.opsync.ui.TaskEditScreen
import com.oni3xe.opsync.ui.TaskListBody
import com.oni3xe.opsync.ui.panels.DailyScreen
import com.oni3xe.opsync.ui.panels.MonthScreen
import com.oni3xe.opsync.ui.panels.OpSyncTabs
import com.oni3xe.opsync.ui.panels.PanelId
import com.oni3xe.opsync.ui.timeline.TimelineScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Phone-sized captures at 360dp and 411dp of every screen, the More menu, Settings, and the pickers. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ScreenShotsTest(private val widthDp: Int) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}dp")
        fun widths(): List<Array<Any>> = listOf(arrayOf(360), arrayOf(411))
    }

    private val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rules: TestRule = RuleChain.outerRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                RuntimeEnvironment.setQualifiers("w${widthDp}dp-h891dp-xxhdpi")
                val app = RuntimeEnvironment.getApplication()
                val host = ComponentName(app, ComponentActivity::class.java)
                val pm = shadowOf(app.packageManager)
                pm.addActivityIfNotPresent(host)
                pm.addIntentFilterForActivity(
                    host,
                    IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
                )
                base.evaluate()
            }
        }
    }.around(rule)

    @Test fun timeline() = page("after-timeline", "Standup", PanelId.TIMELINE, "LOCAL") {
        TimelineScreen(events(), {}, zone(), clock = { now() }, tick = false)
    }

    @Test fun day() = page("after-day", "Standup", PanelId.DAILY, "DAILY") {
        DailyScreen(events(), LocalDate.now(), {}, {}, { _ -> }, zone())
    }

    @Test fun month() = page("after-month", YearMonth.now().month.name.take(3), PanelId.MONTHLY, "MONTH") {
        MonthScreen(events(), YearMonth.now(), LocalDate.now(), {}, {}, { _ -> }, zone())
    }

    @Test fun tasks() {
        page("after-tasks", "Buy milk", PanelId.TASKS, "TASKS") {
            TaskListBody(sampleTasks(), completed = false, onOpen = {}, onComplete = {}, onShowCompleted = {})
        }
    }

    @Test fun tasksDone() {
        page("after-tasks-done", "Sent the file", PanelId.TASKS, "DONE") {
            TaskListBody(sampleTasks(), completed = true, onOpen = {}, onComplete = {}, onShowCompleted = {})
        }
    }

    @Test fun settings() = show("after-settings", "COLOURS") {
        HudShell(
            status = "SETTINGS",
            tabs = { OpSyncTabs(PanelId.TIMELINE, settingsSelected = true, onPanel = {}, onSettings = {}) },
            bottom = { MainDock({}, {}, {}, {}, {}) },
        ) {
            SettingsPage(AccentChoices()) {}
        }
    }

    @Test fun newEvent() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        show("after-new-event", "[ SAVE ]") { EditScreen(vm, 0L, granted = false) {} }
    }

    @Test fun newTask() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        show("after-task", "[ SAVE ]") { TaskEditScreen(vm, 0L) {} }
    }

    @Test fun search() = show("after-search", "PAST") {
        HudShell(status = "SEARCH", bottom = { SearchDock() }) {
            SearchBody(events(), zone(), {}, clock = { now() }, tick = false)
        }
    }

    @Test fun importPreview() {
        val plan = IcsImport.Plan(
            source = "Scheduler",
            method = null,
            changes = listOf(IcsImport.Change(IcsImport.Action.INSERT, "u1", "Standup")),
        )
        val calendar = IcsParser.Calendar(null, "Scheduler", emptyList(), emptyList())
        show("after-import", "COMMIT") {
            ImportScreen(ImportUi.Ready(calendar, plan), onConfirm = {}, onClose = {})
        }
    }

    @Test fun calendars() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        show("after-calendars", "BACKUP") {
            CalendarsScreen(vm, granted = false, requestAccess = {}, onBack = {})
        }
    }

    @Test fun moreMenu() {
        show("after-more", "Standup") {
            HudShell("LOCAL", tabs = {
                OpSyncTabs(PanelId.TIMELINE, settingsSelected = false, onPanel = {}, onSettings = {})
            }, bottom = { MainDock({}, {}, {}, {}, {}) }) {
                TimelineScreen(events(), {}, zone(), clock = { now() }, tick = false)
            }
        }
        rule.onNodeWithContentDescription("More").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("IMPORT").assertExists()
        rule.onNodeWithText("EXPORT").assertExists()
        rule.onNodeWithText("SYNC").assertExists()
        save("after-more")
    }

    @Test fun datePicker() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        show("after-date-picker", "[ SAVE ]") { EditScreen(vm, 0L, granted = false) {} }
        rule.onNode(androidx.compose.ui.test.hasTestTag("startDate")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("PICK DATE", substring = true).assertExists()
        save("after-date-picker")
    }

    @Test fun timePicker() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        show("after-time-picker", "[ SAVE ]") { EditScreen(vm, 0L, granted = false) {} }
        rule.onNode(androidx.compose.ui.test.hasTestTag("startTime")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("PICK TIME", substring = true).assertExists()
        save("after-time-picker")
    }

    @Test fun backConfirm() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        rule.setContent {
            OpSyncChrome {
                HudWindow(Modifier.fillMaxSize().padding(CybrTheme.tokens.spacing.s)) {
                    ProvideHudGlitch { EditScreen(vm, 0L, granted = false) {} }
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasTestTag("title")).performTextInput("A")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("DISCARD CHANGES?").assertExists()
        val dir = File(System.getProperty("opsync.shots") ?: "build/screenshots")
        dir.mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = File(dir, "after-back-confirm-$widthDp.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun page(name: String, needle: String, panel: PanelId, status: String, content: @Composable () -> Unit) {
        show(name, needle) {
            HudShell(
                status,
                tabs = { OpSyncTabs(panel, settingsSelected = false, onPanel = {}, onSettings = {}) },
                bottom = { MainDock({}, {}, {}, {}, {}) },
            ) { content() }
        }
    }

    @Composable
    private fun SearchDock() {
        val back = rememberHudBackGuard(dirty = false, onBack = {})
        val colors = CybrTheme.tokens.colors
        HudDock(
            end = HudDockEnd.Back(back),
            primary = HudDockAction("Create", colors.green, onClick = {}),
            windowInsets = WindowInsets(0.dp),
        )
    }

    private fun show(name: String, needle: String, content: @Composable () -> Unit) {
        rule.setContent {
            OpSyncChrome {
                HudWindow(Modifier.fillMaxSize().padding(CybrTheme.tokens.spacing.s)) {
                    ProvideHudGlitch { content() }
                }
            }
        }
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithText(needle, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty(),
        )
        save(name)
    }

    private fun save(name: String) {
        val dir = File(System.getProperty("opsync.shots") ?: "build/screenshots")
        dir.mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = File(dir, "$name-$widthDp.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun zone() = ZoneId.systemDefault()
    private fun now() = LocalDate.now().atTime(14, 30).atZone(zone()).toInstant().toEpochMilli()

    private fun events(): List<Event> {
        val day = LocalDate.now()
        return listOf(at(day, 9, 1, "Standup"), at(day, 16, 2, "Review"))
    }

    private fun at(day: LocalDate, hour: Int, id: Long, title: String): Event {
        val start = day.atTime(hour, 0).atZone(zone()).toInstant().toEpochMilli()
        return Event(id = id, title = title, location = "Lab", startUtc = start, endUtc = start + 3_600_000, timeZone = zone().id)
    }

    private fun sampleTasks(): List<Task> {
        val due = LocalDate.now().plusDays(2).atStartOfDay(zone()).toInstant().toEpochMilli()
        return listOf(
            Task(id = 1, title = "Buy milk", dueUtc = due),
            Task(id = 2, title = "Write report", importance = Importance.IMPORTANT),
            Task(id = 3, title = "Sent the file", completed = true),
        )
    }
}
