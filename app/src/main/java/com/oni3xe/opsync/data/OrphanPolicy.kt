package com.oni3xe.opsync.data

/**
 * Dirty rows linked to a phone calendar that can never accept the write.
 *
 * Sync being off is temporary: those rows stay dirty and are written when the calendar is opted
 * in again. A calendar that is gone (account removed) or present but not writable cannot take the
 * edit. Live edits are kept as local-only events flagged [Event.needsReview]. A tombstone whose
 * calendar is gone has nowhere to propagate, so the row is dropped. A tombstone on a read-only
 * calendar stays put: OpSync does not delete from a calendar it cannot write.
 */
object OrphanPolicy {
    enum class Decision { KEEP, DROP, DETACH }

    fun decide(e: Event, calendarPresent: Boolean, calendarWritable: Boolean): Decision {
        if (!e.dirty || e.systemCalendarId == null) return Decision.KEEP
        if (calendarPresent && calendarWritable) return Decision.KEEP
        if (e.deleted) return if (calendarPresent) Decision.KEEP else Decision.DROP
        return Decision.DETACH
    }

    /** Local-only copy of [e] with the edit kept and nothing left to sync. */
    fun detach(e: Event): Event = e.copy(
        source = EventSource.LOCAL,
        systemCalendarId = null,
        systemEventId = null,
        dirty = false,
        restored = false,
        needsReview = true,
    )
}
