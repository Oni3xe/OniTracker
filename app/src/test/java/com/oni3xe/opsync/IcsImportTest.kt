package com.oni3xe.opsync

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import com.oni3xe.opsync.data.IcsImport
import com.oni3xe.opsync.data.IcsParser
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class IcsImportTest {
    private val toronto = ZoneId.of("America/Toronto")
    private val utc = ZoneOffset.UTC

    private fun ok(text: String, zone: ZoneId = utc, bytes: Int = text.toByteArray(Charsets.UTF_8).size): IcsParser.Calendar {
        val parsed = IcsParser.parse(text, zone, bytes)
        assertTrue(parsed.toString(), parsed is IcsParser.Result.Ok)
        return (parsed as IcsParser.Result.Ok).calendar
    }

    private fun rejected(text: String, bytes: Int = text.toByteArray(Charsets.UTF_8).size): String {
        val parsed = IcsParser.parse(text, utc, bytes)
        assertTrue(parsed.toString(), parsed is IcsParser.Result.Rejected)
        return (parsed as IcsParser.Result.Rejected).message
    }

    /** trimIndent cannot see through the interpolated body, so each line is trimmed. */
    private fun vevent(uid: String, body: String) = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Oni3xe//Scheduler//EN
        METHOD:PUBLISH
        X-WR-CALNAME:Scheduler
        BEGIN:VEVENT
        UID:$uid
        $body
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().lines().joinToString("\n") { it.trim() }

    @Test fun utcTimedEvent() {
        val cal = ok(vevent("a@scheduler.oni3xe", """
            DTSTART:20261120T150000Z
            DTEND:20261120T160000Z
            SUMMARY:Standup
        """.trimIndent()))
        val e = cal.events.single()
        assertEquals("Scheduler", cal.name)
        assertEquals("PUBLISH", cal.method)
        assertEquals("a@scheduler.oni3xe", e.uid)
        assertEquals("Standup", e.summary)
        assertFalse(e.allDay)
        assertEquals("Z", e.timeZone)
        assertEquals(ZonedDateTime.parse("2026-11-20T15:00:00Z").toInstant().toEpochMilli(), e.startUtc)
        assertEquals(ZonedDateTime.parse("2026-11-20T16:00:00Z").toInstant().toEpochMilli(), e.endUtc)
    }

    @Test fun crlfAndTzid() {
        val text = "BEGIN:VCALENDAR\r\nX-WR-CALNAME:Scheduler\r\nBEGIN:VEVENT\r\n" +
            "UID:tz@scheduler.oni3xe\r\n" +
            "DTSTART;TZID=America/Toronto:20261120T100000\r\n" +
            "DTEND;TZID=America/Toronto:20261120T113000\r\n" +
            "SUMMARY:Toronto\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val e = ok(text).events.single()
        val start = ZonedDateTime.of(2026, 11, 20, 10, 0, 0, 0, toronto).toInstant().toEpochMilli()
        val end = ZonedDateTime.of(2026, 11, 20, 11, 30, 0, 0, toronto).toInstant().toEpochMilli()
        assertEquals(start, e.startUtc)
        assertEquals(end, e.endUtc)
        assertEquals("America/Toronto", e.timeZone)
        assertFalse(e.allDay)
    }

    @Test fun allDayDateValue() {
        val e = ok(vevent("day@scheduler.oni3xe", """
            DTSTART;VALUE=DATE:20261120
            DTEND;VALUE=DATE:20261122
            SUMMARY:Trip
        """.trimIndent())).events.single()
        assertTrue(e.allDay)
        assertEquals("UTC", e.timeZone)
        assertEquals(LocalDate.of(2026, 11, 20).atStartOfDay(utc).toInstant().toEpochMilli(), e.startUtc)
        assertEquals(LocalDate.of(2026, 11, 22).atStartOfDay(utc).toInstant().toEpochMilli(), e.endUtc)
    }

    @Test fun floatingUsesSuppliedZone() {
        val e = ok(vevent("float@scheduler.oni3xe", """
            DTSTART:20261120T150000
            DTEND:20261120T160000
            SUMMARY:Float
        """.trimIndent()), zone = toronto).events.single()
        assertEquals(ZonedDateTime.of(2026, 11, 20, 15, 0, 0, 0, toronto).toInstant().toEpochMilli(), e.startUtc)
        assertEquals("America/Toronto", e.timeZone)
    }

    @Test fun durationWhenEndMissing() {
        val e = ok(vevent("dur@scheduler.oni3xe", """
            DTSTART:20261120T150000Z
            DURATION:PT90M
            SUMMARY:Block
        """.trimIndent())).events.single()
        assertEquals(90 * 60_000L, e.endUtc - e.startUtc)
    }

    @Test fun foldedLinesAndEscapes() {
        val text = "BEGIN:VCALENDAR\nX-WR-CALNAME:Scheduler\nBEGIN:VEVENT\n" +
            "UID:fold@scheduler.oni3xe\n" +
            "DTSTART:20261120T150000Z\n" +
            "DTEND:20261120T160000Z\n" +
            "SUMMARY:Meet the\n" +
            "  team\n" +
            "DESCRIPTION:Line1\\nLine2\\, semi\\; slash\\\\\n" +
            "LOCATION:Room\\, 1\n" +
            "RRULE:FREQ=WEEKLY;BYDAY=MO\n" +
            "END:VEVENT\nEND:VCALENDAR\n"
        val e = ok(text).events.single()
        assertEquals("Meet the team", e.summary)
        assertEquals("Line1\nLine2, semi; slash\\", e.description)
        assertEquals("Room, 1", e.location)
        assertEquals("FREQ=WEEKLY;BYDAY=MO", e.rrule)
    }

    @Test fun malformedEventSkippedGoodEventKept() {
        val text = """
            BEGIN:VCALENDAR
            X-WR-CALNAME:Scheduler
            BEGIN:VEVENT
            UID:bad@scheduler.oni3xe
            DTSTART:not-a-date
            SUMMARY:Bad
            END:VEVENT
            BEGIN:VEVENT
            UID:good@scheduler.oni3xe
            DTSTART:20261120T150000Z
            DTEND:20261120T160000Z
            SUMMARY:Good
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val cal = ok(text)
        assertEquals("good@scheduler.oni3xe", cal.events.single().uid)
        assertEquals("bad DTSTART", cal.skipped.single().reason)
    }

    @Test fun garbageDoesNotThrowAndIsRejected() {
        assertTrue(rejected("this is not a calendar \u0000\u0001").contains("VCALENDAR"))
        assertTrue(rejected("BEGIN:VCALENDAR\nBEGIN:VTODO\nUID:x\nEND:VTODO\nEND:VCALENDAR").contains("VEVENT"))
        val broken = "BEGIN:VCALENDAR\n::::\nBEGIN:VEVENT\nNOT A PROPERTY\nEND:VEVENT\nEND:VCALENDAR"
        val cal = ok(broken)
        assertTrue(cal.events.isEmpty())
        assertEquals("missing UID", cal.skipped.single().reason)
    }

    @Test fun oversizedRejectedBeforeParse() {
        val message = rejected("BEGIN:VCALENDAR\nBEGIN:VEVENT\nEND:VEVENT\nEND:VCALENDAR", bytes = IcsParser.MAX_BYTES + 1)
        assertTrue(message.contains("1 MB"))
    }

    @Test fun tooManyEventsRejected() {
        val body = (1..IcsParser.MAX_EVENTS + 1).joinToString("\n") {
            "BEGIN:VEVENT\nUID:$it@scheduler.oni3xe\nDTSTART:20261120T150000Z\nSUMMARY:E\nEND:VEVENT"
        }
        val message = rejected("BEGIN:VCALENDAR\nX-WR-CALNAME:Scheduler\n$body\nEND:VCALENDAR")
        assertTrue(message.contains(IcsParser.MAX_EVENTS.toString()))
    }

    @Test fun alarmAndTodoIgnored() {
        val text = """
            BEGIN:VCALENDAR
            X-WR-CALNAME:Scheduler
            BEGIN:VTODO
            UID:task@scheduler.oni3xe
            SUMMARY:Ignore
            END:VTODO
            BEGIN:VEVENT
            UID:keep@scheduler.oni3xe
            DTSTART:20261120T150000Z
            SUMMARY:Keep
            BEGIN:VALARM
            SUMMARY:Alarm text
            TRIGGER:-PT15M
            END:VALARM
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val e = ok(text).events.single()
        assertEquals("keep@scheduler.oni3xe", e.uid)
        assertEquals("Keep", e.summary)
    }

    @Test fun unknownTimeZoneSkipsEvent() {
        val cal = ok(vevent("z@scheduler.oni3xe", """
            DTSTART;TZID=Mars/Olympus:20261120T100000
            SUMMARY:Nope
        """.trimIndent()))
        assertTrue(cal.events.isEmpty())
        assertEquals("bad DTSTART", cal.skipped.single().reason)
    }

    private fun stored(
        uid: String = "a@scheduler.oni3xe",
        title: String = "Standup",
        sequence: Int = 1,
        stamp: Long = 1_000,
        source: String? = "Scheduler",
        handEdited: Boolean = false,
        deleted: Boolean = false,
    ) = Event(
        id = 7, uid = uid, title = title, startUtc = 0, endUtc = 3_600_000, timeZone = "UTC",
        sequence = sequence, lastModified = stamp, importSource = source, handEdited = handEdited, deleted = deleted,
    )

    private fun incoming(
        uid: String = "a@scheduler.oni3xe",
        title: String = "Standup",
        sequence: Int = 2,
        stamp: Long? = 2_000,
        cancelled: Boolean = false,
    ) = IcsParser.Event(
        uid = uid, summary = title, location = "", description = "",
        startUtc = 0, endUtc = 3_600_000, timeZone = "UTC", allDay = false, rrule = null,
        sequence = sequence, revisionUtc = stamp, cancelled = cancelled,
    )

    private fun one(existing: Event?, ev: IcsParser.Event, method: String? = "PUBLISH", name: String? = "Scheduler"): IcsImport.Change {
        val plan = IcsImport.plan(IcsParser.Calendar(method, name, listOf(ev), emptyList()), listOfNotNull(existing))
        return plan.changes.single()
    }

    @Test fun newEventInsertsWithSource() {
        val change = one(null, incoming(sequence = 0, stamp = 100, title = "Created"))
        assertEquals(IcsImport.Action.INSERT, change.action)
        assertEquals("Scheduler", change.row!!.importSource)
        assertEquals("Created", change.row.title)
        assertEquals(EventSource.LOCAL, change.row.source)
        assertFalse(change.row.handEdited)
        assertEquals(0, change.row.sequence)
        assertEquals("a@scheduler.oni3xe", change.row.uid)
    }

    @Test fun higherSequenceUpdates() {
        val change = one(stored(title = "Old", sequence = 1), incoming(title = "New", sequence = 2))
        assertEquals(IcsImport.Action.UPDATE, change.action)
        assertEquals("New", change.row!!.title)
        assertEquals(7L, change.row.id)
        assertEquals(2, change.row.sequence)
        assertFalse(change.row.handEdited)
        val linked = stored().copy(source = EventSource.SYSTEM, systemCalendarId = 3, systemEventId = 9)
        val synced = one(linked, incoming(title = "New", sequence = 4))
        assertTrue(synced.row!!.dirty)
        assertEquals(9L, synced.row.systemEventId)
        assertEquals(3L, synced.row.systemCalendarId)
    }

    @Test fun equalSequenceNewerStampUpdatesOlderStampSkips() {
        val newer = one(stored(sequence = 2, stamp = 1_000), incoming(title = "Later", sequence = 2, stamp = 1_500))
        assertEquals(IcsImport.Action.UPDATE, newer.action)
        assertEquals("Later", newer.row!!.title)
        val older = one(stored(sequence = 2, stamp = 2_000), incoming(title = "Stale", sequence = 2, stamp = 1_500))
        assertEquals(IcsImport.Action.SKIP, older.action)
        assertEquals("same or older version", older.reason)
        val same = one(stored(sequence = 2, stamp = 1_500), incoming(title = "Same", sequence = 2, stamp = 1_500))
        assertEquals("same or older version", same.reason)
    }

    @Test fun lowerSequenceSkipped() {
        val change = one(stored(sequence = 3), incoming(sequence = 1, title = "Old"))
        assertEquals(IcsImport.Action.SKIP, change.action)
        assertEquals("older sequence", change.reason)
        assertNull(change.row)
    }

    @Test fun cancelByMethodAndStatus() {
        val byStatus = one(stored(), incoming(cancelled = true, sequence = 2))
        assertEquals(IcsImport.Action.CANCEL, byStatus.action)
        val byMethod = one(stored(), incoming(sequence = 2), method = "CANCEL")
        assertEquals(IcsImport.Action.CANCEL, byMethod.action)
        val unknown = one(null, incoming(uid = "missing@scheduler.oni3xe", cancelled = true))
        assertEquals(IcsImport.Action.SKIP, unknown.action)
        assertEquals("unknown uid", unknown.reason)
        val already = one(stored(deleted = true), incoming(cancelled = true, sequence = 4))
        assertEquals("already cancelled", already.reason)
    }

    @Test fun handMadeEventUntouchedOnUidCollision() {
        val handmade = stored(source = null, title = "Mine")
        val change = one(handmade, incoming(title = "Overwrite", sequence = 9))
        assertEquals(IcsImport.Action.SKIP, change.action)
        assertEquals("not from this source", change.reason)
        assertNull(change.row)
        val cancel = one(handmade, incoming(cancelled = true, sequence = 9))
        assertEquals("not from this source", cancel.reason)
    }

    @Test fun otherImportSourceSkipped() {
        val change = one(stored(source = "Personal"), incoming(title = "Nope", sequence = 5))
        assertEquals("not from this source", change.reason)
    }

    @Test fun localEditKeepsContentAndFlagsReview() {
        val edited = stored(title = "My title", sequence = 1, handEdited = true)
        val change = one(edited, incoming(title = "Scheduler title", sequence = 4, stamp = 9_000))
        assertEquals(IcsImport.Action.SKIP, change.action)
        assertEquals("local edit kept", change.reason)
        assertTrue(change.flagReview)
        assertNull(change.row)
        val cancel = one(edited, incoming(cancelled = true, sequence = 4))
        assertTrue(cancel.flagReview)
        assertEquals(IcsImport.Action.CANCEL, one(stored(handEdited = false), incoming(cancelled = true, sequence = 4)).action)
    }

    @Test fun staleCancelDoesNotOverrideHigherSequence() {
        val change = one(stored(sequence = 5), incoming(cancelled = true, sequence = 1))
        assertEquals("older sequence", change.reason)
        assertFalse(change.flagReview)
    }

    @Test fun badRruleIsSkippedNotInserted() {
        val ev = incoming().copy(rrule = "WEEKLY", sequence = 0)
        val change = one(null, ev)
        assertEquals(IcsImport.Action.SKIP, change.action)
        assertTrue(change.reason!!.contains("RRULE"))
    }

    @Test fun countsMatchThePlan() {
        val cal = IcsParser.Calendar(
            "PUBLISH", "Scheduler",
            listOf(
                incoming(uid = "new@scheduler.oni3xe", sequence = 0, title = "New"),
                incoming(uid = "upd@scheduler.oni3xe", sequence = 3, title = "Upd"),
                incoming(uid = "gone@scheduler.oni3xe", sequence = 2, cancelled = true),
                incoming(uid = "mine@scheduler.oni3xe", sequence = 9, title = "Nope"),
            ),
            listOf(IcsParser.Skip("bad", "Bad", "bad DTSTART")),
        )
        val existing = listOf(
            stored(uid = "upd@scheduler.oni3xe", sequence = 1, title = "Old"),
            stored(uid = "gone@scheduler.oni3xe", sequence = 1),
            stored(uid = "mine@scheduler.oni3xe", source = null, title = "Mine"),
        )
        val plan = IcsImport.plan(cal, existing)
        assertEquals(1, plan.created)
        assertEquals(1, plan.updated)
        assertEquals(1, plan.cancelled)
        assertEquals(2, plan.skipped) // parse skip + ownership skip
        assertEquals("Scheduler", plan.source)
        val upd = plan.changes.first { it.action == IcsImport.Action.UPDATE }
        val del = plan.changes.first { it.action == IcsImport.Action.CANCEL }
        assertEquals("Old", upd.title)
        assertEquals("Upd", upd.nextTitle)
        assertEquals("1970-01-01 00:00", upd.whenText)
        assertEquals("Standup", del.title)
        assertEquals("1970-01-01 00:00", del.whenText)
    }

    @Test fun windowsTzidMapsToIana() {
        val e = ok(vevent("win@scheduler.oni3xe", """
            DTSTART;TZID=Eastern Standard Time:20261120T100000
            DTEND;TZID=Eastern Standard Time:20261120T110000
            SUMMARY:East
        """.trimIndent())).events.single()
        val zone = ZoneId.of("America/New_York")
        assertEquals(ZonedDateTime.of(2026, 11, 20, 10, 0, 0, 0, zone).toInstant().toEpochMilli(), e.startUtc)
        assertEquals("America/New_York", e.timeZone)
    }

    @Test fun dismissCancelsParse() {
        try {
            IcsParser.parse("BEGIN:VCALENDAR\nBEGIN:VEVENT\nEND:VEVENT\nEND:VCALENDAR\n", utc, cancelled = { true })
            fail("parse should have stopped")
        } catch (e: CancellationException) {
            assertTrue(e.message!!.contains("dismissed"))
        }
    }

    /** A 1 MB file folded on every character used to take ~8 s. Unfolding must stay linear. */
    @Test fun worstCaseFoldedMegabyteParsesQuickly() {
        val sb = StringBuilder(1_000_000)
        sb.append("BEGIN:VCALENDAR\nX-WR-CALNAME:Scheduler\nBEGIN:VEVENT\n")
        sb.append("UID:fold@scheduler.oni3xe\nDTSTART:20261120T150000Z\nSUMMARY:")
        while (sb.length < 900_000) sb.append("\n x")
        sb.append("\nEND:VEVENT\nEND:VCALENDAR\n")
        val text = sb.toString()
        assertTrue(text.toByteArray(Charsets.UTF_8).size < IcsParser.MAX_BYTES)
        val started = System.nanoTime()
        val event = ok(text).events.single()
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("folded 1 MB took ${ms}ms", ms < 2_000)
        assertTrue(event.summary.startsWith("x"))
        assertTrue(event.summary.length > 100_000)
    }

    @Test fun noopSaveDoesNotSetOrClearHandEdited() {
        val imported = stored(handEdited = false)
        assertFalse(IcsImport.handEditedAfterSave(imported, imported.copy(title = imported.title), null))
        val edited = imported.copy(handEdited = true, title = "Mine")
        assertTrue(IcsImport.handEditedAfterSave(edited, edited, null))
        val changed = imported.copy(title = "Renamed")
        assertTrue(IcsImport.handEditedAfterSave(imported, changed, null))
        val handmade = stored(source = null)
        assertFalse(IcsImport.handEditedAfterSave(handmade, handmade.copy(title = "x"), null))
    }
}
