package com.oni3xe.opsync.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockAction
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudForm
import com.oni3xe.chromekit.HudFormRow
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.theme.ChromekitToggleRow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventQuery
import com.oni3xe.opsync.data.Importance
import com.oni3xe.opsync.ui.timeline.TimelineModel
import java.time.ZoneId
import kotlinx.coroutines.delay

/**
 * Search is its own screen. Typing a query is not an edit, so Back leaves without asking.
 * Each row carries a live countdown to the event. A finished event reads PAST plus the elapsed time.
 */
@Composable
fun SearchScreen(
    vm: MainViewModel,
    onCreate: () -> Unit,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val events by vm.events.collectAsStateWithLifecycle()
    val colors = CybrTheme.tokens.colors
    val back = rememberHudBackGuard(dirty = false, onBack = onBack)
    HudShell(
        status = "SEARCH",
        bottom = {
            HudDock(
                end = HudDockEnd.Back(back),
                primary = HudDockAction(ScreenNav.search.primary!!, colors.green, onCreate),
                windowInsets = WindowInsets(0.dp),
            )
        },
    ) {
        SearchBody(events, ZoneId.systemDefault(), onOpen)
    }
}

@Composable
fun SearchBody(
    events: List<Event>,
    zone: ZoneId,
    onOpen: (Long) -> Unit,
    clock: () -> Long = System::currentTimeMillis,
    tick: Boolean = true,
) {
    val t = CybrTheme.tokens
    var query by rememberSaveable { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var normal by rememberSaveable { mutableStateOf(true) }
    var special by rememberSaveable { mutableStateOf(true) }
    var important by rememberSaveable { mutableStateOf(true) }
    var critical by rememberSaveable { mutableStateOf(true) }
    var now by rememberSaveable { mutableLongStateOf(clock()) }
    if (tick) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(1000)
                now = clock()
            }
        }
    }
    val included = buildSet {
        if (normal) add(Importance.NORMAL)
        if (special) add(Importance.SPECIAL)
        if (important) add(Importance.IMPORTANT)
        if (critical) add(Importance.CRITICAL)
    }
    val rows = EventQuery.match(events, query, included)
    Column(Modifier.fillMaxSize()) {
        HudForm(Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.m)) {
            HudFormRow("Search") {
                OpsyncField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "title, place, notes",
                    tag = "search",
                )
            }
        }
        ChromekitToggleRow("Filter flags", showFilter, Modifier.padding(horizontal = t.spacing.gutter)) { showFilter = it }
        if (showFilter) {
            Text(
                "INCLUDE",
                Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.s),
                style = t.type.caption,
                color = t.colors.textMuted,
            )
            FlagInclude("Normal", normal, Modifier.padding(horizontal = t.spacing.gutter)) { normal = it }
            FlagInclude("Special", special, Modifier.padding(horizontal = t.spacing.gutter)) { special = it }
            FlagInclude("Important", important, Modifier.padding(horizontal = t.spacing.gutter)) { important = it }
            FlagInclude("Critical", critical, Modifier.padding(horizontal = t.spacing.gutter)) { critical = it }
        }
        val listState = rememberLazyListState()
        HudList(
            rows,
            Modifier.weight(1f).testTag("search-list"),
            key = { it.id },
            empty = "// NO EVENTS",
            state = listState,
            scrollbar = true,
        ) { e ->
            val countdown = TimelineModel.until(e.startUtc, e.endUtc, now)
            EventRow(
                title = e.title,
                secondary = eventSearchLine(e, zone),
                warning = eventWarning(e),
                importance = e.importance,
                dimmed = now >= e.endUtc,
                trailingText = countdown,
                trailingColor = when {
                    countdown.startsWith("PAST") -> t.colors.warning
                    countdown == "NOW" -> LocalAccents.current.nowLine.resolve()
                    else -> t.colors.cyan
                },
                onClick = { onOpen(e.id) },
            )
        }
    }
}

@Composable
private fun FlagInclude(label: String, on: Boolean, modifier: Modifier, toggle: (Boolean) -> Unit) {
    ChromekitToggleRow(label, on, modifier, toggle)
}
