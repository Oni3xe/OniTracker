package com.oni3xe.opsync.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.oni3xe.chromekit.theme.ChromekitThemes
import com.oni3xe.chromekit.theme.ChromekitTokens
import com.oni3xe.opsync.data.AccentChoices
import com.oni3xe.opsync.data.AccentId

val LocalAccents = staticCompositionLocalOf { AccentChoices() }

/** Resolves a swatch from chromekit. Theme ids use that theme's primary; the four fixed tokens stay put. */
@Composable
fun AccentId.resolve(): Color {
    val theme = themeId()
    if (theme != null) return ChromekitThemes.byId(theme).tokens.colors.red
    val fixed = ChromekitTokens.colors
    return when (this) {
        AccentId.GOLD -> fixed.gold
        AccentId.GREEN -> fixed.green
        AccentId.CYAN -> fixed.cyan
        AccentId.ERROR -> fixed.error
        else -> fixed.red
    }
}
