package dev.gestureblast.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import dev.gestureblast.core.DotFont
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.VolumeKey

/** Draws glyphs of [DotFont] as round dots. [pitch] is the distance between dot centres in pixels. */
class DotPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun dot(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.color = color
        canvas.drawCircle(x, y, radius, paint)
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

    fun text(canvas: Canvas, s: String, left: Float, top: Float, pitch: Float, color: Int) {
        s.forEachIndexed { i, c ->
            glyph(canvas, DotFont.glyph(c), left + i * DotFont.ADVANCE * pitch, top, pitch, color)
        }
    }
}

fun arrow(key: VolumeKey) = if (key == VolumeKey.UP) DotFont.arrowUp else DotFont.arrowDown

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
class PatternView(context: Context, private val pitchDp: Float) : View(context) {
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
            resolveSize((pattern.size * STEP * fullPitch).toInt() + 1, widthSpec),
            (DotFont.HEIGHT * fullPitch).toInt() + 1,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val pitch = minOf(fullPitch, width / (pattern.size.coerceAtLeast(1) * STEP))
        pattern.steps.forEachIndexed { i, key ->
            painter.glyph(canvas, arrow(key), i * STEP * pitch, 0f, pitch, Palette.WHITE)
        }
    }

    private companion object {
        /** Columns from one arrow to the next. */
        const val STEP = 9f
    }
}
