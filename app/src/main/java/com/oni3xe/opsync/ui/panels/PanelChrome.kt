package com.oni3xe.opsync.ui.panels

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.oni3xe.chromekit.HudNavTabs
import com.oni3xe.chromekit.HudRowTab

/**
 * Page tabs in [Panels] order, then the Settings tab at the far right. Four page tabs make five
 * tabs in total, so Settings is the small square 3-bar tab. The kit draws the chrome. The
 * launcher's button style does not reach it.
 */
@Composable
fun OpSyncTabs(
    selected: PanelId,
    settingsSelected: Boolean,
    onPanel: (PanelId) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HudNavTabs(
        tabs = Panels.specs.map { spec ->
            HudRowTab(
                label = spec.shortLabel,
                fullName = spec.label,
                selected = !settingsSelected && spec.id == selected,
                onClick = { onPanel(spec.id) },
            )
        },
        settingsSelected = settingsSelected,
        onSettings = onSettings,
        modifier = modifier,
    )
}
