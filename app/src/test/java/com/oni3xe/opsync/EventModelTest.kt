package com.oni3xe.opsync

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventValidation
import com.oni3xe.opsync.ui.FormMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId

class EventModelTest {
    private val day = 86_400_000L
    private fun ms(s: String, zone: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(s), ZoneId.of(zone)).toInstant().toEpochMilli()

    private val timed = Event(
        title = "Standup",
        startUtc = ms("2026-11-20T09:00", "America/Toronto"),
        endUtc = ms("2026-11-20T09:30", "America/Toronto"),
        timeZone = "America/Toronto",
    )

    @Test fun validTimedEventPasses() = assertTrue(EventValidation.validate(timed).isEmpty())

    @Test fun endMustBeAfterStart() {
        val errs = EventValidation.validate(timed.copy(endUtc = timed.startUtc))
        assertTrue(errs.contains("End must be after start"))
    }

    @Test fun titleRequired() = assertTrue(EventValidation.validate(timed.copy(title = "  ")).contains("Title is required"))

    @Test fun unknownTimeZoneRejected() {
        assertTrue(EventValidation.validate(timed.copy(timeZone = "Mars/Olympus")).any { it.startsWith("Unknown time zone") })
    }

    @Test fun allDayMustSitOnUtcMidnight() {
        val bad = timed.copy(allDay = true, timeZone = "UTC")
        assertTrue(EventValidation.validate(bad).any { it.startsWith("All-day") })
    }

    @Test fun normalizeAllDayUsesLocalDatesAtUtcMidnight() {
        // 23:30 in Toronto on Nov 20 is already Nov 21 in UTC; the local date must win.
        val e = timed.copy(
            allDay = true,
            startUtc = ms("2026-11-20T23:30", "America/Toronto"),
            endUtc = ms("2026-11-20T23:45", "America/Toronto"),
        )
        val n = EventValidation.normalizeAllDay(e)
        assertEquals(ms("2026-11-20T00:00", "UTC"), n.startUtc)
        assertEquals(n.startUtc + day, n.endUtc) // at least one day, end exclusive
        assertEquals("UTC", n.timeZone)
        assertTrue(EventValidation.validate(n).isEmpty())
    }

    @Test fun rruleStoredVerbatim() {
        val rule = "FREQ=WEEKLY;BYDAY=MO,WE;UNTIL=20270101T000000Z"
        val e = timed.copy(rrule = rule)
        assertEquals(rule, e.rrule)
        assertEquals(rule, EventValidation.normalizeAllDay(e).rrule)
        assertTrue(EventValidation.validate(e).isEmpty())
        assertTrue(EventValidation.validate(e.copy(rrule = "WEEKLY")).isNotEmpty())
    }

    @Test fun uidsAreUnique() = assertNotEquals(Event(title = "a", startUtc = 0, endUtc = 1, timeZone = "UTC").uid,
        Event(title = "a", startUtc = 0, endUtc = 1, timeZone = "UTC").uid)

    @Test fun formAllDayEndIsInclusiveInFormExclusiveInModel() {
        val s = FormMath.toMillis("2026-12-24", "", "UTC", allDay = true, isEnd = false)!!
        val e = FormMath.toMillis("2026-12-26", "", "UTC", allDay = true, isEnd = true)!!
        assertEquals(3 * day, e - s)
        assertEquals("2026-12-26", FormMath.dateText(e, "UTC", allDay = true, isEnd = true))
    }

    @Test fun formTimedUsesZone() {
        assertEquals(ms("2026-11-20T09:00", "Europe/Paris"), FormMath.toMillis("2026-11-20", "09:00", "Europe/Paris", false, false))
        assertEquals(null, FormMath.toMillis("2026-13-40", "09:00", "UTC", false, false))
    }
}
