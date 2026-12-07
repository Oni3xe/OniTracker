package com.oni3xe.opsync.ui

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Converts between the form's plain text fields and UTC millis. All-day end dates are inclusive in the form. */
object FormMath {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun toMillis(date: String, time: String, zone: String, allDay: Boolean, isEnd: Boolean): Long? = runCatching {
        val d = LocalDate.parse(date.trim())
        if (allDay) {
            (if (isEnd) d.plusDays(1) else d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        } else {
            d.atTime(LocalTime.parse(time.trim())).atZone(ZoneId.of(zone.trim())).toInstant().toEpochMilli()
        }
    }.getOrNull()

    fun dateText(ms: Long, zone: String, allDay: Boolean, isEnd: Boolean): String {
        if (allDay) {
            val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
            return (if (isEnd) d.minusDays(1) else d).toString()
        }
        return Instant.ofEpochMilli(ms).atZone(zoneOrUtc(zone)).toLocalDate().toString()
    }

    fun timeText(ms: Long, zone: String): String = Instant.ofEpochMilli(ms).atZone(zoneOrUtc(zone)).format(TIME)

    fun zoneOrUtc(zone: String): ZoneId = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneOffset.UTC)
}
