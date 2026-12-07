package com.oni3xe.opsync

import com.oni3xe.chromekit.HUD_DOCK_MAX
import com.oni3xe.chromekit.HUD_NAV_LABELLED_MAX
import com.oni3xe.chromekit.HudNavTabMode
import com.oni3xe.chromekit.hudNavTabLayout
import com.oni3xe.chromekit.requireHudDockCount
import com.oni3xe.opsync.ui.EventDraft
import com.oni3xe.opsync.ui.ScreenNav
import com.oni3xe.opsync.ui.TaskDraft
import com.oni3xe.opsync.ui.eventDirty
import com.oni3xe.opsync.ui.taskDirty
import com.oni3xe.opsync.ui.timeline.TimelineModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dock slots, Settings as the icon tab, and the back-guard dirty rule. */
class ScreenNavTest {
    @Test fun everyDockIsOneToThreeAndSlotsAreFixed() {
        assertTrue(ScreenNav.screens.isNotEmpty())
        ScreenNav.screens.forEach { dock ->
            assertTrue(dock.labels.toString(), dock.labels.size in 1..HUD_DOCK_MAX)
            requireHudDockCount(dock.labels.size)
            assertEquals(dock.end, dock.labels.last())
        }
        val error = runCatching { requireHudDockCount(HUD_DOCK_MAX + 1) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun mainDockIsSearchCreateMoreAndTodayIsGone() {
        assertEquals(listOf("Search", "Create", "More"), ScreenNav.main.labels)
        assertEquals(listOf("Import", "Export", "Sync"), ScreenNav.moreMenu)
        assertEquals(listOf("Create", "Back"), ScreenNav.search.labels)
        assertEquals(listOf("Save", "Back"), ScreenNav.eventNew.labels)
        assertEquals(listOf("Delete", "Save", "Back"), ScreenNav.eventEdit.labels)
        assertEquals(ScreenNav.eventNew.labels, ScreenNav.taskNew.labels)
        assertEquals(ScreenNav.eventEdit.labels, ScreenNav.taskEdit.labels)
        assertEquals(listOf("Back"), ScreenNav.import.labels)
        assertEquals(listOf("Retry", "Setup", "Back"), ScreenNav.syncDenied.labels)
        assertEquals(listOf("Back"), ScreenNav.syncGranted.labels)
        val dockWords = ScreenNav.screens.flatMap { it.labels }
        assertFalse(dockWords.any { it.equals("Today", ignoreCase = true) })
        assertFalse(dockWords.any { it.equals("Cancel", ignoreCase = true) })
        assertFalse(dockWords.any { it.equals("Settings", ignoreCase = true) || it.equals("Set", ignoreCase = true) })
        assertFalse(dockWords.any { it.equals("New", ignoreCase = true) })
        assertEquals(listOf("Commit", "Cancel"), ScreenNav.importPreview)
    }

    @Test fun settingsIsTheFarRightIconTab() {
        assertEquals(listOf("TML", "DAY", "MON", "TASKS"), ScreenNav.pageTabs)
        assertEquals(listOf("Timeline", "Daily", "Monthly", "Tasks"), ScreenNav.pageTabNames)
        assertEquals(4, ScreenNav.pageTabs.size)
        assertTrue(ScreenNav.pageTabs.size + 1 > HUD_NAV_LABELLED_MAX)
        assertTrue(ScreenNav.settingsIsIcon)
        assertEquals(HudNavTabMode.Hamburger, hudNavTabLayout(ScreenNav.pageTabs.size, 360f).mode)
        assertEquals(HudNavTabMode.Hamburger, hudNavTabLayout(ScreenNav.pageTabs.size, 411f).mode)
    }

    @Test fun anEditIsDirtyUntilItMatchesTheLastSave() {
        val saved = EventDraft(
            title = "Standup", location = "", notes = "", allDay = false, zone = "UTC",
            startDate = "2026-12-02", startTime = "09:00", endDate = "2026-12-02", endTime = "10:00",
            rrule = "", calendarId = -1L, importance = "NORMAL",
        )
        assertFalse(eventDirty(saved, saved))
        assertTrue(eventDirty(saved.copy(title = "Standup!"), saved))
        assertFalse(eventDirty(saved.copy(title = "Standup!"), saved.copy(title = "Standup!")))
        val task = TaskDraft("Buy milk", "", "", "NORMAL")
        assertFalse(taskDirty(task, task))
        assertTrue(taskDirty(task.copy(due = "2026-12-20"), task))
    }

    @Test fun countdownNamesTheFutureThePresentAndThePast() {
        val start = 1_000_000L
        val end = start + 60_000L
        assertEquals(TimelineModel.countdown(10_000L), TimelineModel.until(start, end, start - 10_000L))
        assertEquals("NOW", TimelineModel.until(start, end, start))
        assertEquals("NOW", TimelineModel.until(start, end, end - 1))
        assertTrue(TimelineModel.until(start, end, end).startsWith("PAST "))
        assertEquals("PAST " + TimelineModel.countdown(5_000L), TimelineModel.until(start, end, end + 5_000L))
    }
}
