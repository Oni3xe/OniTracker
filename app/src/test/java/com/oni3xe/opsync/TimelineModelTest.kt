package com.oni3xe.opsync

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.timeline.TimelineItem
import com.oni3xe.opsync.ui.timeline.TimelineItem.DayHeader
import com.oni3xe.opsync.ui.timeline.TimelineItem.Entry
import com.oni3xe.opsync.ui.timeline.TimelineItem.Now
import com.oni3xe.opsync.ui.timeline.TimelineModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class TimelineModelTest {
    private val zone = ZoneId.of("America/Toronto")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private var nextId = 1L
    private fun ev(title: String, start: String, mins: Long = 60) =
        Event(id = nextId++, title = title, startUtc = at(start), endUtc = at(start) + mins * 60_000, timeZone = zone.id)
    private fun allDay(title: String, date: String) = LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        .let { Event(id = nextId++, title = title, startUtc = it, endUtc = it + 86_400_000, timeZone = "UTC", allDay = true) }

    private fun shape(items: List<TimelineItem>) = items.map {
        when (it) {
            is DayHeader -> "#${it.date}:${it.count}"
            is Entry -> it.event.title
            is Now -> "NOW"
        }
    }

    @Test fun groupsByDayAllDayFirstAndNowBeforeNextEvent() {
        val now = at("2026-11-19T12:00")
        val events = listOf(
            ev("Late", "2026-11-19T18:00"), ev("Tomorrow", "2026-11-20T09:00"),
            ev("Morning", "2026-11-19T08:00"), allDay("Holiday", "2026-11-19"), ev("Ongoing", "2026-11-19T11:30"),
        )
        val items = TimelineModel.build(events, now, zone)
        assertEquals(
            listOf("#2026-11-19:4", "Holiday", "Morning", "Ongoing", "NOW", "Late", "#2026-11-20:1", "Tomorrow"),
            shape(items),
        )
        val entries = items.filterIsInstance<Entry>().associateBy { it.event.title }
        assertTrue(entries.getValue("Morning").isPast)
        assertTrue(entries.getValue("Ongoing").isOngoing)
        assertEquals("Late", (items.first { it is Now } as Now).next?.title)
    }

    @Test fun todayAlwaysHasHeaderAndNowWhenEmpty() {
        val now = at("2026-11-19T12:00")
        val items = TimelineModel.build(listOf(ev("Past", "2026-11-18T09:00")), now, zone)
        assertEquals(listOf("#2026-11-18:1", "Past", "#2026-11-19:0", "NOW"), shape(items))
        assertEquals(null, (items.last() as Now).next)
    }

    @Test fun countdownFormat() {
        assertEquals("T-01:02:03", TimelineModel.countdown((3600 + 120 + 3) * 1000L))
        assertEquals("T-2d 00:00:05", TimelineModel.countdown((2 * 86_400 + 5) * 1000L))
        assertEquals("T-00:00:00", TimelineModel.countdown(-5))
    }
}
