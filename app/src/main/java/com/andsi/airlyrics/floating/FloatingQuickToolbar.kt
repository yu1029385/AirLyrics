package com.andsi.airlyrics.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the toolbar buttons do. Implemented by the service, which owns the stores and the renderer. */
internal interface FloatingQuickActions {
    /** [direction] is -1 for smaller and +1 for larger. */
    fun changeTextSize(direction: Int)

    /** [direction] is -1 for more transparent (down to off) and +1 for more opaque. */
    fun changeBackground(direction: Int)

    /** Moves the current song's lyric offset by one step and returns the new offset in milliseconds. */
    fun changeOffset(direction: Int): Long

    fun currentOffsetMs(): Long

    /** Opens the app on its floating window settings page. */
    fun openFloatingSettings()
}

internal class FloatingQuickToolbarLabels(
    val textSmaller: String,
    val textLarger: String,
    val offsetMinus: String,
    val offsetPlus: String,
    val backgroundLess: String,
    val backgroundMore: String,
    val openSettings: String,
)

/**
 * A row of icon-only buttons shown under the lyrics window: text size, lyric offset and background
 * strength. It is a separate, non-focusable overlay window so it never steals input from other apps,
 * and it closes itself a few seconds after the last button press.
 */
internal class FloatingQuickToolbar(
    private val windowContext: Context,
    private val windowManager: WindowManager,
    private val labels: FloatingQuickToolbarLabels,
    private val actions: FloatingQuickActions,
    private val onDismissed: () -> Unit,
) {
    private val density = windowContext.resources.displayMetrics.density
    private var params: WindowManager.LayoutParams? = null
    private var attached = false

    private val hideRunnable = Runnable { hide() }

    private val readout = TextView(windowContext).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        gravity = Gravity.CENTER
        minWidth = dp(32)
        text = FloatingQuickAdjust.formatOffset(actions.currentOffsetMs())
    }

    private val bar = LinearLayout(windowContext).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(5), dp(4), dp(5))
        background = GradientDrawable().apply {
            setColor(BAR_COLOR)
            cornerRadius = dp(22).toFloat()
        }
        addView(button(Glyph.Label("A\u2212"), labels.textSmaller) { actions.changeTextSize(-1) })
        addView(button(Glyph.Label("A+"), labels.textLarger) { actions.changeTextSize(+1) })
        addView(divider())
        addView(button(Glyph.Label("\u22120.1"), labels.offsetMinus) { refreshReadout(actions.changeOffset(-1)) })
        addView(readout)
        addView(button(Glyph.Label("+0.1"), labels.offsetPlus) { refreshReadout(actions.changeOffset(+1)) })
        addView(divider())
        addView(button(Glyph.Background(more = false), labels.backgroundLess) { actions.changeBackground(-1) })
        addView(button(Glyph.Background(more = true), labels.backgroundMore) { actions.changeBackground(+1) })
        addView(divider())
        addView(button(Glyph.Gear, labels.openSettings) {
            actions.openFloatingSettings()
            hide()
        })
    }

    val isShowing: Boolean
        get() = attached

    fun show(anchor: QuickToolbarAnchor): Boolean {
        if (attached) return true
        return runCatching {
            bar.measure(
                View.MeasureSpec.makeMeasureSpec(anchor.areaWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(anchor.areaHeight, View.MeasureSpec.AT_MOST),
            )
            val (x, y) = FloatingQuickAdjust.place(anchor, bar.measuredWidth, bar.measuredHeight, dp(8))
            var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            if (Build.VERSION.SDK_INT >= 31) flags = flags or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = x
                this.y = y
                if (Build.VERSION.SDK_INT >= 30) {
                    setFitInsetsIgnoringVisibility(true)
                    fitInsetsTypes = anchor.fitInsetsTypes
                }
            }
            windowManager.addView(bar, layoutParams)
            params = layoutParams
            attached = true
            scheduleAutoHide()
            true
        }.getOrElse { false }
    }

    /** Follows the lyrics window when it moves or changes size. */
    fun reposition(anchor: QuickToolbarAnchor) {
        val layoutParams = params ?: return
        if (!attached) return
        runCatching {
            val (x, y) = FloatingQuickAdjust.place(anchor, bar.measuredWidth, bar.measuredHeight, dp(8))
            if (layoutParams.x == x && layoutParams.y == y) return
            layoutParams.x = x
            layoutParams.y = y
            windowManager.updateViewLayout(bar, layoutParams)
        }
    }

    fun hide() {
        bar.removeCallbacks(hideRunnable)
        if (attached) {
            attached = false
            runCatching { windowManager.removeView(bar) }
        }
        params = null
        onDismissed()
    }

    private fun refreshReadout(offsetMs: Long) {
        readout.text = FloatingQuickAdjust.formatOffset(offsetMs)
    }

    private fun scheduleAutoHide() {
        bar.removeCallbacks(hideRunnable)
        bar.postDelayed(hideRunnable, AUTO_HIDE_MS)
    }

    private fun button(glyph: Glyph, description: String, action: () -> Unit): View =
        GlyphButton(windowContext, glyph, density, { action(); if (attached) scheduleAutoHide() }).apply {
            contentDescription = description
            layoutParams = LinearLayout.LayoutParams(dp(BUTTON_WIDTH_DP), dp(BUTTON_HEIGHT_DP))
        }

    private fun divider(): View = View(windowContext).apply {
        setBackgroundColor(DIVIDER_COLOR)
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(18)).apply { setMargins(dp(4), 0, dp(4), 0) }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private sealed interface Glyph {
        data class Label(val text: String) : Glyph
        data class Background(val more: Boolean) : Glyph
        object Gear : Glyph
    }

    /** One icon button. Pressing acts at once on release; holding repeats the action. */
    private class GlyphButton(
        context: Context,
        private val glyph: Glyph,
        private val density: Float,
        private val onAction: () -> Unit,
    ) : View(context) {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics)
            strokeWidth = 1.7f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val press = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRESS_COLOR }
        private val box = RectF()
        private val gearPath = Path()
        private var repeating = false
        private var downX = 0f
        private var downY = 0f

        private val startRepeat = Runnable {
            repeating = true
            fire()
            postDelayed(repeatTick, REPEAT_INTERVAL_MS)
        }
        private val repeatTick = object : Runnable {
            override fun run() {
                fire()
                postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }

        private fun fire() = onAction()

        override fun performClick(): Boolean {
            super.performClick()
            fire()
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    repeating = false
                    isPressed = true
                    invalidate()
                    postDelayed(startRepeat, ViewConfiguration.getLongPressTimeout().toLong())
                }

                MotionEvent.ACTION_MOVE -> {
                    val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
                    if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) stopPress(click = false)
                }

                MotionEvent.ACTION_UP -> stopPress(click = !repeating && isPressed)
                MotionEvent.ACTION_CANCEL -> stopPress(click = false)
            }
            return true
        }

        private fun stopPress(click: Boolean) {
            removeCallbacks(startRepeat)
            removeCallbacks(repeatTick)
            val wasPressed = isPressed
            repeating = false
            isPressed = false
            invalidate()
            if (click && wasPressed) performClick()
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(startRepeat)
            removeCallbacks(repeatTick)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            if (isPressed) canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, press)
            when (glyph) {
                is Glyph.Label -> {
                    val baseline = cy - (ink.ascent() + ink.descent()) / 2f
                    canvas.drawText(glyph.text, cx, baseline, ink)
                }

                is Glyph.Background -> drawBackgroundGlyph(canvas, cx, cy, glyph.more)
                Glyph.Gear -> drawGearGlyph(canvas, cx, cy)
            }
        }

        /** A gear outline: eight teeth around a small hole. */
        private fun drawGearGlyph(canvas: Canvas, cx: Float, cy: Float) {
            val outer = 9f * density
            val inner = 6.6f * density
            val teeth = 8
            gearPath.reset()
            for (tooth in 0 until teeth) {
                val center = Math.toRadians(tooth * 360.0 / teeth)
                val corners = listOf(
                    center - Math.toRadians(14.0) to inner,
                    center - Math.toRadians(9.0) to outer,
                    center + Math.toRadians(9.0) to outer,
                    center + Math.toRadians(14.0) to inner,
                )
                corners.forEachIndexed { corner, (angle, radius) ->
                    val x = cx + (radius * cos(angle)).toFloat()
                    val y = cy + (radius * sin(angle)).toFloat()
                    if (tooth == 0 && corner == 0) gearPath.moveTo(x, y) else gearPath.lineTo(x, y)
                }
            }
            gearPath.close()
            ink.style = Paint.Style.STROKE
            canvas.drawPath(gearPath, ink)
            canvas.drawCircle(cx, cy, 2.8f * density, ink)
            ink.style = Paint.Style.FILL
        }

        /** A small bubble with a plus or minus beside it: the bubble's background gets stronger or weaker. */
        private fun drawBackgroundGlyph(canvas: Canvas, cx: Float, cy: Float, more: Boolean) {
            val unit = density
            box.set(cx - 12f * unit, cy - 5f * unit, cx + 2f * unit, cy + 5f * unit)
            ink.style = Paint.Style.FILL
            ink.alpha = 90
            canvas.drawRoundRect(box, 3f * unit, 3f * unit, ink)
            ink.alpha = 255
            ink.style = Paint.Style.STROKE
            canvas.drawRoundRect(box, 3f * unit, 3f * unit, ink)
            val signX = cx + 8.5f * unit
            val half = 3.5f * unit
            canvas.drawLine(signX - half, cy, signX + half, cy, ink)
            if (more) canvas.drawLine(signX, cy - half, signX, cy + half, ink)
            ink.style = Paint.Style.FILL
        }
    }

    private companion object {
        const val AUTO_HIDE_MS = 4_500L
        const val REPEAT_INTERVAL_MS = 90L
        const val BUTTON_WIDTH_DP = 40
        const val BUTTON_HEIGHT_DP = 36
        val BAR_COLOR = Color.argb(0xDD, 0x1C, 0x1C, 0x20)
        val DIVIDER_COLOR = Color.argb(0x40, 0xFF, 0xFF, 0xFF)
        val PRESS_COLOR = Color.argb(0x40, 0xFF, 0xFF, 0xFF)
    }
}
