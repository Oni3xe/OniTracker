package com.oni3xe.opsync

import com.oni3xe.chromekit.theme.BackgroundMode
import com.oni3xe.chromekit.theme.LauncherThemeContract
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * OpSync draws the launcher wallpaper when following and
 * [LauncherThemeContract.effectiveBackground] is IMPORT, including a DEFAULT row
 * that carries a valid shared wallpaper URI (chromekit f3c18d7 / cybr-launcher #33).
 */
class ThemeBackdropTest {
    private val shared =
        "content://${LauncherThemeContract.AUTHORITY}/${LauncherThemeContract.WALLPAPER_PATH}/red"

    @Test
    fun defaultWithSharedUriDrawsAsImport() {
        assertEquals(
            BackgroundMode.IMPORT,
            LauncherThemeContract.effectiveBackground(BackgroundMode.DEFAULT, shared),
        )
    }

    @Test
    fun defaultWithoutUriStaysDefault() {
        assertEquals(
            BackgroundMode.DEFAULT,
            LauncherThemeContract.effectiveBackground(BackgroundMode.DEFAULT, null),
        )
    }

    @Test
    fun themeAndNoneAreUnchanged() {
        assertEquals(
            BackgroundMode.THEME,
            LauncherThemeContract.effectiveBackground(BackgroundMode.THEME, shared),
        )
        assertEquals(
            BackgroundMode.NONE,
            LauncherThemeContract.effectiveBackground(BackgroundMode.NONE, shared),
        )
    }

    @Test
    fun importStaysImport() {
        assertEquals(
            BackgroundMode.IMPORT,
            LauncherThemeContract.effectiveBackground(BackgroundMode.IMPORT, shared),
        )
    }
}
