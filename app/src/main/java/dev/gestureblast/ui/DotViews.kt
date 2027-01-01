package dev.gestureblast.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import dev.gestureblast.core.DotFont
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.TapPattern
import dev.gestureblast.core.Trigger
import dev.gestureblast.core.VolumeKey

/** Draws glyphs of [DotFont] as round dots. [pitch] is the distance between dot centres in pixels. */
class DotPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun dot(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.color = color
        canvas.drawCircle(x, y, radius, paint)
    }

    /** A shape with round ends, from the top of the canvas. */
    fun pill(canvas: Canvas, left: Float, width: Float, height: Float, color: Int) {
        paint.color = color
        canvas.drawRoundRect(left, 0f, left + width, height, height / 2, height / 2, paint)
    }

    /** An upright bar with round ends. */
    fun bar(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, color: Int) {
        paint.color = color
        canvas.drawRoundRect(x - width / 2, y - height / 2, x + width / 2, y + height / 2, width / 2, width / 2, paint)
    }

    fun glyph(canvas: Canvas, rows: List<String>, left: Float, top: Float, pitch: Float, color: Int) {
        paint.color = color
        rows.forEachIndexed { j, row ->
            row.forEachIndexed { i, c ->
                if (c == '#') {
                    canvas.drawCircle(left + (i + 0.5f) * pitch, top + (j + 0.5f) * pitch, pitch * 0.42f, paint)
                }
            }
        }
    }

    /** A picture of [dev.gestureblast.core.DotIcons]. */
    fun icon(canvas: Canvas, rows: List<String>, left: Float, top: Float, pitch: Float, color: Int) {
        rows.forEachIndexed { j, row ->
            row.forEachIndexed { i, c ->
                if (c != '.') dot(canvas, left + (i + 0.5f) * pitch, top + (j + 0.5f) * pitch, pitch * 0.42f, if (c == 'o') Palette.RED else color)
            }
        }
    }

    fun text(canvas: Canvas, s: String, left: Float, top: Float, pitch: Float, color: Int) {
        s.forEachIndexed { i, c ->
            glyph(canvas, DotFont.glyph(c), left + i * DotFont.ADVANCE * pitch, top, pitch, color)
        }
    }
}

fun arrow(key: VolumeKey) = if (key == VolumeKey.UP) DotFont.arrowUp else DotFont.arrowDown

/** How a trigger looks in a list. */
fun triggerView(context: Context, trigger: Trigger, pitchDp: Float): View = when (trigger) {
    is Trigger.Volume -> PatternView(context, pitchDp).apply { pattern = trigger.pattern }
    is Trigger.Motion -> DotTextView(context, trigger.motion.label, pitchDp)
    is Trigger.Recorded -> DotTextView(context, "My movement", pitchDp)
    is Trigger.Taps -> TapsView(context, pitchDp).apply { pattern = trigger.pattern }
}

/** One line of dot-matrix text. It shrinks if it would not fit. */
class DotTextView(context: Context, private val text: String, private val pitchDp: Float) : View(context) {
    private val painter = DotPainter()

    init {
        contentDescription = text
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val full = resources.displayMetrics.density * pitchDp
        val w = resolveSize((DotFont.columns(text) * full).toInt() + 1, widthSpec)
        setMeasuredDimension(w, (pitch(w) * DotFont.HEIGHT).toInt() + 1)
    }

    private fun pitch(w: Int) =
        minOf(resources.displayMetrics.density * pitchDp, w.toFloat() / DotFont.columns(text).coerceAtLeast(1))

    override fun onDraw(canvas: Canvas) = painter.text(canvas, text, 0f, 0f, pitch(width), Palette.WHITE)
}

/** A pattern as a line of arrows. */
class PatternView(context: Context, private val pitchDp: Float, /** Free places shown as dim dots. */ private val slots: Int = 0) : View(context) {
    private val painter = DotPainter()

    var pattern = Pattern.EMPTY
        set(value) {
            field = value
            contentDescription = if (value.size == 0) "No steps" else "Pattern: ${value.spoken}"
            requestLayout()
            invalidate()
        }

    private val fullPitch = resources.displayMetrics.density * pitchDp

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(
            resolveSize((maxOf(pattern.size, slots) * STEP * fullPitch).toInt() + 1, widthSpec),
            (DotFont.HEIGHT * fullPitch).toInt() + 1,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val pitch = minOf(fullPitch, width / (maxOf(pattern.size, slots, 1) * STEP))
        for (i in pattern.size until slots) painter.dot(canvas, (i * STEP + 3.5f) * pitch, 3.5f * pitch, pitch, Palette.DIM)
        pattern.steps.forEachIndexed { i, key ->
            painter.glyph(canvas, arrow(key), i * STEP * pitch, 0f, pitch, Palette.WHITE)
        }
    }

    private companion object {
        /** Columns from one arrow to the next. */
        const val STEP = 9f
    }
}

/** Draws a rhythm as groups of big dots, the newest one red if [live]. */
fun DotPainter.taps(canvas: Canvas, p: TapPattern, left: Float, middle: Float, pitch: Float, live: Boolean) {
    var x = left
    p.groups.forEachIndexed { g, n ->
        for (i in 1..n) {
            val newest = live && g == p.groups.size - 1 && i == n
            dot(canvas, x + 2 * pitch, middle, 1.8f * pitch, if (newest) Palette.RED else Palette.WHITE)
            x += TAP_STEP * pitch
        }
        x += TAP_PAUSE * pitch
    }
}

/** How many dot columns [taps] needs. */
fun columns(p: TapPattern) = p.count * TAP_STEP + (p.groups.size - 1) * TAP_PAUSE

private const val TAP_STEP = 5f
private const val TAP_PAUSE = 5f

/** A rhythm of taps in one line. It shrinks if it would not fit. */
class TapsView(context: Context, private val pitchDp: Float, private val live: Boolean = false) : View(context) {
    private val painter = DotPainter()
    private val fullPitch = resources.displayMetrics.density * pitchDp

    var pattern: TapPattern? = null
        set(value) {
            field = value
            contentDescription = value?.let { "Taps: ${it.spoken}" } ?: "No taps"
            requestLayout()
            invalidate()
        }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(
        resolveSize(((pattern?.let(::columns) ?: 0f) * fullPitch).toInt() + 1, widthSpec),
        (DotFont.HEIGHT * fullPitch).toInt() + 1,
    )

    override fun onDraw(canvas: Canvas) {
        val p = pattern ?: return
        painter.taps(canvas, p, 0f, height / 2f, minOf(fullPitch, width / columns(p)), live)
    }
}
