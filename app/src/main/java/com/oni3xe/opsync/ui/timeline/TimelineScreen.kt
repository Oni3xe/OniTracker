package com.oni3xe.opsync.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.ui.EventRow
import com.oni3xe.opsync.ui.LocalAccents
import com.oni3xe.opsync.ui.TimeColumn
import com.oni3xe.opsync.ui.eventClock
import com.oni3xe.opsync.ui.eventSecondary
import com.oni3xe.opsync.ui.eventWarning
import com.oni3xe.opsync.ui.resolve
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ROOT)

@Composable
fun TimelineScreen(
    events: List<Event>,
    onOpen: (Long) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    clock: () -> Long = System::currentTimeMillis,
    tick: Boolean = true,
    scrollToken: Int = 0,
) {
    var now by remember { mutableLongStateOf(clock()) }
    if (tick) LaunchedEffect(Unit) { while (true) { delay(1000); now = clock() } }
    val minute = now / 60_000
    val items = remember(events, minute, zone) { TimelineModel.build(events, now, zone) }
    val listState = rememberLazyListState()
    val nowIndex = items.indexOfFirst { it is TimelineItem.Now }
    // First layout, and each TODAY press. A later minute must not yank a list the user has scrolled.
    var handled by remember { mutableIntStateOf(-1) }
    LaunchedEffect(scrollToken, nowIndex) {
        if (nowIndex >= 0 && handled != scrollToken) {
            listState.scrollToItem(maxOf(0, nowIndex - 2))
            handled = scrollToken
        }
    }

    HudList(items, Modifier.fillMaxSize(), key = { it.key }, state = listState, scrollbar = true) { item ->
        when (item) {
            is TimelineItem.DayHeader -> DayHeaderRow(item)
            is TimelineItem.Now -> NowRow(item, zone)
            is TimelineItem.Entry -> EventRow(
                title = (if (item.isOngoing) "● " else "") + item.event.title,
                secondary = eventSecondary(item.event, zone),
                warning = eventWarning(item.event),
                importance = item.event.importance,
                trailingText = eventClock(item.event, zone),
                dimmed = item.isPast,
                onClick = { onOpen(item.event.id) },
            )
        }
    }
}

@Composable
private fun DayHeaderRow(h: TimelineItem.DayHeader) {
    val t = CybrTheme.tokens
    val date = h.date.format(DAY).uppercase(Locale.ROOT)
    val count = "${h.count} " + if (h.count == 1) "EVENT" else "EVENTS"
    Row(
        Modifier.fillMaxWidth().padding(start = t.spacing.gutter, end = t.spacing.gutter, top = t.spacing.l, bottom = t.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(date, style = t.type.caption, color = t.colors.textMuted, maxLines = 1, softWrap = false)
        if (h.isToday) Text("  TODAY", style = t.type.caption, color = t.colors.cyan, maxLines = 1, softWrap = false)
        Text("  ·  $count", style = t.type.caption, color = t.colors.textMuted, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun NowRow(n: TimelineItem.Now, zone: ZoneId) {
    val t = CybrTheme.tokens
    val ink = LocalAccents.current.nowLine.resolve()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = t.spacing.gutter, vertical = t.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            Instant.ofEpochMilli(n.now).atZone(zone).format(HM),
            style = t.type.data,
            color = ink,
            modifier = Modifier.width(TimeColumn),
            maxLines = 1,
            softWrap = false,
        )
        Text("NOW", style = t.type.data, color = ink, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(t.spacing.m))
        Box(Modifier.weight(1f).height(t.spacing.rule).background(ink))
        n.next?.let {
            Spacer(Modifier.width(t.spacing.m))
            Text(
                TimelineModel.countdown(it.startUtc - n.now),
                style = t.type.data,
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
