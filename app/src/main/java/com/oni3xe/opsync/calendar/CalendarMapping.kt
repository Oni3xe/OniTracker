package com.oni3xe.opsync.calendar

import android.provider.CalendarContract.Events
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import com.oni3xe.opsync.data.Importance

/** One row from CalendarContract.Events, read out of a Cursor. */
data class SystemEventRow(
    val id: Long,
    val calendarId: Long,
    val title: String?,
    val location: String?,
    val description: String?,
    val dtStart: Long,
    val dtEnd: Long?,
    val duration: String?,
    val timeZone: String?,
    val allDay: Boolean,
    val rrule: String?,
    val uid2445: String?,
)

/**
 * Pure Event <-> CalendarContract mapping. No Android runtime calls, so it is unit-tested on the JVM.
 *
 * CalendarContract rules applied:
 * - CALENDAR_ID, DTSTART and EVENT_TIMEZONE are always set. UID_2445 only on insert.
 * - Non-recurring: DTEND set, DURATION and RRULE cleared.
 * - Recurring: RRULE and DURATION set, DTEND cleared.
 * - All-day: ALL_DAY=1, EVENT_TIMEZONE=UTC, DTSTART/DTEND at UTC midnight, DURATION in days.
 */
object CalendarMapping {
    private const val DAY_MS = 86_400_000L
    private const val HOUR_MS = 3_600_000L

    /**
     * [forInsert] = true also writes UID_2445. Updates never touch it, so events OpSync did not
     * create keep their own UID in the provider.
     */
    fun toValues(e: Event, calendarId: Long, forInsert: Boolean): Map<String, Any?> {
        val recurring = !e.rrule.isNullOrBlank()
        val start = if (e.allDay) floorDay(e.startUtc) else e.startUtc
        val end = if (e.allDay) maxOf(floorDay(e.endUtc), start + DAY_MS) else e.endUtc
        val values = linkedMapOf<String, Any?>(
            Events.CALENDAR_ID to calendarId,
            Events.TITLE to e.title,
            Events.EVENT_LOCATION to e.location,
            Events.DESCRIPTION to e.notes,
            Events.DTSTART to start,
            Events.EVENT_TIMEZONE to (if (e.allDay) "UTC" else e.timeZone),
            Events.ALL_DAY to (if (e.allDay) 1 else 0),
            Events.RRULE to (if (recurring) e.rrule else null),
            Events.DTEND to (if (recurring) null else end),
            Events.DURATION to (if (recurring) formatDuration(end - start, e.allDay) else null),
        )
        if (forInsert) values[Events.UID_2445] = e.uid
        return values
    }

    /** Maps a provider row to an Event, keeping local identity and sequence from [existing]. */
    fun fromRow(row: SystemEventRow, existing: Event?, now: Long = System.currentTimeMillis()): Event {
        val start = if (row.allDay) floorDay(row.dtStart) else row.dtStart
        val fallback = if (row.allDay) DAY_MS else HOUR_MS
        val rawEnd = row.dtEnd ?: row.duration?.let { parseDuration(it) }?.let { start + it } ?: (start + fallback)
        val end = if (row.allDay) maxOf(floorDay(rawEnd), start + DAY_MS) else maxOf(rawEnd, start + 1)
        val zone = when {
            row.allDay -> "UTC"
            row.timeZone != null && com.oni3xe.opsync.data.EventValidation.isValidZone(row.timeZone) -> row.timeZone
            else -> "UTC"
        }
        return Event(
            id = existing?.id ?: 0,
            uid = existing?.uid ?: row.uid2445?.takeIf { it.isNotBlank() } ?: fallbackUid(row.id),
            title = row.title.orEmpty().ifBlank { "(no title)" },
            location = row.location.orEmpty(),
            notes = row.description.orEmpty(),
            startUtc = start,
            endUtc = end,
            timeZone = zone,
            allDay = row.allDay,
            rrule = row.rrule?.takeIf { it.isNotBlank() },
            source = EventSource.SYSTEM,
            systemCalendarId = row.calendarId,
            systemEventId = row.id,
            remoteCalendarUrl = existing?.remoteCalendarUrl,
            remoteHref = existing?.remoteHref,
            etag = existing?.etag,
            sequence = existing?.sequence ?: 0,
            lastModified = now,
            dirty = false,
            deleted = false,
            restored = existing?.restored ?: false,
            originCalendar = existing?.originCalendar,
            needsReview = existing?.needsReview ?: false,
            importSource = existing?.importSource,
            handEdited = existing?.handEdited ?: false,
            importance = existing?.importance ?: Importance.NORMAL,
            countdown = existing?.countdown ?: false,
        )
    }

    /** Placeholder UID for provider rows without UID_2445. Random suffix: never collides, even across devices. */
    fun fallbackUid(systemEventId: Long) = "$FALLBACK_PREFIX$systemEventId-${java.util.UUID.randomUUID()}@opsync"

    fun isFallbackUid(uid: String) = uid.startsWith(FALLBACK_PREFIX)

    private const val FALLBACK_PREFIX = "android-event-"

    /** True when the user-visible fields differ, so a reconcile only writes real changes. */
    fun sameContent(a: Event, b: Event) =
        a.title == b.title && a.location == b.location && a.notes == b.notes &&
            a.startUtc == b.startUtc && a.endUtc == b.endUtc && a.timeZone == b.timeZone &&
            a.allDay == b.allDay && a.rrule == b.rrule && a.systemCalendarId == b.systemCalendarId

    /** RFC 5545 duration for CalendarContract.Events.DURATION. */
    fun formatDuration(ms: Long, allDay: Boolean): String =
        if (allDay) "P${maxOf(1, ms / DAY_MS)}D" else "P${maxOf(1, ms / 1000)}S"

    private val DURATION = Regex("""^([+-])?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""")

    private val NO_T_SECONDS = Regex("""^([+-]?)P(\d+)S$""")

    /** Parses an RFC 5545 duration (e.g. P1D, PT1H30M, P3600S, P2W) to millis, or null. */
    fun parseDuration(s: String): Long? {
        val norm = s.trim().uppercase()
        // CalendarContract writers often emit "P3600S" (no T); accept it.
        val fixed = NO_T_SECONDS.matchEntire(norm)?.let { "${it.groupValues[1]}PT${it.groupValues[2]}S" } ?: norm
        val m = DURATION.matchEntire(fixed) ?: return null
        val g = m.groupValues
        if (g.drop(2).all { it.isEmpty() }) return null
        fun n(i: Int) = g[i].toLongOrNull() ?: 0L
        val total = n(2) * 7 * DAY_MS + n(3) * DAY_MS + n(4) * HOUR_MS + n(5) * 60_000L + n(6) * 1000L
        return if (g[1] == "-") -total else total
    }

    private fun floorDay(ms: Long) = Math.floorDiv(ms, DAY_MS) * DAY_MS
}
