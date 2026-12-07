package com.oni3xe.opsync.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.HudListRow
import com.oni3xe.chromekit.HudProgress
import com.oni3xe.chromekit.HudRowButton
import com.oni3xe.chromekit.HudWindowButtonRow
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.IcsImport

/**
 * Preview of an .ics import. Nothing is written until Commit. Commit and Cancel are the
 * in-window exception (layout standard v2). Back is the dock and leaves without writing.
 */
@Composable
fun ImportScreen(state: ImportUi, onConfirm: () -> Unit, onClose: () -> Unit) {
    val t = CybrTheme.tokens
    val back = rememberHudBackGuard(dirty = false, onBack = onClose)
    val status = when (state) {
        is ImportUi.Failed -> "ERROR"
        is ImportUi.Done -> "DONE"
        else -> "IMPORT"
    }
    HudShell(
        status = status,
        bottom = {
            HudDock(end = HudDockEnd.Back(back), windowInsets = WindowInsets(0.dp))
        },
    ) {
        when (state) {
            ImportUi.Idle, ImportUi.Working -> {
                if (state is ImportUi.Working) HudProgress(fraction = null, label = "LOADING")
                else Text("IDLE", Modifier.padding(t.spacing.gutter), style = t.type.caption, color = t.colors.cyan)
            }
            is ImportUi.Failed -> {
                Notice("Rejected", Modifier.padding(t.spacing.gutter), error = true) {
                    Text("!! ${state.message}", style = t.type.body, color = t.colors.error)
                }
            }
            is ImportUi.Done -> {
                Column(Modifier.padding(t.spacing.gutter), verticalArrangement = Arrangement.spacedBy(t.spacing.m)) {
                    Text("OK", style = t.type.label, color = t.colors.green, maxLines = 1, softWrap = false)
                    Counts(state.plan)
                }
            }
            is ImportUi.Ready -> {
                val plan = state.plan
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.m)) {
                        Text(
                            "SOURCE " + plan.source.ifBlank { "(none)" },
                            style = t.type.section,
                            color = t.colors.cyan,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Counts(plan)
                        if (!plan.writes) {
                            Text(
                                "! NOTHING TO IMPORT",
                                style = t.type.label,
                                color = t.colors.warning,
                                modifier = Modifier.padding(top = t.spacing.m),
                            )
                        }
                    }
                    HudWindowButtonRow(
                        listOf(
                            HudRowButton("Commit", enabled = plan.writes, onClick = onConfirm),
                            HudRowButton("Cancel", onClick = onClose),
                        ),
                        Modifier.fillMaxWidth().padding(horizontal = t.spacing.gutter, vertical = t.spacing.s),
                        fillCell = true,
                    )
                    val rows = plan.changes.mapIndexed { index, change -> index to change }
                    val listState = rememberLazyListState()
                    HudList(rows, Modifier.weight(1f), key = { it.first }, state = listState, scrollbar = true) { (_, c) ->
                        val tag = when (c.action) {
                            IcsImport.Action.INSERT -> "NEW"
                            IcsImport.Action.UPDATE -> "UPD"
                            IcsImport.Action.CANCEL -> "DEL"
                            IcsImport.Action.SKIP -> "SKIP"
                        }
                        val color = when {
                            c.flagReview -> t.colors.warning
                            c.action == IcsImport.Action.INSERT -> t.colors.cyan
                            c.action == IcsImport.Action.UPDATE -> t.colors.red
                            c.action == IcsImport.Action.CANCEL -> t.colors.warning
                            else -> t.colors.textMuted
                        }
                        val subtitle = listOfNotNull(
                            c.whenText,
                            c.nextTitle?.let { "→ $it" },
                            c.reason,
                            if (c.flagReview) "! REVIEW" else null,
                        ).joinToString("  ").ifBlank { null }
                        HudListRow(
                            title = c.title.ifBlank { c.uid },
                            subtitle = subtitle,
                            trailing = {
                                Text(tag, style = t.type.label, color = color, maxLines = 1, softWrap = false)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Counts(plan: IcsImport.Plan) {
    val t = CybrTheme.tokens
    Text(
        "NEW ${plan.created}   UPD ${plan.updated}   DEL ${plan.cancelled}   SKIP ${plan.skipped}",
        style = t.type.data,
        color = t.colors.text,
        maxLines = 1,
        softWrap = false,
    )
}
