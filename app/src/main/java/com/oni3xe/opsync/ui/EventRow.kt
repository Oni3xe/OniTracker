package com.oni3xe.opsync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.oni3xe.chromekit.HudListRow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventSource
import com.oni3xe.opsync.data.Importance
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HM = DateTimeFormatter.ofPattern("HH:mm")

fun eventClock(e: Event, zone: ZoneId): String =
    if (e.allDay) "ALL" else Instant.ofEpochMilli(e.startUtc).atZone(zone).format(HM)

/** One line of secondary detail. The editor shows the uncut value. */
fun eventSecondary(e: Event, zone: ZoneId): String {
    val end = if (e.allDay) "all day" else "→ " + Instant.ofEpochMilli(e.endUtc).atZone(zone).format(HM)
    return listOfNotNull(
        end,
        e.location.ifBlank { null },
        e.rrule?.let { "repeats" },
        if (e.source == EventSource.LOCAL) "local" else "sys",
        if (e.dirty) "unsynced" else null,
    ).joinToString("  ")
}

fun eventWarning(e: Event): String? = if (e.needsReview) "! REVIEW" else null

/** Short search line: day and clock, plus a place. The countdown sits in the trailing slot. */
fun eventSearchLine(e: Event, zone: java.time.ZoneId): String {
    val whenText = if (e.allDay) {
        val start = Instant.ofEpochMilli(e.startUtc).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        val last = Instant.ofEpochMilli((e.endUtc - 1).coerceAtLeast(e.startUtc)).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        if (start == last) "$start  all day" else "$start – $last"
    } else {
        val start = Instant.ofEpochMilli(e.startUtc).atZone(zone)
        val end = Instant.ofEpochMilli(e.endUtc).atZone(zone).format(HM)
        start.format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", java.util.Locale.ROOT)) + "–" + end
    }
    return listOfNotNull(whenText, e.location.ifBlank { null }).joinToString("  ")
}

/**
 * One event in a [com.oni3xe.chromekit.HudList]. The separator belongs to the list, so this row
 * does not draw one. [trailingText] is the clock, or the live countdown on the search screen.
 */
@Composable
fun EventRow(
    title: String,
    secondary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    warning: String? = null,
    importance: Importance = Importance.NORMAL,
    trailingText: String? = null,
    trailingColor: Color? = null,
    dimmed: Boolean = false,
) {
    val t = CybrTheme.tokens
    val subtitle = listOfNotNull(secondary.ifBlank { null }, warning).joinToString("  ").ifBlank { null }
    val flag = importance.flag()
    val accent = LocalAccents.current.idFor(importance)?.resolve()
    val trail = trailingText
    HudListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier.testTag("event-row"),
        dimmed = dimmed,
        onClick = onClick,
        trailing = if (trail == null && flag == null) {
            null
        } else {
            {
                Column(horizontalAlignment = Alignment.End) {
                    if (trail != null) {
                        Text(
                            trail,
                            style = t.type.data,
                            color = trailingColor ?: t.colors.cyan,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (flag != null) {
                        Text(
                            flag,
                            style = t.type.label,
                            color = accent ?: t.colors.red,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        },
    )
}
