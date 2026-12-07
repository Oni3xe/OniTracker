package com.oni3xe.opsync.ui.timeline

import com.oni3xe.opsync.data.Event
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** Rows of the timeline, in display order. Pure data so grouping and ordering are unit-tested. */
sealed interface TimelineItem {
    val key: String

    data class DayHeader(val date: LocalDate, val count: Int, val isToday: Boolean) : TimelineItem {
        override val key get() = "d-$date"
    }

    data class Entry(val event: Event, val isPast: Boolean, val isOngoing: Boolean) : TimelineItem {
        override val key get() = "e-${event.id}"
    }

    data class Now(val now: Long, val next: Event?) : TimelineItem {
        override val key get() = "now"
    }
}

object TimelineModel {
    /** The calendar day an event belongs to: its UTC date when all-day, else the local date of its start. */
    fun dayOf(e: Event, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(e.startUtc).atZone(if (e.allDay) ZoneOffset.UTC else zone).toLocalDate()

    /** Sort key within a day: all-day first, then start time, then title. */
    private fun order(zone: ZoneId) = compareBy<Event>({ dayOf(it, zone) }, { !it.allDay }, { it.startUtc }, { it.title })

    fun nextEvent(events: List<Event>, now: Long): Event? =
        events.filter { !it.allDay && it.startUtc > now }.minByOrNull { it.startUtc }

    fun todayCount(events: List<Event>, now: Long, zone: ZoneId): Int {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return events.count { dayOf(it, zone) == today }
    }

    /**
     * Groups events by day under headers, and puts one NOW marker inside today: after all-day and
     * already-started events, before the first upcoming one. Today always gets a header.
     */
    fun build(events: List<Event>, now: Long, zone: ZoneId): List<TimelineItem> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val byDay = events.sortedWith(order(zone)).groupBy { dayOf(it, zone) }.toSortedMap()
        if (today !in byDay) byDay[today] = emptyList()
        val next = nextEvent(events, now)
        val out = mutableListOf<TimelineItem>()
        for ((day, dayEvents) in byDay) {
            out += TimelineItem.DayHeader(day, dayEvents.size, day == today)
            var nowPlaced = day != today
            for (e in dayEvents) {
                if (!nowPlaced && !e.allDay && e.startUtc > now) {
                    out += TimelineItem.Now(now, next); nowPlaced = true
                }
                out += TimelineItem.Entry(e, isPast = e.endUtc <= now, isOngoing = e.startUtc <= now && now < e.endUtc)
            }
            if (!nowPlaced) out += TimelineItem.Now(now, next)
        }
        return out
    }

    /** "T-01:12:05", or "T-2d 03:00:00" past a day. */
    fun countdown(ms: Long): String {
        val s = maxOf(0L, ms / 1000)
        val d = s / 86_400
        val hms = String.format(Locale.ROOT, "%02d:%02d:%02d", s % 86_400 / 3600, s % 3600 / 60, s % 60)
        return if (d > 0) "T-${d}d $hms" else "T-$hms"
    }

    /**
     * Live readout for one event at [now]. Before it starts this is [countdown] to the start.
     * While it is running the word is NOW. After it ends the word PAST is followed by the time
     * since it ended, so a finished event is not a countdown of zero.
     */
    fun until(startUtc: Long, endUtc: Long, now: Long): String = when {
        now < startUtc -> countdown(startUtc - now)
        now < endUtc -> "NOW"
        else -> "PAST " + countdown(now - endUtc)
    }
}
