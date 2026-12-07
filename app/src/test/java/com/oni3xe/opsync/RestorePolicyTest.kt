package com.oni3xe.opsync

import com.oni3xe.opsync.calendar.CalendarMapping
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import com.oni3xe.opsync.data.RestorePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePolicyTest {
    private val work = RestorePolicy.calendarKey("me@example.com", "Work")
    private val synced = Event(
        id = 5, uid = "u-1@opsync", title = "Dentist", location = "Clinic", startUtc = 0, endUtc = 3_600_000,
        timeZone = "UTC", rrule = "FREQ=WEEKLY", source = EventSource.SYSTEM, systemCalendarId = 3,
        systemEventId = 42, etag = "\"e\"", sequence = 2,
    )

    /** A phone event on the new device, as CalendarMapping.fromRow builds it. */
    private fun phone(from: Event, calId: Long = 9, eventId: Long = 777) = from.copy(
        id = 0, uid = "phone-uid", source = EventSource.SYSTEM, systemCalendarId = calId, systemEventId = eventId,
        restored = false, originCalendar = null, dirty = false,
    )

    @Test fun detachMarksRestoredKeepsOriginAndDirty() {
        val d = RestorePolicy.detach(synced.copy(dirty = true), work)!!
        assertEquals(EventSource.LOCAL, d.source)
        assertNull(d.systemCalendarId); assertNull(d.systemEventId)
        assertTrue(d.restored)
        assertEquals(work, d.originCalendar)
        assertTrue(d.dirty) // L2: unsynced edits are not lost
        assertEquals(synced.uid, d.uid)
    }

    @Test fun detachGivesPlaceholderUidsFreshUniqueUids() {
        val placeholder = synced.copy(uid = CalendarMapping.fallbackUid(42))
        val a = RestorePolicy.detach(placeholder, work)!!.uid
        val b = RestorePolicy.detach(placeholder, work)!!.uid
        assertNotEquals(placeholder.uid, a)
        assertNotEquals(a, b)
    }

    @Test fun localOnlyEventUnchanged() {
        val local = Event(title = "x", startUtc = 0, endUtc = 1, timeZone = "UTC", dirty = true)
        assertEquals(local, RestorePolicy.detach(local, null))
    }

    @Test fun pureLocalTombstoneDropped() {
        val local = Event(title = "x", startUtc = 0, endUtc = 1, timeZone = "UTC", deleted = true)
        assertNull(RestorePolicy.detach(local, null))
        assertNull(RestorePolicy.markDeleted(local, null))
    }

    /** #12: a delete of a restored/phone row survives detach, with origin and UID. */
    @Test fun deleteMarkerKeptThroughDetach() {
        val marker = RestorePolicy.detach(synced.copy(deleted = true), work)!!
        assertTrue(marker.deleted)
        assertTrue(marker.restored)
        assertTrue(marker.dirty)
        assertEquals(EventSource.LOCAL, marker.source)
        assertNull(marker.systemCalendarId)
        assertNull(marker.systemEventId)
        assertEquals(work, marker.originCalendar)
        assertEquals(synced.uid, marker.uid)
    }

    @Test fun deleteWhileRestoredKeepsMarker() {
        val restored = RestorePolicy.detach(synced, work)!!
        val marker = RestorePolicy.markDeleted(restored, work)!!
        assertEquals(synced.uid, marker.uid)
        assertEquals(work, marker.originCalendar)
        assertTrue(marker.deleted)
        assertNull(marker.systemEventId)
    }

    @Test fun matchingDeletePrefersUidThenContentAndStaysOnCalendar() {
        val marker = RestorePolicy.detach(synced.copy(deleted = true), work)!!
        val phone = phone(synced)
        assertEquals(marker, RestorePolicy.matchingDelete(synced.uid, phone, listOf(marker), work))
        val home = RestorePolicy.calendarKey("me@example.com", "Home")
        assertNull(RestorePolicy.matchingDelete(synced.uid, phone, listOf(marker), home))
        val byContent = marker.copy(uid = "other-uid")
        assertEquals(byContent, RestorePolicy.matchingDelete(null, phone, listOf(byContent), work))
        assertNull(RestorePolicy.matchingDelete(synced.uid, phone.copy(title = "Other"), listOf(byContent), work))
        // Placeholder UIDs are not an identity.
        val placeholder = marker.copy(uid = CalendarMapping.fallbackUid(1))
        assertNull(RestorePolicy.matchingDelete(placeholder.uid, phone.copy(title = "Other"), listOf(placeholder), work))
    }

    /** What CalendarMapping.fromRow(row, local) yields: phone content, local id and UID. */
    private fun phoneFor(local: Event, content: Event = synced) = phone(content).copy(id = local.id, uid = local.uid)

    @Test fun contentMatchRelinksToPhoneEvent() {
        val restored = RestorePolicy.detach(synced, work)!!
        val match = RestorePolicy.findMatch(phone(synced), listOf(restored), work)
        assertEquals(restored, match)
        val linked = RestorePolicy.relink(match!!, phoneFor(match))
        assertEquals(5L, linked.id)
        assertEquals(EventSource.SYSTEM, linked.source)
        assertEquals(9L, linked.systemCalendarId); assertEquals(777L, linked.systemEventId)
        assertFalse(linked.restored); assertNull(linked.originCalendar)
        assertFalse(linked.dirty)
    }

    @Test fun noMatchAcrossCalendarsOrDifferentContent() {
        val restored = RestorePolicy.detach(synced, work)!!
        val other = RestorePolicy.calendarKey("me@example.com", "Home")
        assertNull(RestorePolicy.findMatch(phone(synced), listOf(restored), other))
        assertNull(RestorePolicy.findMatch(phone(synced.copy(startUtc = 60_000)), listOf(restored), work))
        // Never-synced local events are not candidates.
        val local = Event(title = "Dentist", startUtc = 0, endUtc = 3_600_000, timeZone = "UTC")
        assertNull(RestorePolicy.findMatch(phone(synced), listOf(local), work))
    }

    // N1
    @Test fun cleanCopyTakesPhoneContentKeepsLocalIdAndUid() {
        val restored = RestorePolicy.detach(synced.copy(location = "Old clinic"), work)!!
        val linked = RestorePolicy.relink(restored, phoneFor(restored, synced.copy(location = "New clinic")))
        assertEquals("New clinic", linked.location)
        assertEquals(restored.id, linked.id)
        assertEquals(restored.uid, linked.uid)
        assertFalse(linked.dirty) // nothing written back
    }

    @Test fun dirtyCopyKeepsLocalAndWritesBack() {
        val restored = RestorePolicy.detach(synced.copy(location = "My edit", dirty = true), work)!!
        val linked = RestorePolicy.relink(restored, phoneFor(restored, synced.copy(location = "Phone")))
        assertEquals("My edit", linked.location)
        assertEquals(777L, linked.systemEventId)
        assertTrue(linked.dirty)
    }

    // L1
    @Test fun uidMatchInDifferentCalendarDoesNotRelink() {
        val restored = RestorePolicy.detach(synced, work)!!
        val home = RestorePolicy.calendarKey("me@example.com", "Home")
        assertFalse(RestorePolicy.uidRelinkAllowed(restored, home))
        assertFalse(RestorePolicy.uidRelinkAllowed(restored, null))
        assertTrue(RestorePolicy.uidRelinkAllowed(restored, work))
        // Not restored (e.g. a local-only event that happens to share the UID): never relinked by UID.
        assertFalse(RestorePolicy.uidRelinkAllowed(restored.copy(restored = false), work))
    }

    // L2
    @Test fun unmatchedDirtyNeedsReviewLocalOnlyNotPushedCleanDropped() {
        assertNull(RestorePolicy.unmatched(RestorePolicy.detach(synced, work)!!))
        val kept = RestorePolicy.unmatched(RestorePolicy.detach(synced.copy(dirty = true), work)!!)!!
        assertTrue(kept.needsReview)
        assertEquals(EventSource.LOCAL, kept.source)
        // No system calendar => pushDirty never writes it to the phone.
        assertNull(kept.systemCalendarId); assertNull(kept.systemEventId)
        assertFalse(kept.restored)
    }

    @Test fun editingRestoredCopyBeforeOptInSurvivesRelink() {
        val restored = RestorePolicy.detach(synced, work)!!
        assertFalse(restored.dirty)
        val edited = restored.copy(location = "Edited before opt-in")
        val saved = edited.copy(dirty = RestorePolicy.dirtyOnSave(restored, edited))
        assertTrue(saved.dirty)
        // On opt-in the edit is kept and written back, not replaced by the phone content.
        val linked = RestorePolicy.relink(saved, phoneFor(saved, synced))
        assertEquals("Edited before opt-in", linked.location)
        assertTrue(linked.dirty)
        // Ordinary local events are not marked dirty by a save.
        val local = Event(title = "x", startUtc = 0, endUtc = 1, timeZone = "UTC")
        assertFalse(RestorePolicy.dirtyOnSave(local, local.copy(title = "y")))
        assertFalse(RestorePolicy.dirtyOnSave(null, local))
    }

    /** #13: saving a needs-review local-only row must not leave dirty set. */
    @Test fun localOnlySaveClearsDirtyEvenWhenItWasSet() {
        val review = Event(
            title = "x", startUtc = 0, endUtc = 1, timeZone = "UTC", needsReview = true, dirty = true,
        )
        assertFalse(RestorePolicy.dirtyOnSave(review, review.copy(title = "fixed")))
        val restored = review.copy(restored = true, systemCalendarId = null, dirty = false)
        assertTrue(RestorePolicy.dirtyOnSave(restored, restored.copy(title = "edited")))
        val system = review.copy(source = EventSource.SYSTEM, systemCalendarId = 3, needsReview = false, dirty = false)
        assertTrue(RestorePolicy.dirtyOnSave(system, system.copy(title = "y")))
    }
}
