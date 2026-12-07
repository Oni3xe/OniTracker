package com.oni3xe.opsync.ui.panels

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.timeline.TimelineModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** Which days an event occupies. Pure, so the day and month panels can be unit-tested. */
object DayModel {
    /** Inclusive start date, exclusive end date, in the zone the panel is showing. */
    fun span(e: Event, zone: ZoneId): Pair<LocalDate, LocalDate> {
        val start = TimelineModel.dayOf(e, zone)
        val endExclusive = if (e.allDay) {
            Instant.ofEpochMilli(e.endUtc).atZone(ZoneOffset.UTC).toLocalDate()
        } else {
            val last = Instant.ofEpochMilli((e.endUtc - 1).coerceAtLeast(e.startUtc)).atZone(zone).toLocalDate()
            last.plusDays(1)
        }
        val end = if (endExclusive.isAfter(start)) endExclusive else start.plusDays(1)
        return start to end
    }

    fun occursOn(e: Event, date: LocalDate, zone: ZoneId): Boolean {
        val (start, end) = span(e, zone)
        return !date.isBefore(start) && date.isBefore(end)
    }

    /** All-day events first, then start time, then title. */
    fun eventsOn(date: LocalDate, events: List<Event>, zone: ZoneId): List<Event> =
        events.filter { occursOn(it, date, zone) }
            .sortedWith(compareBy({ !it.allDay }, { it.startUtc }, { it.title }))
}

data class MonthCell(
    val date: LocalDate,
    val inMonth: Boolean,
    val isToday: Boolean,
    val hasEvents: Boolean,
    /** Earliest start first. The month grid draws one strip per event. */
    val events: List<Event> = emptyList(),
)

object MonthModel {
    /** Six weeks, [weekStart] in column 0. Days outside [month] are included so the grid stays square. */
    fun grid(
        month: YearMonth,
        events: List<Event>,
        zone: ZoneId,
        today: LocalDate,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): List<MonthCell> {
        val first = month.atDay(1)
        val shift = (first.dayOfWeek.value - weekStart.value + 7) % 7
        val start = first.minusDays(shift.toLong())
        return (0 until 42).map { i ->
            val date = start.plusDays(i.toLong())
            val onDay = events.filter { DayModel.occursOn(it, date, zone) }
                .sortedWith(compareBy({ it.startUtc }, { it.title }))
            MonthCell(
                date = date,
                inMonth = YearMonth.from(date) == month,
                isToday = date == today,
                hasEvents = onDay.isNotEmpty(),
                events = onDay,
            )
        }
    }
}
