package com.oni3xe.opsync

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.EditScreen
import com.oni3xe.opsync.ui.MainDock
import com.oni3xe.opsync.ui.MainViewModel
import com.oni3xe.opsync.ui.SearchBody
import com.oni3xe.opsync.ui.TaskEditScreen
import com.oni3xe.opsync.ui.panels.DailyScreen
import com.oni3xe.opsync.ui.panels.OpSyncTabs
import com.oni3xe.opsync.ui.panels.PanelId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Rendered docks, the Settings tab, form alignment, list separators, and the Back guard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class NavFormTest {
    private val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rules: TestRule = RuleChain.outerRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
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

    @Test fun mainDockIsSearchThenCreateThenMore() {
        var imported = 0
        var exported = 0
        var synced = 0
        rule.setContent {
            CybrTheme {
                MainDock(
                    onSearch = {},
                    onCreate = {},
                    onImport = { imported++ },
                    onExport = { exported++ },
                    onSync = { synced++ },
                )
            }
        }
        rule.waitForIdle()
        val search = rule.onNodeWithContentDescription("Search").getUnclippedBoundsInRoot()
        val create = rule.onNodeWithContentDescription("Create").getUnclippedBoundsInRoot()
        val more = rule.onNodeWithContentDescription("More").getUnclippedBoundsInRoot()
        assertTrue(search.left < create.left && create.left < more.left)
        assertTrue(more.right > create.right)
        assertTrue(rule.onAllNodesWithText("TODAY", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("More").performClick()
        rule.waitForIdle()
        listOf("IMPORT", "EXPORT", "SYNC").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("IMPORT").performClick()
        rule.waitForIdle()
        assertEquals(1, imported)
        assertEquals(0, exported)
        assertEquals(0, synced)
        rule.onAllNodesWithText("IMPORT").assertCountEquals(0)
    }

    @Test fun newEditorIsSaveThenBack() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        rule.setContent { CybrTheme { EditScreen(vm, 0L, granted = false) {} } }
        rule.waitForIdle()
        val save = rule.onNodeWithText("[ SAVE ]").getUnclippedBoundsInRoot()
        val back = rule.onNodeWithText("[ BACK ]").getUnclippedBoundsInRoot()
        assertTrue(save.left < back.left)
        assertTrue(rule.onAllNodesWithText("[ DELETE ]").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("[ CANCEL ]").fetchSemanticsNodes().isEmpty())
    }

    @Test fun settingsTabIsTheFarRightIcon() {
        rule.setContent {
            CybrTheme {
                OpSyncTabs(PanelId.TASKS, settingsSelected = false, onPanel = {}, onSettings = {})
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("TASKS").assertExists()
        rule.onNodeWithContentDescription("Settings").assertExists()
        assertTrue(rule.onAllNodesWithText("SETTINGS").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("CNT").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("COUNTDOWN").fetchSemanticsNodes().isEmpty())
        val tasks = rule.onNodeWithText("TASKS").getUnclippedBoundsInRoot()
        val day = rule.onNodeWithText("DAY").getUnclippedBoundsInRoot()
        val settings = rule.onNodeWithContentDescription("Settings").getUnclippedBoundsInRoot()
        assertTrue(day.left < tasks.left)
        assertTrue(settings.left.value + 1f >= tasks.right.value)
        assertEquals(48f, (settings.right - settings.left).value, 2f)
    }

    @Test fun eventFieldsShareOneStartAndTheTimePairAligns() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        rule.setContent { CybrTheme { EditScreen(vm, 0L, granted = false) {} } }
        rule.waitForIdle()
        val starts = listOf("title", "location", "notes", "startDate", "endDate", "zone", "rrule").map { left(it) }
        starts.forEach { assertEquals(starts.first(), it, 1f) }
        assertEquals(left("startTime"), left("endTime"), 1f)
        assertEquals(left("startDate"), left("startTime"), 1f)
        val titleTop = rule.onNodeWithTag("title").getUnclippedBoundsInRoot()
        val save = rule.onNodeWithContentDescription("Save").getUnclippedBoundsInRoot()
        assertTrue("save sits below the fields", save.top > titleTop.bottom)
    }

    @Test fun taskFieldsShareOneStart() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        rule.setContent { CybrTheme { TaskEditScreen(vm, 0L) {} } }
        rule.waitForIdle()
        val starts = listOf("taskTitle", "taskNotes", "taskDue").map { left(it) }
        starts.forEach { assertEquals(starts.first(), it, 1f) }
        assertTrue(rule.onNodeWithText("[ SAVE ]").getUnclippedBoundsInRoot().left < rule.onNodeWithText("[ BACK ]").getUnclippedBoundsInRoot().left)
        assertTrue(rule.onAllNodesWithText("[ DELETE ]").fetchSemanticsNodes().isEmpty())
    }

    @Test fun eventListRowsMeetOnAFullWidthSeparator() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now()
        val events = listOf(event(day, 9, 1, "Standup", zone), event(day, 16, 2, "Review", zone))
        rule.setContent {
            CybrTheme {
                Box(Modifier.fillMaxSize()) {
                    DailyScreen(events, day, {}, {}, {}, zone)
                }
            }
        }
        rule.waitForIdle()
        val list = rule.onNodeWithTag("event-list").getUnclippedBoundsInRoot()
        val rows = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("event-row"))
        rows.assertCountEquals(2)
        val first = rows[0].getUnclippedBoundsInRoot()
        val second = rows[1].getUnclippedBoundsInRoot()
        assertEquals(list.left.value, first.left.value, 1f)
        assertEquals((list.right - list.left).value, (first.right - first.left).value, 1f)
        assertEquals(first.left.value, second.left.value, 1f)
        assertEquals((first.right - first.left).value, (second.right - second.left).value, 1f)
        assertTrue((first.bottom - first.top).value >= 64f)
        val gap = second.top.value - first.bottom.value
        assertTrue("separator gap was $gap", gap in 0f..3f)
    }

    @Test fun aLongDayListScrolls() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now()
        val events = (1..30).map { hour ->
            val start = day.atStartOfDay(zone).plusMinutes(hour * 20L).toInstant().toEpochMilli()
            Event(id = hour.toLong(), title = "Item $hour", startUtc = start, endUtc = start + 60_000, timeZone = zone.id)
        }
        rule.setContent {
            CybrTheme {
                Box(Modifier.fillMaxSize()) { DailyScreen(events, day, {}, {}, {}, zone) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Item 1").assertExists()
        rule.onNodeWithTag("event-list").performScrollToIndex(25)
        rule.waitForIdle()
        rule.onNodeWithText("Item 26").assertExists()
    }

    @Test fun searchRowsCarryACountdown() {
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now()
        val events = listOf(event(day, 9, 1, "Standup", zone), event(day, 16, 2, "Review", zone))
        val now = day.atTime(14, 30).atZone(zone).toInstant().toEpochMilli()
        rule.setContent {
            CybrTheme {
                Box(Modifier.fillMaxSize()) {
                    SearchBody(events, zone, {}, clock = { now }, tick = false)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("PAST T-", substring = true).assertExists()
        assertTrue(rule.onAllNodesWithText("T-", substring = true).fetchSemanticsNodes().size >= 2)
    }

    @Test fun backLeavesACleanEditorAndAsksWhenItIsDirty() {
        val vm = MainViewModel(RuntimeEnvironment.getApplication())
        var left = 0
        rule.setContent { CybrTheme { EditScreen(vm, 0L, granted = false) { left++ } } }
        rule.waitForIdle()
        rule.onNodeWithText("[ BACK ]").performClick()
        rule.waitForIdle()
        assertEquals(1, left)

        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
        assertEquals("system back on a clean editor leaves", 2, left)
        rule.onAllNodesWithText("DISCARD CHANGES?").assertCountEquals(0)

        rule.onNodeWithTag("title").performTextInput("A")
        rule.onNodeWithText("[ BACK ]").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("DISCARD CHANGES?").assertExists()
        assertEquals(2, left)
        rule.onNodeWithText("KEEP EDITING").performClick()
        rule.waitForIdle()
        assertEquals(2, left)
        rule.onNodeWithTag("title").assertExists()
        rule.onAllNodesWithText("DISCARD CHANGES?").assertCountEquals(0)

        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
        rule.onNodeWithText("DISCARD CHANGES?").assertExists()
        rule.onNodeWithText("DISCARD").performClick()
        rule.waitForIdle()
        assertEquals(3, left)
    }

    private fun left(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().left.value

    private fun event(day: LocalDate, hour: Int, id: Long, title: String, zone: ZoneId): Event {
        val start = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return Event(id = id, title = title, location = "Lab", startUtc = start, endUtc = start + 3_600_000, timeZone = zone.id)
    }
}
