package dev.gestureblast.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.View
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.DotFont
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetRules
import kotlin.math.ceil

/** The widget: the steps so far as dot-matrix arrows, over a row of dots that run out with time. */
class WidgetView(context: Context) : View(context) {
    private val painter = DotPainter()
    private val d = resources.displayMetrics.density
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 18 * d
        typeface = Typeface.MONOSPACE
    }
    private var slots = 0
    private var timeoutMs = 0L
    private var idleSince = 0L
    private var entered = Pattern.EMPTY
    /** Shown instead of the steps. */
    private var message: String? = null
    private var failed = false

    init {
        background = box(context, 0xFF000000.toInt(), 24, Palette.DIM)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        contentDescription = "Gesture Blast"
    }

    fun open(slots: Int, timeoutMs: Long) {
        this.slots = slots
        this.timeoutMs = timeoutMs
        idleSince = SystemClock.uptimeMillis()
        entered = Pattern.EMPTY
        message = null
        failed = false
        contentDescription = "Gesture Blast is open. Enter a pattern."
        // Posted, because a view that was just added cannot give feedback yet.
        post { performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
        invalidate()
    }

    fun step(entered: Pattern) {
        this.entered = entered
        idleSince = SystemClock.uptimeMillis()
        contentDescription = entered.spoken
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    fun end(ending: Ending, preset: Preset?) {
        message = when (ending) {
            Ending.MATCHED -> preset?.action?.label
            Ending.NO_MATCH -> "No match"
            else -> null
        } ?: return
        failed = ending == Ending.NO_MATCH
        contentDescription = message
        performHapticFeedback(if (failed) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONFIRM)
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize((WIDTH * d).toInt(), widthSpec), (HEIGHT * d).toInt())

    override fun onDraw(canvas: Canvas) {
        val left = PAD * d
        val inner = width - 2 * left
        painter.text(canvas, "BLAST", left, PAD * d, 1.6f * d, Palette.GREY)
        painter.dot(canvas, width - left - 4 * d, PAD * d + 5.5f * d, 4 * d, Palette.RED)

        val middle = 66 * d
        val m = message
        if (m != null) drawMessage(canvas, m, left, middle, inner) else drawSteps(canvas, left, middle, inner)
        drawCountdown(canvas, left, inner)
    }

    private fun drawMessage(canvas: Canvas, m: String, left: Float, middle: Float, inner: Float) {
        // A long app name is cut: letters that are too small cannot be read at a glance.
        val s = m.take(MAX_MESSAGE)
        val color = if (failed) Palette.RED else Palette.WHITE
        if (!s.all(DotFont::covers)) {
            // App names come in every script; the dot font has only one.
            plain.color = color
            val line = TextUtils.ellipsize(m, plain, inner, TextUtils.TruncateAt.END)
            canvas.drawText(line, 0, line.length, left, middle + plain.textSize / 3, plain)
            return
        }
        val pitch = minOf(3 * d, inner / DotFont.columns(s))
        painter.text(canvas, s, left, middle - pitch * DotFont.HEIGHT / 2, pitch, color)
    }

    private fun drawSteps(canvas: Canvas, left: Float, middle: Float, inner: Float) {
        val slot = inner / PresetRules.MAX_STEPS
        val pitch = slot / 9
        for (i in 0 until maxOf(slots, entered.size).coerceAtMost(PresetRules.MAX_STEPS)) {
            val key = entered.steps.getOrNull(i)
            val x = left + i * slot
            if (key == null) {
                painter.dot(canvas, x + 3.5f * pitch, middle, 1.5f * d, Palette.DIM)
            } else {
                val newest = i == entered.size - 1
                painter.glyph(canvas, arrow(key), x, middle - 3.5f * pitch, pitch, if (newest) Palette.RED else Palette.WHITE)
            }
        }
    }

    private fun drawCountdown(canvas: Canvas, left: Float, inner: Float) {
        val running = message == null && timeoutMs > 0
        val rest = if (running) 1 - (SystemClock.uptimeMillis() - idleSince).toFloat() / timeoutMs else 0f
        val lit = ceil(rest.coerceIn(0f, 1f) * COUNTDOWN_DOTS).toInt()
        val gap = inner / COUNTDOWN_DOTS
        for (i in 0 until COUNTDOWN_DOTS) {
            painter.dot(canvas, left + (i + 0.5f) * gap, height - PAD * d, 1.3f * d, if (i < lit) Palette.WHITE else Palette.DIM)
        }
        if (lit > 0) postInvalidateDelayed(timeoutMs / COUNTDOWN_DOTS / 2)
    }

    private companion object {
        const val WIDTH = 272
        const val HEIGHT = 116
        const val PAD = 18f
        const val COUNTDOWN_DOTS = 30
        const val MAX_MESSAGE = 22
    }
}
