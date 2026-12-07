package com.oni3xe.opsync.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockAction
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.HudListRow
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.theme.ChromekitToggleRow
import com.oni3xe.chromekit.theme.CybrTheme

@Composable
fun CalendarsScreen(vm: MainViewModel, granted: Boolean, requestAccess: () -> Unit, onBack: () -> Unit) {
    val t = CybrTheme.tokens
    val colors = t.colors
    val cals by vm.calendars.collectAsStateWithLifecycle()
    val cloudBackup by vm.cloudBackup.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!granted && !asked) { asked = true; requestAccess() } }
    val openSettings = {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)),
        )
    }
    val back = rememberHudBackGuard(dirty = false, onBack = onBack)
    HudShell(
        status = "SYNC",
        bottom = {
            if (granted) {
                HudDock(end = HudDockEnd.Back(back), windowInsets = WindowInsets(0.dp))
            } else {
                HudDock(
                    end = HudDockEnd.Back(back),
                    primary = HudDockAction(ScreenNav.syncDenied.primary!!, colors.green, openSettings),
                    secondary = HudDockAction(ScreenNav.syncDenied.secondary!!, colors.cyan, requestAccess),
                    windowInsets = WindowInsets(0.dp),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                "CALENDAR SYNC (OPT-IN)",
                Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.m),
                style = t.type.section,
                color = t.colors.textMuted,
                maxLines = 1,
                softWrap = false,
            )
            if (!granted) {
                Notice("Calendar access is off", Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.s)) {
                    Text(
                        "Syncing with a phone calendar (Google, Exchange, ...) is optional. It needs calendar access, " +
                            "and only the calendars you turn on below are read or written. Without access, OniTracker keeps " +
                            "your events locally on this device. OniTracker has no internet access.",
                        style = t.type.body,
                        color = t.colors.text,
                    )
                }
            }
            val listState = rememberLazyListState()
            HudList(
                cals,
                Modifier.weight(1f),
                key = { it.calendarId },
                empty = if (granted && cals.isEmpty()) "// NO ITEMS" else null,
                state = listState,
                scrollbar = true,
            ) { c ->
                val detail = c.accountName + if (c.writable) "" else " · read-only"
                HudListRow(
                    title = c.displayName,
                    subtitle = detail,
                    dimmed = !c.syncEnabled,
                    onClick = { vm.setSyncEnabled(c.calendarId, !c.syncEnabled) },
                    trailing = {
                        Text(
                            if (c.syncEnabled) "[x]" else "[ ]",
                            style = t.type.label,
                            color = if (c.syncEnabled) t.colors.cyan else t.colors.red,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }
            Column(Modifier.padding(horizontal = t.spacing.gutter, vertical = t.spacing.m)) {
                Text("BACKUP", style = t.type.section, color = t.colors.textMuted)
                ChromekitToggleRow("Cloud backup (encrypted only)", cloudBackup, onToggle = vm::setCloudBackup)
                Text(
                    "Off: device-to-device transfer only. On: also Android cloud backup, and only when it is end-to-end encrypted.",
                    style = t.type.caption,
                    color = t.colors.textMuted,
                )
            }
        }
    }
}
