package com.oni3xe.opsync.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** Where an event lives. LOCAL never leaves the device; SYSTEM mirrors a CalendarContract row. */
enum class EventSource { LOCAL, SYSTEM }

/**
 * One calendar event, shaped like an iCalendar VEVENT so CalDAV sync can be added without a
 * schema rewrite.
 *
 * Times are UTC epoch millis. For timed events [timeZone] is the IANA zone the user picked.
 * For all-day events start and end sit on UTC midnight and end is exclusive (iCalendar DATE
 * semantics, and what CalendarContract requires).
 */
@Entity(
    tableName = "events",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["system_event_id"]),
        Index(value = ["dtstart_utc"]),
    ],
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** iCalendar UID. Stable across sync. */
    val uid: String = UUID.randomUUID().toString(),
    val title: String,
    val location: String = "",
    val notes: String = "",
    @ColumnInfo(name = "dtstart_utc") val startUtc: Long,
    @ColumnInfo(name = "dtend_utc") val endUtc: Long,
    /** IANA zone id, e.g. "America/Toronto". "UTC" for all-day events. */
    @ColumnInfo(name = "time_zone") val timeZone: String,
    @ColumnInfo(name = "all_day") val allDay: Boolean = false,
    /** RFC 5545 RRULE value, stored verbatim. Not expanded in the MVP. */
    val rrule: String? = null,

    // --- Sync bookkeeping (CalDAV-ready) ---
    val source: EventSource = EventSource.LOCAL,
    /** CalendarContract.Calendars._ID for SYSTEM events. */
    @ColumnInfo(name = "system_calendar_id") val systemCalendarId: Long? = null,
    /** CalendarContract.Events._ID for SYSTEM events. */
    @ColumnInfo(name = "system_event_id") val systemEventId: Long? = null,
    /** Future CalDAV collection and resource href. */
    @ColumnInfo(name = "remote_calendar_url") val remoteCalendarUrl: String? = null,
    @ColumnInfo(name = "remote_href") val remoteHref: String? = null,
    val etag: String? = null,
    /** iCalendar SEQUENCE, bumped on each local edit. */
    val sequence: Int = 0,
    @ColumnInfo(name = "last_modified") val lastModified: Long = System.currentTimeMillis(),
    /** Local change not yet written to the system calendar (or a future server). */
    val dirty: Boolean = false,
    /** Tombstone: deleted locally, delete not yet propagated. Hidden from the list. */
    val deleted: Boolean = false,
    /** Restored from another device and not yet relinked to this phone's calendar (see RestorePolicy). */
    @ColumnInfo(defaultValue = "0") val restored: Boolean = false,
    /** For restored rows: key (account + name) of the phone calendar the copy came from. */
    @ColumnInfo(name = "origin_calendar") val originCalendar: String? = null,
    /** Restored copy with unsynced edits that matched no phone event: local-only until the user reviews it. */
    @ColumnInfo(name = "needs_review", defaultValue = "0") val needsReview: Boolean = false,
    /**
     * X-WR-CALNAME of the .ics import that owns this event (for example `Scheduler`).
     * Null means the event was created in the app. An import may only change rows with the same source.
     */
    @ColumnInfo(name = "import_source") val importSource: String? = null,
    /** The user edited this imported event. A newer import keeps the edit and flags needsReview. */
    @ColumnInfo(name = "hand_edited", defaultValue = "0") val handEdited: Boolean = false,
    /** Local flag. Not written to the system calendar. Default is normal (no flag). */
    @ColumnInfo(name = "importance", defaultValue = "NORMAL") val importance: Importance = Importance.NORMAL,
    /**
     * Stored countdown bit. The countdown screen is gone; the column stays so an upgrade
     * keeps the value, and a save copies it through instead of clearing the row.
     * Not written to the system calendar.
     */
    @ColumnInfo(name = "countdown", defaultValue = "0") val countdown: Boolean = false,
)

object EventValidation {
    private const val DAY_MS = 86_400_000L

    /** Returns a list of human-readable problems; empty means valid. */
    fun validate(e: Event): List<String> {
        val errors = mutableListOf<String>()
        if (e.title.isBlank()) errors += "Title is required"
        if (!isValidZone(e.timeZone)) errors += "Unknown time zone: ${e.timeZone}"
        if (e.endUtc <= e.startUtc) errors += "End must be after start"
        if (e.allDay) {
            if (e.startUtc % DAY_MS != 0L || e.endUtc % DAY_MS != 0L) {
                errors += "All-day events must start and end at UTC midnight"
            }
        }
        if (e.rrule != null && e.rrule.isNotBlank() && !e.rrule.contains("FREQ=")) {
            errors += "RRULE must contain FREQ="
        }
        return errors
    }

    fun isValidZone(id: String): Boolean = runCatching { ZoneId.of(id) }.isSuccess

    /**
     * Normalises an all-day event: the local calendar dates of start/end in [timeZone] become
     * UTC midnights, the end is exclusive and at least one day after the start, and the zone is UTC.
     */
    fun normalizeAllDay(e: Event): Event {
        if (!e.allDay) return e
        val zone = runCatching { ZoneId.of(e.timeZone) }.getOrDefault(ZoneOffset.UTC)
        val startDate = Instant.ofEpochMilli(e.startUtc).atZone(zone).toLocalDate()
        var endDate = Instant.ofEpochMilli(e.endUtc).atZone(zone).toLocalDate()
        if (!endDate.isAfter(startDate)) endDate = startDate.plusDays(1)
        return e.copy(
            startUtc = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            endUtc = endDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            timeZone = "UTC",
        )
    }
}
