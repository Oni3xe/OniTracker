package com.oni3xe.opsync.data

import com.oni3xe.opsync.calendar.CalendarMapping

/**
 * Pure rules for data restored from another device (backup or device transfer).
 *
 * Conflict rule on relink: **the phone wins for clean copies**; only copies with unsynced edits from
 * the old device (`dirty`) keep their local content and are written back. Unmatched dirty copies are
 * never pushed; they stay local-only and are flagged `needsReview`.
 */
object RestorePolicy {
    /** Stable cross-device key for a phone calendar (ids differ between devices). */
    fun calendarKey(account: String, name: String) = "$account\u001F$name"

    /**
     * Detaches an event from the old device's system calendar.
     * Pure local-only events are unchanged. Phone-origin copies become local, `restored`, keep their
     * origin calendar key and `dirty` flag, and placeholder UIDs are replaced with fresh unique ones.
     * A delete of a phone-origin row is kept as a marker (origin calendar + UID) so opt-in can delete
     * the matched phone event. A pure local tombstone is dropped (null).
     */
    fun detach(e: Event, originKey: String?): Event? {
        if (e.deleted) return markDeleted(e, originKey)
        val fromPhone = e.source == EventSource.SYSTEM || e.systemCalendarId != null || e.systemEventId != null
        if (!fromPhone) return e
        return e.copy(
            uid = if (CalendarMapping.isFallbackUid(e.uid)) CalendarMapping.fallbackUid(e.systemEventId ?: 0) else e.uid,
            source = EventSource.LOCAL,
            systemCalendarId = null,
            systemEventId = null,
            restored = true,
            originCalendar = originKey,
        )
    }

    /**
     * Delete marker for a phone-origin or restored row. Keeps the UID and origin calendar, clears
     * system ids (they belong to another device), and stays `deleted` so the list hides it.
     * Null for an event that was never on a phone calendar: there is nothing to suppress later.
     */
    fun markDeleted(e: Event, originKey: String?): Event? {
        val fromPhone = e.restored || e.originCalendar != null || originKey != null ||
            e.source == EventSource.SYSTEM || e.systemCalendarId != null || e.systemEventId != null
        if (!fromPhone) return null
        return e.copy(
            uid = if (CalendarMapping.isFallbackUid(e.uid)) CalendarMapping.fallbackUid(e.systemEventId ?: e.id) else e.uid,
            source = EventSource.LOCAL,
            systemCalendarId = null,
            systemEventId = null,
            restored = true,
            originCalendar = e.originCalendar ?: originKey,
            deleted = true,
            dirty = true,
        )
    }

    /**
     * A delete marker from this same phone calendar that names [phone], by UID_2445 first, then by
     * content (title + start/end + all-day). Placeholder UIDs are not matched: they are not stable.
     */
    fun matchingDelete(uid2445: String?, phone: Event, markers: List<Event>, phoneCalendarKey: String?): Event? {
        if (phoneCalendarKey == null) return null
        val pool = markers.filter { it.deleted && it.restored && it.originCalendar == phoneCalendarKey }
        val byUid = uid2445?.takeIf { it.isNotBlank() && !CalendarMapping.isFallbackUid(it) }
            ?.let { uid -> pool.firstOrNull { it.uid == uid } }
        return byUid ?: pool.firstOrNull { sameEvent(it, phone) }
    }

    /** Content identity used to recognise a restored copy: title + start/end + all-day. */
    fun sameEvent(a: Event, b: Event) =
        a.title == b.title && a.startUtc == b.startUtc && a.endUtc == b.endUtc && a.allDay == b.allDay

    /** A restored copy from the same phone calendar with the same content, if any. */
    fun findMatch(phone: Event, candidates: List<Event>, phoneCalendarKey: String?): Event? =
        candidates.firstOrNull { it.restored && it.originCalendar == phoneCalendarKey && sameEvent(it, phone) }

    /**
     * Dirty flag for a saved edit. Editing a restored copy (before its calendar is opted in) marks it
     * dirty, so on relink the local edit is kept and written back instead of being replaced by the phone.
     * A local-only event has nothing to sync, so a save clears `dirty` even if a previous path left it
     * set (a `needsReview` row otherwise stays "unsynced" forever).
     */
    fun dirtyOnSave(old: Event?, edited: Event): Boolean {
        if (old?.restored == true) return true
        val calendarId = old?.systemCalendarId ?: edited.systemCalendarId
        return calendarId != null
    }

    /** A UID match may only relink a restored copy that came from this same phone calendar. */
    fun uidRelinkAllowed(candidate: Event, phoneCalendarKey: String?) =
        candidate.restored && !candidate.deleted && candidate.systemEventId == null &&
            phoneCalendarKey != null && candidate.originCalendar == phoneCalendarKey

    /**
     * Links a restored copy to its phone event. [phone] is `CalendarMapping.fromRow(row, local)`, so it
     * already carries the local id and UID.
     * - Clean copy: the phone wins (its content), nothing is written back.
     * - Dirty copy (unsynced edits from the old device): the local content is kept and written back.
     */
    fun relink(local: Event, phone: Event): Event {
        if (!local.dirty) return phone.copy(id = local.id, uid = local.uid, restored = false, originCalendar = null, dirty = false)
        return local.copy(
            source = EventSource.SYSTEM,
            systemCalendarId = phone.systemCalendarId,
            systemEventId = phone.systemEventId,
            restored = false,
            originCalendar = null,
            dirty = true,
        )
    }

    /**
     * A restored copy whose origin calendar was reconciled but had no phone match. The phone is the
     * source of truth, so a clean copy is dropped (null). A dirty copy is kept local-only and flagged
     * `needsReview`; it is never pushed (no system calendar), so the user decides.
     */
    fun unmatched(e: Event): Event? =
        if (!e.dirty) null
        else e.copy(source = EventSource.LOCAL, systemCalendarId = null, systemEventId = null, restored = false, needsReview = true)
}
