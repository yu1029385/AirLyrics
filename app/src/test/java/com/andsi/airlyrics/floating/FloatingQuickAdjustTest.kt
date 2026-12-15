package com.andsi.airlyrics.floating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingQuickAdjustTest {
    private val anchor = QuickToolbarAnchor(
        x = 200, y = 300, width = 600, height = 120,
        areaWidth = 1000, areaHeight = 2000, areaTopOffset = 0, fitInsetsTypes = 0,
    )

    @Test
    fun backgroundIsOneAxisFromOffToFullyOpaque() {
        assertEquals(0, FloatingQuickAdjust.backgroundLevel(enabled = false, alpha = 200))
        assertEquals(0, FloatingQuickAdjust.backgroundLevel(enabled = true, alpha = 0))
        assertEquals(1, FloatingQuickAdjust.backgroundLevel(enabled = true, alpha = 1))
        assertEquals(8, FloatingQuickAdjust.backgroundLevel(enabled = true, alpha = 200))
        assertEquals(FloatingQuickAdjust.BACKGROUND_STEPS, FloatingQuickAdjust.backgroundLevel(enabled = true, alpha = 255))
    }

    @Test
    fun backgroundLevelsSurviveARoundTripThroughAlpha() {
        for (level in 1..FloatingQuickAdjust.BACKGROUND_STEPS) {
            val alpha = FloatingQuickAdjust.backgroundAlpha(level)
            assertEquals(level, FloatingQuickAdjust.backgroundLevel(enabled = true, alpha = alpha))
        }
        assertEquals(0, FloatingQuickAdjust.backgroundAlpha(-3))
        assertEquals(255, FloatingQuickAdjust.backgroundAlpha(99))
    }

    @Test
    fun offsetIsShownInSecondsWithOneDecimal() {
        assertEquals("0.0", FloatingQuickAdjust.formatOffset(0))
        assertEquals("0.0", FloatingQuickAdjust.formatOffset(30))
        assertEquals("+0.1", FloatingQuickAdjust.formatOffset(100))
        assertEquals("-0.3", FloatingQuickAdjust.formatOffset(-300))
    }

    @Test
    fun toolbarSitsCenteredBelowTheLyrics() {
        assertEquals(350 to 428, FloatingQuickAdjust.place(anchor, 300, 46, 8))
    }

    @Test
    fun toolbarStaysInsideTheAreaHorizontally() {
        assertEquals(0 to 428, FloatingQuickAdjust.place(anchor.copy(x = 0, width = 100), 300, 46, 8))
        assertEquals(700 to 428, FloatingQuickAdjust.place(anchor.copy(x = 900, width = 100), 300, 46, 8))
        assertEquals(0, FloatingQuickAdjust.place(anchor, 1200, 46, 8).first)
    }

    @Test
    fun toolbarMovesAboveTheLyricsWhenThereIsNoRoomBelow() {
        assertEquals(350 to (1900 - 8 - 46), FloatingQuickAdjust.place(anchor.copy(y = 1900), 300, 46, 8))
    }

    @Test
    fun toolbarNeverGoesAboveTheTopOffset() {
        val shifted = anchor.copy(areaTopOffset = 80, y = 90)
        assertEquals(350 to 218, FloatingQuickAdjust.place(shifted, 300, 46, 8))
        assertTrue(FloatingQuickAdjust.place(shifted.copy(y = 1950), 300, 46, 8).second >= 80)
    }
}
