package com.oni3xe.opsync

import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.panels.DayModel
import com.oni3xe.opsync.ui.panels.MonthModel
import com.oni3xe.opsync.ui.panels.PanelId
import com.oni3xe.opsync.ui.panels.Panels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class PanelModelTest {
    private val zone = ZoneOffset.UTC

    private fun at(date: String, hour: Int = 0) =
        LocalDate.parse(date).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun event(
        title: String,
        start: String,
        end: String,
        allDay: Boolean = false,
        hour: Int = 9,
    ) = Event(
        title = title,
        startUtc = if (allDay) at(start) else at(start, hour),
        endUtc = if (allDay) at(end) else at(end, hour),
        timeZone = "UTC",
        allDay = allDay,
    )

    @Test fun panelOrderIsCalendarViewsThenTasks() {
        assertEquals(listOf(PanelId.TIMELINE, PanelId.DAILY, PanelId.MONTHLY, PanelId.TASKS), Panels.specs.map { it.id })
        assertEquals(listOf("TML", "DAY", "MON", "TASKS"), Panels.specs.map { it.shortLabel })
        assertEquals("Tasks", Panels.specs.last().label)
        assertEquals(PanelId.TASKS, Panels.specs.last().id)
        assertTrue(Panels.specs.none { it.shortLabel == "CNT" || it.label == "Countdown" })
        assertEquals(PanelId.TIMELINE, Panels.fromName("COUNTDOWN"))
        assertEquals(PanelId.TIMELINE, Panels.fromName("nope"))
        assertEquals(PanelId.DAILY, Panels.fromName("DAILY"))
    }

    @Test fun dailyPutsAllDayFirstAndSkipsOtherDays() {
        val all = event("Holiday", "2026-11-20", "2026-11-21", allDay = true)
        val late = event("Late", "2026-11-20", "2026-11-20", hour = 18)
        val early = event("Early", "2026-11-20", "2026-11-20", hour = 8)
        val other = event("Tomorrow", "2026-11-21", "2026-11-21", hour = 9)
        val rows = DayModel.eventsOn(LocalDate.parse("2026-11-20"), listOf(late, other, early, all), zone)
        assertEquals(listOf("Holiday", "Early", "Late"), rows.map { it.title })
    }

    @Test fun allDaySpanCoversEachDayExceptExclusiveEnd() {
        val span = event("Trip", "2026-11-20", "2026-11-22", allDay = true)
        assertTrue(DayModel.occursOn(span, LocalDate.parse("2026-11-20"), zone))
        assertTrue(DayModel.occursOn(span, LocalDate.parse("2026-11-21"), zone))
        assertFalse(DayModel.occursOn(span, LocalDate.parse("2026-11-22"), zone))
    }

    @Test fun timedEventCrossingMidnightOccupiesBothDays() {
        val e = Event(
            title = "Redeye",
            startUtc = LocalDate.parse("2026-11-20").atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            endUtc = LocalDate.parse("2026-11-21").atTime(1, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            timeZone = "UTC",
        )
        assertTrue(DayModel.occursOn(e, LocalDate.parse("2026-11-20"), zone))
        assertTrue(DayModel.occursOn(e, LocalDate.parse("2026-11-21"), zone))
        assertFalse(DayModel.occursOn(e, LocalDate.parse("2026-11-22"), zone))
    }

    @Test fun monthGridMarksEventsAndTodayAndStartsMonday() {
        val month = YearMonth.of(2026, 11)
        val today = LocalDate.parse("2026-11-21")
        val marked = event("Standup", "2026-11-03", "2026-11-03", hour = 9)
        val cells = MonthModel.grid(month, listOf(marked), zone, today)
        assertEquals(42, cells.size)
        assertEquals(DayOfWeek.MONDAY, cells.first().date.dayOfWeek)
        val firstOfMonth = month.atDay(1)
        val lead = (firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        assertEquals(firstOfMonth.minusDays(lead.toLong()), cells.first().date)
        assertTrue(cells.first { it.date == today }.isToday)
        assertFalse(cells.first { it.date == today.plusDays(1) }.isToday)
        assertTrue(cells.first { it.date == LocalDate.parse("2026-11-03") }.hasEvents)
        assertFalse(cells.first { it.date == LocalDate.parse("2026-11-04") }.hasEvents)
        assertTrue(cells.first { it.date == LocalDate.parse("2026-11-01") }.inMonth)
    }
}
