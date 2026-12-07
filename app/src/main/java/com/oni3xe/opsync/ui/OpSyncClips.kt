package com.oni3xe.opsync.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.oni3xe.chromekit.LocalReduceMotion
import com.oni3xe.chromekit.systemReduceMotion
import com.oni3xe.chromekit.theme.ChromekitTheme

/**
 * Kit theme plus reduce-motion. Chamfers come from chromekit: `ChamferShape` is already a 6dp
 * top-start and bottom-end cut. `HudWindow` draws the wallpaper edge to edge and clips the
 * glass tint plus UI to that outline. No app clip override.
 */
@Composable
fun OpSyncChrome(content: @Composable () -> Unit) {
    ChromekitTheme {
        CompositionLocalProvider(LocalReduceMotion provides systemReduceMotion(), content = content)
    }
}
