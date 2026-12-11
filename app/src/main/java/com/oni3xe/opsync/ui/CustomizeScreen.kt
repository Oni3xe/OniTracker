package com.oni3xe.opsync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.oni3xe.chromekit.HudRowButton
import com.oni3xe.chromekit.HudWindowButtonRow
import com.oni3xe.chromekit.theme.ChromekitSection
import com.oni3xe.chromekit.theme.ChromekitSettingsContent
import com.oni3xe.chromekit.theme.ChromekitThemeState
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.opsync.BuildConfig
import com.oni3xe.opsync.data.AccentChoices
import com.oni3xe.opsync.data.AccentId

/**
 * Settings page. Theme, glass, shadow and the launcher row come from [ChromekitSettingsContent].
 * OpSync keeps its button style and the four colour choices on the same page.
 */
@Composable
fun SettingsPage(accents: AccentChoices, onAccents: (AccentChoices) -> Unit) {
    val state = rememberChromekitThemeState(allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
    ChromekitSettingsContent(
        state = state,
        modifier = Modifier.fillMaxSize(),
        appOptions = {
            ButtonStyleSection(state)
            ChromekitSection("Colours") {
                ColourChoice("Now line", accents.nowLine) { onAccents(accents.copy(nowLine = it)) }
                ColourChoice("Special", accents.special) { onAccents(accents.copy(special = it)) }
                ColourChoice("Important", accents.important) { onAccents(accents.copy(important = it)) }
                ColourChoice("Critical", accents.critical) { onAccents(accents.copy(critical = it)) }
            }
        },
    )
}

@Composable
private fun ColourChoice(label: String, selected: AccentId, onPick: (AccentId) -> Unit) {
    val t = CybrTheme.tokens
    Column {
        Text(label.uppercase(), style = t.type.caption, color = t.colors.textMuted)
        AccentId.entries.toList().chunked(3).forEach { row ->
            HudWindowButtonRow(
                row.map { id ->
                    HudRowButton(
                        id.name,
                        selected = id == selected,
                        contentDescription = "$label ${id.name}",
                        onClick = { onPick(id) },
                    )
                },
            )
        }
    }
}
