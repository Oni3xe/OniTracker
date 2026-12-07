package com.oni3xe.opsync.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.oni3xe.chromekit.PressPhase
import com.oni3xe.chromekit.hudPress
import com.oni3xe.chromekit.rememberHudPress
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.Importance
import com.oni3xe.opsync.ui.LocalAccents
import com.oni3xe.opsync.ui.resolve
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ROOT)

/** Month grid. Cells grow to fill the space above the bottom bar. */
@Composable
fun MonthScreen(
    events: List<Event>,
    month: YearMonth,
    today: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    weekStart: DayOfWeek = DayOfWeek.MONDAY,
) {
    val t = CybrTheme.tokens
    val cells = remember(events, month, today, zone, weekStart) {
        MonthModel.grid(month, events, zone, today, weekStart)
    }
    val labels = (0 until 7).map { weekStart.plus(it.toLong()).getDisplayName(TextStyle.NARROW, Locale.ROOT) }
    val label = month.format(MONTH).uppercase(Locale.ROOT)
    val weeks = cells.chunked(7)
    Column(Modifier.fillMaxSize().padding(bottom = t.spacing.m)) {
        DateStepper(
            label = label,
            onPrev = onPrev,
            onNext = onNext,
            modifier = Modifier.padding(start = t.spacing.gutter, top = t.spacing.l, end = t.spacing.gutter),
            previousDescription = "Previous month",
            nextDescription = "Next month",
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = t.spacing.gutter, vertical = t.spacing.s)) {
            labels.forEach { day ->
                Text(
                    day.uppercase(Locale.ROOT),
                    style = t.type.caption,
                    color = t.colors.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        weeks.forEach { week ->
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = t.spacing.gutter, vertical = t.spacing.s),
                horizontalArrangement = Arrangement.spacedBy(t.spacing.s),
            ) {
                week.forEach { cell ->
                    DayCell(cell, onClick = { onOpenDay(cell.date) }, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun DayCell(cell: MonthCell, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = CybrTheme.tokens
    val press = rememberHudPress()
    val pressed = press.phase == PressPhase.Pressed
    val decay = press.phase == PressPhase.Decay
    val rank = Importance.highest(cell.events.map { it.importance })
    val rankColor = LocalAccents.current.idFor(rank)?.resolve()
    val frame = when {
        pressed -> t.colors.redBright
        decay -> t.colors.redDim
        rankColor != null -> rankColor
        cell.isToday -> t.colors.cyan
        cell.inMonth -> t.colors.redDim
        else -> t.colors.redDeep
    }
    val fill = when {
        pressed -> t.colors.red
        decay -> t.colors.redDeep
        cell.isToday && rankColor == null -> t.colors.cyanDeep
        else -> null
    }
    val number = when {
        pressed -> t.colors.bg
        decay -> t.colors.red
        cell.isToday -> t.colors.cyan
        cell.inMonth -> t.colors.text
        else -> t.colors.textMuted
    }
    val shape = t.shapes.panel
    Column(
        modifier
            .clip(shape)
            .then(if (fill != null) Modifier.background(fill) else Modifier)
            .border(t.spacing.rule, frame, shape)
            .hudPress(press, onClick = onClick)
            .semantics { contentDescription = cell.date.toString() }
            .padding(t.spacing.s),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(cell.date.dayOfMonth.toString(), style = t.type.data, color = number, maxLines = 1, softWrap = false)
            if (cell.events.isNotEmpty()) {
                Text(
                    cell.events.size.toString(),
                    style = t.type.data,
                    color = number,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        cell.events.take(3).forEach { event ->
            val strip = LocalAccents.current.idFor(event.importance)?.resolve() ?: t.colors.red
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = t.spacing.s)
                    .height(t.spacing.s)
                    .background(strip),
            )
        }
    }
}
