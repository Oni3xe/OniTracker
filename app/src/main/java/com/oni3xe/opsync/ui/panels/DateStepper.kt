package com.oni3xe.opsync.ui.panels

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudWindowButton
import com.oni3xe.chromekit.Tokens
import com.oni3xe.chromekit.theme.CybrTheme

/**
 * Previous and next stay in the page: they page the day or month already on screen. They are
 * in-window buttons. The date itself is not a button.
 */
@Composable
fun DateStepper(
    label: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    previousDescription: String = "Previous",
    nextDescription: String = "Next",
) {
    val t = CybrTheme.tokens
    val touch = Tokens.Layout.BUTTON_TOUCH_HEIGHT_DP.dp
    Row(modifier.fillMaxWidth().heightIn(min = touch), verticalAlignment = Alignment.CenterVertically) {
        HudWindowButton("Prev", contentDescription = previousDescription, onClick = onPrev)
        Box(Modifier.heightIn(min = touch).weight(1f), contentAlignment = Alignment.Center) {
            Text(label, style = t.type.title, color = t.colors.text, maxLines = 1, softWrap = false)
        }
        HudWindowButton("Next", contentDescription = nextDescription, onClick = onNext)
    }
}
