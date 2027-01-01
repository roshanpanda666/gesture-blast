package dev.gestureblast.ui

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.TapPattern
import dev.gestureblast.core.VolumeKey
import kotlin.math.ceil

/**
 * The widget over other apps: a black pill as high as a status bar icon, next to the front camera.
 * It is as wide as what it shows, inside a view of a fixed size. [align] says where: 0 is left, 1 is right.
 */
class MiniWidgetView(context: Context, private val align: Float) : WidgetView(context) {
    init {
        background = null
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(context.dp(WIDTH), context.dp(HEIGHT))

    override fun onDraw(canvas: Canvas) {
        val picture = icon
        val taps = rhythm
        when {
            message != null && picture != null -> drawIcon(canvas, picture)
            message != null -> pill(canvas, CROSS.size * CROSS_PITCH * d) { x ->
                painter.glyph(canvas, CROSS, x, (height - CROSS.size * CROSS_PITCH * d) / 2, CROSS_PITCH * d, if (failed) Palette.RED else Palette.WHITE)
            }
            taps != null -> drawTaps(canvas, taps)
            strength.isNotEmpty() -> drawStrength(canvas)
            entered.size > 0 -> drawSteps(canvas)
            else -> pill(canvas, 2 * DOT * d) { x -> painter.dot(canvas, x + DOT * d, height / 2f, DOT * d, Palette.RED) }
        }
    }

    /** A pill around something [wide] pixels wide. [draw] gets the left edge of that. */
    private fun pill(canvas: Canvas, wide: Float, draw: (Float) -> Unit) {
        val whole = maxOf(wide + 2 * PAD * d, height.toFloat())
        val left = (width - whole) * align
        painter.pill(canvas, left, whole, height.toFloat(), 0xFF000000.toInt())
        draw(left + (whole - wide) / 2)
    }

    /** While a touch still stops the action, red dots beside its icon count the seconds. */
    private fun drawIcon(canvas: Canvas, picture: List<String>) {
        val side = ICON_PITCH * DotIcons.SIZE * d
        val count = if (asking) 4 * d else 0f
        pill(canvas, side + count) { x ->
            painter.icon(canvas, picture, x + count, (height - side) / 2, ICON_PITCH * d, Palette.WHITE)
            if (asking) {
                val rest = timeoutMs - (SystemClock.uptimeMillis() - idleSince)
                val lit = ceil(rest / 1000f).toInt().coerceIn(0, 3)
                for (i in 0 until lit) painter.dot(canvas, x + d, height / 2f + (1 - i) * 3 * d, d, Palette.RED)
                if (lit > 0) postInvalidateDelayed(100)
            }
        }
    }

    /** A press of volume up is a high dot, and one of volume down a low dot. */
    private fun drawSteps(canvas: Canvas) {
        val steps = entered.steps
        pill(canvas, steps.size * STEP * d) { x ->
            steps.forEachIndexed { i, key ->
                val y = height / 2f + (if (key == VolumeKey.UP) -2 else 2) * d
                painter.dot(canvas, x + (i + 0.5f) * STEP * d, y, DOT * d, if (i == steps.size - 1) Palette.RED else Palette.WHITE)
            }
        }
    }

    private fun drawTaps(canvas: Canvas, taps: TapPattern) {
        val pitch = minOf(0.7f * d, (width - 2 * PAD * d) / columns(taps))
        pill(canvas, columns(taps) * pitch) { x -> painter.taps(canvas, taps, x, height / 2f, pitch, live = true) }
    }

    /** A few bars, as high as the movement was strong; the newest is red. */
    private fun drawStrength(canvas: Canvas) {
        pill(canvas, BARS * BAR * d) { x ->
            val shown = strength.takeLast(BARS)
            shown.forEachIndexed { i, high ->
                val middle = x + (BARS - shown.size + i + 0.5f) * BAR * d
                painter.bar(canvas, middle, height / 2f, 1.4f * d, (1.4f + high) * d, if (i == shown.size - 1) Palette.RED else Palette.WHITE)
            }
        }
    }

    companion object {
        /** In dp. */
        const val WIDTH = 44
        const val HEIGHT = 13
        private const val PAD = 3.5f
        private const val DOT = 1.4f
        private const val STEP = 3.8f
        private const val ICON_PITCH = 0.95f
        private const val BARS = 5
        private const val BAR = 2.6f
        private const val CROSS_PITCH = 1.3f
        private val CROSS = listOf("#...#", ".#.#.", "..#..", ".#.#.", "#...#")
    }
}
