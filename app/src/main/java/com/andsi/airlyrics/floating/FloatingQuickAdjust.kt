package com.andsi.airlyrics.floating

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the lyrics window sits, in the same coordinate space the overlay windows are positioned in. */
internal data class QuickToolbarAnchor(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val areaWidth: Int,
    val areaHeight: Int,
    val areaTopOffset: Int,
    val fitInsetsTypes: Int,
)

/** Pure rules behind the quick toolbar, kept free of Android types so they can be tested on the JVM. */
internal object FloatingQuickAdjust {
    const val TEXT_STEP_SP = 2f
    const val OFFSET_STEP_MS = 100L
    const val BACKGROUND_STEPS = 10

    /** Background strength as one axis: 0 is off, 1..[BACKGROUND_STEPS] are increasing opacity. */
    fun backgroundLevel(enabled: Boolean, alpha: Int): Int {
        if (!enabled || alpha <= 0) return 0
        return (alpha.coerceAtMost(255) * BACKGROUND_STEPS / 255.0).roundToInt().coerceAtLeast(1)
    }

    fun backgroundAlpha(level: Int): Int =
        (level.coerceIn(0, BACKGROUND_STEPS) * 255f / BACKGROUND_STEPS).roundToInt()

    /** Offset shown between the -0.1 and +0.1 buttons, in seconds with one decimal. */
    fun formatOffset(offsetMs: Long): String {
        if (abs(offsetMs) < 50L) return "0.0"
        return String.format(Locale.ROOT, "%+.1f", offsetMs / 1000.0)
    }

    /**
     * Places the toolbar centered under the lyrics window, or above it when there is no room
     * below, and keeps it inside the area the overlay windows may use.
     */
    fun place(anchor: QuickToolbarAnchor, toolbarWidth: Int, toolbarHeight: Int, gap: Int): Pair<Int, Int> {
        val maxX = (anchor.areaWidth - toolbarWidth).coerceAtLeast(0)
        val x = (anchor.x + (anchor.width - toolbarWidth) / 2).coerceIn(0, maxX)
        val bottomLimit = anchor.areaTopOffset + anchor.areaHeight
        val below = anchor.y + anchor.height + gap
        val y = if (below + toolbarHeight <= bottomLimit) {
            below
        } else {
            (anchor.y - gap - toolbarHeight).coerceAtLeast(anchor.areaTopOffset)
        }
        return x to y
    }
}
