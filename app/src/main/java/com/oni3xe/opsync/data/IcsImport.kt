package com.oni3xe.opsync.data

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Turns a parsed calendar into the rows an import would write.
 * Ownership is the import source (X-WR-CALNAME). A hand-made event has a null source and is
 * never updated or cancelled, even when the UID matches.
 *
 * A same-source row is updated only when SEQUENCE is higher, or equal and DTSTAMP/LAST-MODIFIED
 * is strictly newer. A hand edit wins: the local row is kept and flagged needsReview.
 */
object IcsImport {
    const val MAX_UID = 512
    const val MAX_TEXT = 2_000
    const val MAX_NOTES = 8_000
    const val MAX_RRULE = 512
    const val MAX_SOURCE = 200

    enum class Action { INSERT, UPDATE, CANCEL, SKIP }

    data class Change(
        val action: Action,
        val uid: String,
        val title: String,
        val reason: String? = null,
        val flagReview: Boolean = false,
        val row: Event? = null,
        /** Start of the existing event an update or cancel would touch. */
        val whenText: String? = null,
        /** Incoming title when an update renames the event. */
        val nextTitle: String? = null,
    )

    data class Plan(
        val source: String,
        val method: String?,
        val changes: List<Change>,
    ) {
        val created get() = changes.count { it.action == Action.INSERT }
        val updated get() = changes.count { it.action == Action.UPDATE }
        val cancelled get() = changes.count { it.action == Action.CANCEL }
        val skipped get() = changes.count { it.action == Action.SKIP }
        /** True when confirm would write a row (including a [REVIEW] flag). */
        val writes get() = changes.any { it.action != Action.SKIP || it.flagReview }
    }

    fun plan(calendar: IcsParser.Calendar, existing: List<Event>): Plan {
        val source = (calendar.name ?: "").trim().take(MAX_SOURCE)
        val fileCancel = calendar.method == "CANCEL"
        val byUid = existing.associateBy { it.uid }
        val decisions = linkedMapOf<String, Change>()
        for (ev in calendar.events) decisions[ev.uid] = decide(ev, byUid[ev.uid], source, fileCancel)
        val skips = calendar.skipped.map { Change(Action.SKIP, it.uid, it.title, it.reason) }
        return Plan(source, calendar.method, skips + decisions.values)
    }

    fun decide(ev: IcsParser.Event, existing: Event?, source: String, fileCancel: Boolean): Change {
        val cancel = fileCancel || ev.cancelled
        val shown = ev.summary.ifBlank { existing?.title ?: "(no title)" }.take(MAX_TEXT)
        if (existing == null) {
            if (cancel) return skip(ev.uid, shown, "unknown uid")
            val row = draft(ev, source, null) ?: return skip(ev.uid, shown, "invalid event")
            val errors = EventValidation.validate(row)
            if (errors.isNotEmpty()) return skip(ev.uid, shown, errors.first())
            return Change(Action.INSERT, ev.uid, row.title, row = row)
        }
        if (existing.importSource == null || existing.importSource != source) {
            return skip(ev.uid, existing.title, "not from this source")
        }
        if (cancel) {
            if (existing.deleted) return skip(ev.uid, existing.title, "already cancelled")
            if (ev.sequence < existing.sequence) return skip(ev.uid, existing.title, "older sequence")
            if (existing.handEdited) return skip(ev.uid, existing.title, "local edit kept", flagReview = true)
            return Change(Action.CANCEL, ev.uid, existing.title, whenText = whenText(existing))
        }
        if (!isNewer(ev, existing)) {
            val why = if (ev.sequence < existing.sequence) "older sequence" else "same or older version"
            return skip(ev.uid, existing.title, why)
        }
        val row = draft(ev, source, existing) ?: return skip(ev.uid, shown, "invalid event")
        val errors = EventValidation.validate(row)
        if (errors.isNotEmpty()) return skip(ev.uid, shown, errors.first())
        if (existing.handEdited && visibleDiffers(existing, row)) {
            return skip(ev.uid, existing.title, "local edit kept", flagReview = true)
        }
        return Change(
            Action.UPDATE, ev.uid, existing.title, row = row, whenText = whenText(existing),
            nextTitle = row.title.takeIf { it != existing.title },
        )
    }

    /** Title and start the preview shows for an update or cancel. The source name is not proof of who sent the file. */
    fun whenText(e: Event): String {
        val zone = runCatching { ZoneId.of(if (e.allDay) "UTC" else e.timeZone) }.getOrDefault(ZoneOffset.UTC)
        val zdt = Instant.ofEpochMilli(e.startUtc).atZone(zone)
        return if (e.allDay) "${zdt.toLocalDate()} all day" else zdt.format(WHEN)
    }

    /**
     * A save that changes nothing leaves [Event.handEdited] as it was: it is not set, and it is not cleared.
     * A real edit of an imported event sets it so a later file cannot overwrite the edit.
     */
    fun handEditedAfterSave(old: Event?, edited: Event, targetCalendarId: Long?): Boolean {
        if (old == null) return false
        val calId = old.systemCalendarId ?: edited.systemCalendarId ?: targetCalendarId
        val unchanged = !visibleDiffers(old, edited) && calId == old.systemCalendarId
        if (unchanged) return old.handEdited
        return old.handEdited || old.importSource != null
    }

    private val WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun skip(uid: String, title: String, reason: String, flagReview: Boolean = false) =
        Change(Action.SKIP, uid, title, reason, flagReview)

    /** Higher SEQUENCE wins. Equal SEQUENCE needs a strictly newer DTSTAMP or LAST-MODIFIED. */
    fun isNewer(ev: IcsParser.Event, existing: Event): Boolean {
        if (ev.sequence > existing.sequence) return true
        if (ev.sequence < existing.sequence) return false
        val stamp = ev.revisionUtc ?: return false
        return stamp > existing.lastModified
    }

    fun visibleDiffers(a: Event, b: Event) =
        a.title != b.title || a.location != b.location || a.notes != b.notes ||
            a.startUtc != b.startUtc || a.endUtc != b.endUtc || a.timeZone != b.timeZone ||
            a.allDay != b.allDay || a.rrule != b.rrule

    private fun draft(ev: IcsParser.Event, source: String, base: Event?): Event? {
        val title = ev.summary.trim().ifBlank { "(no title)" }.take(MAX_TEXT)
        val row = Event(
            id = base?.id ?: 0,
            uid = ev.uid,
            title = title,
            location = ev.location.trim().take(MAX_TEXT),
            notes = ev.description.take(MAX_NOTES),
            startUtc = ev.startUtc,
            endUtc = ev.endUtc,
            timeZone = ev.timeZone,
            allDay = ev.allDay,
            rrule = ev.rrule?.trim()?.take(MAX_RRULE)?.ifBlank { null },
            source = base?.source ?: EventSource.LOCAL,
            systemCalendarId = base?.systemCalendarId,
            systemEventId = base?.systemEventId,
            remoteCalendarUrl = base?.remoteCalendarUrl,
            remoteHref = base?.remoteHref,
            etag = base?.etag,
            sequence = ev.sequence,
            lastModified = ev.revisionUtc ?: 0L,
            dirty = base?.systemCalendarId != null,
            deleted = false,
            restored = base?.restored ?: false,
            originCalendar = base?.originCalendar,
            needsReview = false,
            importSource = source,
            handEdited = false,
            importance = ev.importance ?: base?.importance ?: Importance.NORMAL,
            countdown = ev.countdown ?: base?.countdown ?: false,
        )
        return EventValidation.normalizeAllDay(row)
    }
}
