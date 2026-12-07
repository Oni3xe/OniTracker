package com.oni3xe.opsync.data

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Writes a VCALENDAR the import path can read back.
 * Local importance and countdown ride along as X-OPSYNC-IMPORTANCE and X-OPSYNC-COUNTDOWN.
 * Tasks are not events and are not included.
 */
object IcsExport {
    private val UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)

    fun write(events: Iterable<Event>): String {
        val out = StringBuilder()
        out.append("BEGIN:VCALENDAR\r\n")
        out.append("VERSION:2.0\r\n")
        out.append("PRODID:-//Oni3xe//OpSync//EN\r\n")
        for (e in events) {
            if (e.deleted) continue
            out.append("BEGIN:VEVENT\r\n")
            line(out, "UID", e.uid)
            if (e.allDay) {
                out.append("DTSTART;VALUE=DATE:${DAY.format(Instant.ofEpochMilli(e.startUtc))}\r\n")
                out.append("DTEND;VALUE=DATE:${DAY.format(Instant.ofEpochMilli(e.endUtc))}\r\n")
            } else {
                out.append("DTSTART:${UTC.format(Instant.ofEpochMilli(e.startUtc))}\r\n")
                out.append("DTEND:${UTC.format(Instant.ofEpochMilli(e.endUtc))}\r\n")
            }
            line(out, "SUMMARY", e.title)
            if (e.location.isNotBlank()) line(out, "LOCATION", e.location)
            if (e.notes.isNotBlank()) line(out, "DESCRIPTION", e.notes)
            if (!e.rrule.isNullOrBlank()) line(out, "RRULE", e.rrule)
            out.append("X-OPSYNC-IMPORTANCE:${e.importance.name}\r\n")
            out.append("X-OPSYNC-COUNTDOWN:${if (e.countdown) "TRUE" else "FALSE"}\r\n")
            out.append("END:VEVENT\r\n")
        }
        out.append("END:VCALENDAR\r\n")
        return out.toString()
    }

    private fun line(out: StringBuilder, name: String, value: String) {
        val raw = "$name:${escape(value)}"
        var i = 0
        while (i < raw.length) {
            val room = if (i == 0) 73 else 72
            val end = minOf(raw.length, i + room)
            if (i > 0) out.append("\r\n ")
            out.append(raw, i, end)
            i = end
        }
        out.append("\r\n")
    }

    private fun escape(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\n' -> append("\\n")
                else -> append(ch)
            }
        }
    }
}
