package com.oni3xe.opsync

import android.provider.CalendarContract.Events
import com.oni3xe.opsync.calendar.CalendarMapping
import com.oni3xe.opsync.calendar.SystemEventRow
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMappingTest {
    private val day = 86_400_000L
    private val hour = 3_600_000L
    private val t0 = 1_795_000_000_000L
    private val midnight = (t0 / day) * day

    private val timed = Event(
        uid = "abc@opsync", title = "Gym", location = "Home", notes = "legs",
        startUtc = t0, endUtc = t0 + hour, timeZone = "America/Toronto",
    )

    @Test fun nonRecurringWritesDtendNotDuration() {
        val v = CalendarMapping.toValues(timed, calendarId = 7, forInsert = true)
        assertEquals(7L, v[Events.CALENDAR_ID])
        assertEquals(t0, v[Events.DTSTART])
        assertEquals(t0 + hour, v[Events.DTEND])
        assertEquals("America/Toronto", v[Events.EVENT_TIMEZONE])
        assertEquals(0, v[Events.ALL_DAY])
        assertEquals("abc@opsync", v[Events.UID_2445])
        assertTrue(v.containsKey(Events.DURATION)); assertNull(v[Events.DURATION])
        assertTrue(v.containsKey(Events.RRULE)); assertNull(v[Events.RRULE])
    }

    @Test fun recurringWritesRruleAndDurationNotDtend() {
        val v = CalendarMapping.toValues(timed.copy(rrule = "FREQ=DAILY;COUNT=5"), 7, forInsert = false)
        assertEquals("FREQ=DAILY;COUNT=5", v[Events.RRULE])
        assertEquals("P3600S", v[Events.DURATION])
        assertTrue(v.containsKey(Events.DTEND)); assertNull(v[Events.DTEND])
    }

    @Test fun allDayUsesUtcMidnightAndUtcZone() {
        val e = timed.copy(allDay = true, startUtc = midnight, endUtc = midnight + 2 * day, timeZone = "UTC")
        val v = CalendarMapping.toValues(e, 1, forInsert = false)
        assertEquals(1, v[Events.ALL_DAY])
        assertEquals("UTC", v[Events.EVENT_TIMEZONE])
        assertEquals(midnight, v[Events.DTSTART])
        assertEquals(midnight + 2 * day, v[Events.DTEND])
        assertEquals("P2D", CalendarMapping.toValues(e.copy(rrule = "FREQ=YEARLY"), 1, forInsert = false)[Events.DURATION])
    }

    @Test fun uid2445OnlyWrittenOnInsert() {
        assertEquals("abc@opsync", CalendarMapping.toValues(timed, 7, forInsert = true)[Events.UID_2445])
        assertFalse(CalendarMapping.toValues(timed, 7, forInsert = false).containsKey(Events.UID_2445))
    }

    private fun row(
        dtEnd: Long? = t0 + hour, duration: String? = null, allDay: Boolean = false, rrule: String? = null,
        start: Long = t0, uid: String? = "sys-uid",
    ) = SystemEventRow(
        id = 42, calendarId = 3, title = "Dentist", location = "Clinic", description = "bring card",
        dtStart = start, dtEnd = dtEnd, duration = duration, timeZone = "Europe/Paris", allDay = allDay,
        rrule = rrule, uid2445 = uid,
    )

    @Test fun rowMapsToSystemEvent() {
        val e = CalendarMapping.fromRow(row(), existing = null, now = 5)
        assertEquals("sys-uid", e.uid)
        assertEquals("Dentist", e.title); assertEquals("Clinic", e.location); assertEquals("bring card", e.notes)
        assertEquals(t0, e.startUtc); assertEquals(t0 + hour, e.endUtc)
        assertEquals("Europe/Paris", e.timeZone)
        assertEquals(EventSource.SYSTEM, e.source)
        assertEquals(3L, e.systemCalendarId); assertEquals(42L, e.systemEventId)
        assertFalse(e.dirty)
    }

    @Test fun recurringRowUsesDurationForEnd() {
        val e = CalendarMapping.fromRow(row(dtEnd = null, duration = "PT1H30M", rrule = "FREQ=WEEKLY"), null)
        assertEquals(t0 + 90 * 60_000L, e.endUtc)
        assertEquals("FREQ=WEEKLY", e.rrule)
    }

    @Test fun allDayRowKeepsUtcMidnight() {
        val e = CalendarMapping.fromRow(row(start = midnight, dtEnd = null, duration = "P1D", allDay = true), null)
        assertEquals(midnight, e.startUtc); assertEquals(midnight + day, e.endUtc)
        assertTrue(e.allDay); assertEquals("UTC", e.timeZone)
    }

    @Test fun existingIdentityKeptAndMissingUidFallsBack() {
        val existing = timed.copy(id = 9, uid = "keep-me", sequence = 4, etag = "\"e1\"")
        val e = CalendarMapping.fromRow(row(), existing)
        assertEquals(9L, e.id); assertEquals("keep-me", e.uid); assertEquals(4, e.sequence); assertEquals("\"e1\"", e.etag)
        val flagged = timed.copy(id = 9, importance = com.oni3xe.opsync.data.Importance.CRITICAL, countdown = true)
        val kept = CalendarMapping.fromRow(row(), flagged)
        assertEquals(com.oni3xe.opsync.data.Importance.CRITICAL, kept.importance)
        assertTrue(kept.countdown)
        val fallback = CalendarMapping.fromRow(row(uid = null), null).uid
        assertTrue(CalendarMapping.isFallbackUid(fallback))
        assertTrue(fallback.startsWith("android-event-42-"))
    }

    @Test fun roundTripPreservesContent() {
        val v = CalendarMapping.toValues(timed, 3, forInsert = true)
        val back = CalendarMapping.fromRow(
            SystemEventRow(
                id = 1, calendarId = 3, title = v[Events.TITLE] as String, location = v[Events.EVENT_LOCATION] as String,
                description = v[Events.DESCRIPTION] as String, dtStart = v[Events.DTSTART] as Long,
                dtEnd = v[Events.DTEND] as Long?, duration = v[Events.DURATION] as String?,
                timeZone = v[Events.EVENT_TIMEZONE] as String, allDay = v[Events.ALL_DAY] == 1,
                rrule = v[Events.RRULE] as String?, uid2445 = v[Events.UID_2445] as String,
            ),
            existing = null,
        )
        assertTrue(CalendarMapping.sameContent(timed.copy(systemCalendarId = 3), back))
        assertEquals(timed.uid, back.uid)
    }

    @Test fun fallbackUidsNeverCollide() {
        // Same provider id (e.g. an old device's id reused on the new phone) must still give distinct UIDs.
        val uids = List(1000) { CalendarMapping.fallbackUid(42) }.toSet()
        assertEquals(1000, uids.size)
    }

    @Test fun durationParsing() {
        assertEquals(3_600_000L, CalendarMapping.parseDuration("P3600S"))
        assertEquals(3_600_000L, CalendarMapping.parseDuration("PT1H"))
        assertEquals(day + 2 * hour, CalendarMapping.parseDuration("P1DT2H"))
        assertEquals(14 * day, CalendarMapping.parseDuration("P2W"))
        assertEquals(-15 * 60_000L, CalendarMapping.parseDuration("-PT15M"))
        assertNull(CalendarMapping.parseDuration("P"))
        assertNull(CalendarMapping.parseDuration("garbage"))
    }
}
