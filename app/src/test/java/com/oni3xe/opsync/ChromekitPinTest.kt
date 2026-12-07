package com.oni3xe.opsync

import com.oni3xe.opsync.ui.chromekit.Tokens
import org.junit.Assert.assertEquals
import org.junit.Test

class ChromekitPinTest {
    @Test fun tokensAreChromekit1_2_0() {
        assertEquals("1.2.0", Tokens.VERSION)
        assertEquals(0f, Tokens.Shape.CORNER_RADIUS_DP)
        assertEquals(6f, Tokens.Shape.CHAMFER_DP)
    }
}
