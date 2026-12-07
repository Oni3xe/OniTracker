package com.oni3xe.opsync.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.util.Log
import androidx.core.content.ContextCompat

data class SystemCalendarInfo(val id: Long, val name: String, val account: String, val writable: Boolean)

/** Thin CalendarContract wrapper. Every call checks permission and returns empty/false when denied. */
class SystemCalendar(context: Context) {
    private val app = context.applicationContext
    private val cr = app.contentResolver

    fun hasPermission(): Boolean =
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all {
            ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
        }

    /** Null when the query failed (exception or null cursor); callers must not treat that as "no calendars". */
    fun calendars(): List<SystemCalendarInfo>? {
        if (!hasPermission()) return null
        val proj = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_ACCESS_LEVEL,
        )
        return guarded(null) {
            cr.query(Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        SystemCalendarInfo(
                            id = c.getLong(0),
                            name = c.getString(1) ?: "Calendar ${c.getLong(0)}",
                            account = c.getString(2) ?: "",
                            writable = c.getInt(3) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                        )
                    )
                }
            }
        }
    }

    /**
     * Series master rows only (no recurrence exceptions, no pending deletes); RRULE is not expanded.
     * Null when the query failed, so the caller skips reconciliation instead of wiping local copies.
     */
    fun events(calendarIds: Collection<Long>): List<SystemEventRow>? {
        if (!hasPermission()) return null
        if (calendarIds.isEmpty()) return emptyList()
        val proj = arrayOf(
            Events._ID, Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION,
            Events.DTSTART, Events.DTEND, Events.DURATION, Events.EVENT_TIMEZONE, Events.ALL_DAY,
            Events.RRULE, Events.UID_2445,
        )
        val placeholders = calendarIds.joinToString(",") { "?" }
        val sel = "${Events.CALENDAR_ID} IN ($placeholders) AND ${Events.DELETED} = 0 AND ${Events.ORIGINAL_ID} IS NULL"
        return guarded(null) {
            cr.query(Events.CONTENT_URI, proj, sel, calendarIds.map { it.toString() }.toTypedArray(), null)?.use { c ->
                buildList { while (c.moveToNext()) add(readRow(c)) }
            }
        }
    }

    /**
     * Looks up a live system event with this iCalendar UID in [calendarId].
     * Result is success(null) when there is none, failure when the query itself failed.
     */
    fun findIdByUid(uid: String, calendarId: Long): Result<Long?> {
        if (!hasPermission()) return Result.failure(SecurityException("calendar permission missing"))
        val sel = "${Events.UID_2445} = ? AND ${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0"
        val found: Result<Long?>? = guarded(null) {
            cr.query(Events.CONTENT_URI, arrayOf(Events._ID), sel, arrayOf(uid, calendarId.toString()), null)?.use { c ->
                Result.success(if (c.moveToFirst()) c.getLong(0) else null)
            }
        }
        return found ?: Result.failure(IllegalStateException("calendar query failed"))
    }

    fun insert(values: Map<String, Any?>): Long? {
        if (!hasPermission()) return null
        return guarded(null) { cr.insert(Events.CONTENT_URI, values.toContentValues())?.let { ContentUris.parseId(it) } }
    }

    fun update(eventId: Long, values: Map<String, Any?>): Boolean {
        if (!hasPermission()) return false
        return guarded(false) {
            cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values.toContentValues(), null, null) > 0
        }
    }

    /** True when the row is gone afterwards (deleted now or already missing). */
    fun delete(eventId: Long): Boolean {
        if (!hasPermission()) return false
        return guarded(false) {
            cr.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
            true
        }
    }

    private fun readRow(c: Cursor) = SystemEventRow(
        id = c.getLong(0),
        calendarId = c.getLong(1),
        title = c.getString(2),
        location = c.getString(3),
        description = c.getString(4),
        dtStart = c.getLong(5),
        dtEnd = if (c.isNull(6)) null else c.getLong(6),
        duration = c.getString(7),
        timeZone = c.getString(8),
        allDay = c.getInt(9) == 1,
        rrule = c.getString(10),
        uid2445 = c.getString(11),
    )

    private inline fun <T> guarded(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: SecurityException) {
        Log.w(TAG, "calendar permission revoked", e); fallback
    } catch (e: RuntimeException) {
        // IllegalArgumentException, SQLiteException, provider crashes: report failure, never "empty".
        Log.w(TAG, "calendar provider call failed", e); fallback
    }

    private companion object { const val TAG = "OpSync" }
}

fun Map<String, Any?>.toContentValues() = ContentValues().also { cv ->
    for ((k, v) in this) when (v) {
        null -> cv.putNull(k)
        is Long -> cv.put(k, v)
        is Int -> cv.put(k, v)
        is String -> cv.put(k, v)
        is Boolean -> cv.put(k, if (v) 1 else 0)
        else -> error("unsupported value type for $k")
    }
}
