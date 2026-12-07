package com.oni3xe.opsync

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import com.oni3xe.opsync.data.OrphanPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrphanPolicyTest {
    private val dirty = Event(
        id = 4, uid = "u@opsync", title = "Draft", startUtc = 0, endUtc = 1, timeZone = "UTC",
        source = EventSource.SYSTEM, systemCalendarId = 9, systemEventId = 40, dirty = true, location = "Edited",
    )

    @Test fun writableCalendarKeepsTheDirtyRow() {
        assertEquals(OrphanPolicy.Decision.KEEP, OrphanPolicy.decide(dirty, calendarPresent = true, calendarWritable = true))
    }

    /** Sync off still reports the calendar as present and writable. The edit waits for opt-in. */
    @Test fun syncOffDoesNotOrphan() {
        assertEquals(OrphanPolicy.Decision.KEEP, OrphanPolicy.decide(dirty, calendarPresent = true, calendarWritable = true))
    }

    @Test fun goneCalendarDetachesLiveEdit() {
        assertEquals(OrphanPolicy.Decision.DETACH, OrphanPolicy.decide(dirty, calendarPresent = false, calendarWritable = false))
        val kept = OrphanPolicy.detach(dirty)
        assertEquals("Edited", kept.location)
        assertEquals(EventSource.LOCAL, kept.source)
        assertNull(kept.systemCalendarId)
        assertNull(kept.systemEventId)
        assertFalse(kept.dirty)
        assertTrue(kept.needsReview)
        assertEquals(dirty.uid, kept.uid)
    }

    @Test fun readOnlyCalendarDetachesLiveEdit() {
        assertEquals(OrphanPolicy.Decision.DETACH, OrphanPolicy.decide(dirty, calendarPresent = true, calendarWritable = false))
    }

    @Test fun goneTombstoneIsDroppedReadOnlyTombstoneStays() {
        val tomb = dirty.copy(deleted = true)
        assertEquals(OrphanPolicy.Decision.DROP, OrphanPolicy.decide(tomb, calendarPresent = false, calendarWritable = false))
        assertEquals(OrphanPolicy.Decision.KEEP, OrphanPolicy.decide(tomb, calendarPresent = true, calendarWritable = false))
    }

    @Test fun cleanOrLocalRowsAreLeftAlone() {
        assertEquals(OrphanPolicy.Decision.KEEP, OrphanPolicy.decide(dirty.copy(dirty = false), false, false))
        assertEquals(OrphanPolicy.Decision.KEEP, OrphanPolicy.decide(dirty.copy(systemCalendarId = null), false, false))
    }
}
