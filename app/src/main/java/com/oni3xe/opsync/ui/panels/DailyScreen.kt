package com.oni3xe.opsync.ui.panels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.EventRow
import com.oni3xe.opsync.ui.eventClock
import com.oni3xe.opsync.ui.eventSecondary
import com.oni3xe.opsync.ui.eventWarning
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HEAD = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ROOT)

/** One day, time order, all-day events on top. */
@Composable
fun DailyScreen(
    events: List<Event>,
    date: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpen: (Long) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val t = CybrTheme.tokens
    val rows = remember(events, date, zone) { DayModel.eventsOn(date, events, zone) }
    val label = date.format(HEAD).uppercase(Locale.ROOT)
    Column(Modifier.fillMaxSize()) {
        DateStepper(
            label = label,
            onPrev = onPrev,
            onNext = onNext,
            modifier = Modifier.padding(start = t.spacing.gutter, top = t.spacing.l, end = t.spacing.gutter),
            previousDescription = "Previous day",
            nextDescription = "Next day",
        )
        Text(
            "${rows.size} " + if (rows.size == 1) "EVENT" else "EVENTS",
            style = t.type.caption,
            color = t.colors.textMuted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.m),
        )
        val listState = rememberLazyListState()
        HudList(
            rows,
            Modifier.weight(1f).testTag("event-list"),
            key = { it.id },
            empty = "// NO EVENTS",
            state = listState,
            scrollbar = true,
        ) { e ->
            EventRow(
                title = e.title,
                secondary = eventSecondary(e, zone),
                warning = eventWarning(e),
                importance = e.importance,
                trailingText = eventClock(e, zone),
                onClick = { onOpen(e.id) },
            )
        }
    }
}
