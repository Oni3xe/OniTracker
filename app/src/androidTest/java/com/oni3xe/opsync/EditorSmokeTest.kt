package com.oni3xe.opsync

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.OpSyncDb
import com.oni3xe.opsync.ui.FormMath
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens the editor, changes every text field (the crash was any edit that grew the text),
 * toggles all-day, saves, and checks the process and the stored event.
 */
@RunWith(AndroidJUnit4::class)
class EditorSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun emptyDatabase() {
        runBlocking { db().clearAllTables() }
        rule.activityRule.scenario.recreate()
    }

    @Test fun editDatesTimesAndAllDayLeavesTheAppAlive() {
        rule.onNodeWithContentDescription("Create").performClick()
        awaitTag("title")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Create").assertExists()

        rule.onNodeWithContentDescription("Create").performClick()
        awaitTag("title")
        rule.onNodeWithContentDescription("Save").performClick()
        awaitText("!! Title is required")
        assertAlive()

        setField("title", "Standup")
        setField("location", "Lab")
        setField("notes", "Bring the notes")
        setField("zone", "America/Toronto")
        setField("rrule", "FREQ=DAILY")
        val startDay = LocalDate.parse(fieldText("startDate"))
        pickDate("endDate", startDay.minusMonths(1).withDayOfMonth(1))
        rule.onNodeWithText("Local only (this device)").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Save").performClick()
        awaitText("!! End must be after start")
        assertAlive()

        // An unknown zone never reaches validation: the form rejects it before save.
        setField("zone", "Mars/Olympus")
        rule.onNodeWithContentDescription("Save").performClick()
        awaitText("!! Check the dates, times and time zone")
        assertAlive()

        setField("zone", "America/Toronto")
        pickDate("endDate", startDay)
        shiftTime("endTime", 1)
        rule.onNodeWithContentDescription("Save").performClick()

        val timedStart = FormMath.toMillis(fieldText("startDate"), fieldText("startTime"), "America/Toronto", allDay = false, isEnd = false)
        val timedEnd = FormMath.toMillis(fieldText("endDate"), fieldText("endTime"), "America/Toronto", allDay = false, isEnd = true)
        val timed = awaitStored("Standup")
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(timedStart, timed.startUtc)
        assertEquals(timedEnd, timed.endUtc)
        assertEquals("America/Toronto", timed.timeZone)
        assertEquals("Lab", timed.location)
        assertEquals("Bring the notes", timed.notes)
        assertEquals("FREQ=DAILY", timed.rrule)
        assertFalse(timed.allDay)
        assertNull(timed.systemCalendarId)
        assertAlive()

        openEvent("Standup")
        awaitTag("endTime")
        val day = LocalDate.parse(fieldText("startDate"))
        val pickedStart = day.plusDays(2)
        val pickedEnd = day.plusDays(3)
        pickDate("startDate", pickedStart)
        pickDate("endDate", pickedEnd)
        rule.onNodeWithTag("startDate").assertTextEquals(pickedStart.toString())
        rule.onNodeWithTag("endDate").assertTextEquals(pickedEnd.toString())
        rule.onNodeWithText("All day").performScrollTo().performClick()
        rule.onNodeWithTag("endTime").assertDoesNotExist()
        rule.onNodeWithTag("startTime").assertDoesNotExist()
        rule.onNodeWithContentDescription("Save").performClick()

        val allDayStart = FormMath.toMillis(pickedStart.toString(), "", "UTC", allDay = true, isEnd = false)
        val allDayEnd = FormMath.toMillis(pickedEnd.toString(), "", "UTC", allDay = true, isEnd = true)
        val saved = awaitStored("Standup") { it.allDay }
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(allDayStart, saved.startUtc)
        assertEquals(allDayEnd, saved.endUtc)
        assertEquals("UTC", saved.timeZone)
        assertEquals("Lab", saved.location)
        assertEquals("Bring the notes", saved.notes)
        assertEquals("FREQ=DAILY", saved.rrule)
        assertTrue(saved.allDay)
        assertAlive()

        openEvent("Standup")
        awaitTag("startDate")
        rule.onNodeWithTag("startDate").assertTextEquals(pickedStart.toString())
        rule.onNodeWithTag("endDate").assertTextEquals(pickedEnd.toString())
        rule.onNodeWithTag("endTime").assertDoesNotExist()
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitUntil(timeoutMillis = 8_000) { stored().isEmpty() }
        rule.onNodeWithText("Standup").assertDoesNotExist()
        rule.onNodeWithContentDescription("Create").assertExists()
        assertAlive()
    }

    /** Opens the date picker on [tag] and sets [target]. The button shows the current ISO date. */
    private fun pickDate(tag: String, target: LocalDate) {
        val current = LocalDate.parse(fieldText(tag))
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        val months = ChronoUnit.MONTHS.between(YearMonth.from(current), YearMonth.from(target)).toInt()
        val step = if (months >= 0) "Next month" else "Previous month"
        repeat(kotlin.math.abs(months)) { rule.onNodeWithContentDescription(step).performClick() }
        rule.onNodeWithContentDescription(target.toString()).performClick()
        rule.onNodeWithText("SET").performClick()
    }

    /** Steps the time picker by whole hours and confirms. */
    private fun shiftTime(tag: String, hours: Int) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        val which = if (hours >= 0) "Hour up" else "Hour down"
        repeat(kotlin.math.abs(hours)) { rule.onNodeWithContentDescription(which).performClick() }
        rule.onNodeWithText("SET").performClick()
    }

    private fun fieldText(tag: String): String {
        rule.onNodeWithTag(tag).performScrollTo()
        val texts = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
        return texts?.joinToString("") { it.text } ?: error("no text on $tag")
    }

    /** Grow the text first. That is the edit that crashed, then put the real value in. */
    private fun setField(tag: String, value: String) {
        val node = rule.onNodeWithTag(tag)
        node.performScrollTo()
        node.performTextReplacement(value + "9")
        node.performTextReplacement(value)
        node.assertTextEquals(value)
    }

    private fun openEvent(title: String) {
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(title))
        rule.onNodeWithText(title).performClick()
    }

    private fun awaitTag(tag: String) {
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitText(text: String) {
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitStored(title: String, accept: (Event) -> Boolean = { true }): Event {
        lateinit var found: Event
        rule.waitUntil(timeoutMillis = 8_000) {
            val match = stored().firstOrNull { it.title == title && accept(it) }
            if (match != null) found = match
            match != null
        }
        return found
    }

    private fun stored(): List<Event> = runBlocking { db().events().all().filter { !it.deleted } }

    private fun db() = OpSyncDb.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun assertAlive() {
        assertFalse(rule.activity.isFinishing)
        assertFalse(rule.activity.isDestroyed)
    }
}
