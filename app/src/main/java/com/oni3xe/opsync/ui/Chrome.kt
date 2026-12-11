package com.oni3xe.opsync.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import com.oni3xe.chromekit.HudDatePickerButton
import com.oni3xe.chromekit.HudDockAction
import com.oni3xe.chromekit.HudMainDock
import com.oni3xe.chromekit.HudMoreItem
import com.oni3xe.chromekit.HudTimeFormat24
import com.oni3xe.chromekit.HudTimePickerButton
import com.oni3xe.chromekit.Tokens
import com.oni3xe.chromekit.theme.BackgroundMode
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.chromekit.theme.LauncherThemeContract
import com.oni3xe.chromekit.theme.chromekitGlassBackground
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.opsync.BuildConfig
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

/** tokens.json layout.listRow.timeColumnDp. The generator does not emit it. */
val TimeColumn = 64.dp

private const val WALLPAPER_MAX_BYTES = 8 * 1024 * 1024

private fun readCapped(stream: java.io.InputStream, max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        total += n
        if (total > max) return null
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

@Composable
fun ThemeBackdrop() {
    val state = rememberChromekitThemeState(allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
    val tokens = CybrTheme.tokens
    // DEFAULT with a valid shared wallpaper URI is treated as IMPORT (kit f3c18d7 / launcher #33).
    // Edge-to-edge blur only; HudWindow draws the theme-bg tint inside the chamfered frame.
    // Flag colours are not read here.
    val following = state.followingLauncher
    val mode = LauncherThemeContract.effectiveBackground(state.background, state.wallpaperUri)
    val wallpaper = produceState<ImageBitmap?>(null, following, mode, state.wallpaperUri) {
        value = null
        if (following && mode == BackgroundMode.IMPORT) value = withContext(Dispatchers.IO) {
            runCatching {
                state.openSharedWallpaper()?.use { stream ->
                    val bytes = readCapped(stream, WALLPAPER_MAX_BYTES) ?: return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val fill = if (mode == BackgroundMode.NONE) Color(Tokens.Color.BG) else tokens.colors.bg
    val layer = Modifier.fillMaxSize().chromekitGlassBackground(tokens)
    val image = wallpaper.value
    if (image != null) {
        Image(image, contentDescription = null, modifier = layer, contentScale = ContentScale.Crop)
    } else {
        Box(layer.background(fill))
    }
}

@Composable
fun HudShell(
    status: String,
    modifier: Modifier = Modifier,
    tabs: (@Composable () -> Unit)? = null,
    bottom: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val t = CybrTheme.tokens
    // Frame and margin live on HudWindow, so the backdrop and this shell share one chamfer clip.
    Column(modifier.fillMaxSize()) {
        GlitchHeader("// ONITRACKER") { GlitchStatus(status) }
        if (tabs != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = t.spacing.gutter, end = t.spacing.gutter, top = t.spacing.m),
            ) { tabs() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        // The kit bar owns its gutter. The window already consumed the navigation and IME insets,
        // so the commands stay pinned under the scrolling page and above the keyboard.
        Box(Modifier.fillMaxWidth()) { bottom() }
    }
}

/**
 * The main dock: Search, Create, More. More opens the kit menu (import, export, sync).
 * The window already consumed safe drawing and the IME, so the dock adds no insets.
 */
@Composable
fun MainDock(
    onSearch: () -> Unit,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CybrTheme.tokens.colors
    val commands = listOf(
        ScreenNav.moreMenu[0] to onImport,
        ScreenNav.moreMenu[1] to onExport,
        ScreenNav.moreMenu[2] to onSync,
    )
    HudMainDock(
        primary = HudDockAction(ScreenNav.main.primary!!, colors.green, onCreate),
        moreItems = commands.map { (label, click) -> HudMoreItem(label, click) },
        modifier = modifier,
        secondary = HudDockAction(ScreenNav.main.secondary!!, colors.cyan, onSearch),
        windowInsets = WindowInsets(0.dp),
    )
}

/** Date field. Shows the ISO day and opens [HudDatePickerButton]. Empty text shows Pick date. */
@Composable
fun DateField(
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: String? = null,
) {
    val parsed = runCatching { LocalDate.parse(value.trim()) }.getOrNull()
    HudDatePickerButton(
        date = parsed,
        onPick = { onValue(it.toString()) },
        modifier = modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier),
        label = "Pick date",
        enabled = enabled,
    )
}

/** Time field. Shows HH:mm and opens [HudTimePickerButton]. */
@Composable
fun TimeField(
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: String? = null,
) {
    val parsed = runCatching { LocalTime.parse(value.trim()) }.getOrNull()
    HudTimePickerButton(
        time = parsed,
        onPick = { onValue(HudTimeFormat24.format(it)) },
        modifier = modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier),
        label = "Pick time",
        enabled = enabled,
    )
}

@Composable
fun Notice(title: String, modifier: Modifier = Modifier, error: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val t = CybrTheme.tokens
    Column(
        modifier
            .fillMaxWidth()
            .clip(t.shapes.panel)
            .background(t.colors.scrim)
            .border(t.spacing.rule, if (error) t.colors.error else t.colors.redDim, t.shapes.panel)
            .padding(t.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(t.spacing.m),
    ) {
        Text(
            "// ${title.uppercase()}",
            style = t.type.header,
            color = if (error) t.colors.error else t.colors.red,
            maxLines = 1,
            softWrap = false,
        )
        content()
    }
}

@Composable
fun Bang(text: String, modifier: Modifier = Modifier) {
    val t = CybrTheme.tokens
    Text("!! $text", modifier, style = t.type.caption, color = t.colors.error, maxLines = 1, softWrap = false)
}

/**
 * One input with no label of its own. [HudFormRow] draws the label in the fixed column, so every
 * field on the form starts at the same x. Pass [tag] on the field (not the label) for alignment tests.
 */
@Composable
fun OpsyncField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    tag: String? = null,
    minLines: Int = 1,
    maxLines: Int = 1,
) {
    val t = CybrTheme.tokens
    val tagged = if (tag != null) Modifier.testTag(tag) else Modifier
    if (!enabled) {
        Text(
            value,
            style = t.type.body,
            color = t.colors.disabled,
            modifier = modifier
                .fillMaxWidth()
                .border(Tokens.Shape.BORDER_DP.dp, t.colors.disabled)
                .padding(t.spacing.m)
                .then(tagged),
        )
    } else {
        com.oni3xe.chromekit.HudTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            modifier = modifier.fillMaxWidth(),
            fieldModifier = tagged,
            minLines = minLines,
            maxLines = maxLines,
        )
    }
}
