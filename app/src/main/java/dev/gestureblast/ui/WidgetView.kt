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
import dev.gestureblast.core.DotIcons
import dev.gestureblast.core.MotionSample
import dev.gestureblast.core.Pattern
import dev.gestureblast.core.Preset
import dev.gestureblast.core.PresetRules
import dev.gestureblast.core.TapPattern
import kotlin.math.ceil

/**
 * The widget in full size, for the practice screen: the steps so far as dot-matrix arrows, over a row
 * of dots that run out with time. Over other apps it is a [MiniWidgetView].
 */
open class WidgetView(context: Context) : View(context) {
    protected val painter = DotPainter()
    protected val d = resources.displayMetrics.density
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 18 * d
        typeface = Typeface.MONOSPACE
    }
    private var slots = 0
    protected var timeoutMs = 0L
        private set
    protected var idleSince = 0L
        private set
    protected var entered = Pattern.EMPTY
        private set
    /** Shown instead of the steps. */
    protected var message: String? = null
        private set
    protected var failed = false
        private set
    protected var icon: List<String>? = null
        private set
    /** Whether the message is about something that a touch still stops. */
    var asking = false
        private set
    protected var rhythm: TapPattern? = null
        private set
    /** How strong the movement was lately, 0 to 7; empty while there is none. */
    protected val strength = ArrayDeque<Int>()
    private var samples = 0

    init {
        background = box(context, 0xFF000000.toInt(), 24, Palette.DIM)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        contentDescription = "Gesture Blast"
    }

    fun open(slots: Int, timeoutMs: Long) {
        this.slots = slots
        this.timeoutMs = timeoutMs
        clear()
        contentDescription = "Gesture Blast is open. Enter a pattern."
        // Posted, because a view that was just added cannot give feedback yet.
        post { performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
        invalidate()
    }

    private fun clear() {
        idleSince = SystemClock.uptimeMillis()
        entered = Pattern.EMPTY
        message = null
        failed = false
        icon = null
        asking = false
        rhythm = null
        strength.clear()
    }

    /** A motion or rhythm is being made, without the widget having been opened. */
    fun watch() {
        slots = 0
        timeoutMs = 0
        clear()
        contentDescription = null
        invalidate()
    }

    /** The taps so far, or null to start over. */
    fun taps(soFar: TapPattern?) {
        if (message != null) return
        strength.clear()
        rhythm = soFar
        idleSince = SystemClock.uptimeMillis()
        invalidate()
    }

    /** One reading of a movement that goes on. */
    fun motion(s: MotionSample) {
        if (message != null || rhythm != null) return
        idleSince = SystemClock.uptimeMillis()
        if (samples++ % 2 != 0) return
        if (strength.size == STRIP) strength.removeFirst()
        strength.addLast(maxOf(s.acc.length / 6f, s.gyro.length / 2.5f).toInt().coerceIn(0, DotFont.HEIGHT))
        invalidate()
    }

    fun step(entered: Pattern) {
        rhythm = null
        strength.clear()
        this.entered = entered
        idleSince = SystemClock.uptimeMillis()
        contentDescription = entered.spoken
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    /** [preset] runs in [ms] unless the screen is touched. */
    fun ask(preset: Preset, ms: Long) {
        clear()
        timeoutMs = ms
        asking = true
        message = preset.action.label
        icon = DotIcons.of(preset.action)
        contentDescription = "${preset.action.label}. Touch the screen to stop it."
        post { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
        invalidate()
    }

    fun end(ending: Ending, preset: Preset?) {
        asking = false
        message = when (ending) {
            Ending.MATCHED -> preset?.action?.label
            Ending.NO_MATCH -> "No match"
            else -> null
        } ?: return
        failed = ending == Ending.NO_MATCH
        icon = preset?.takeIf { ending == Ending.MATCHED }?.let { DotIcons.of(it.action) }
        contentDescription = message
        post { performHapticFeedback(if (failed) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CONFIRM) }
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize((WIDTH * d).toInt(), widthSpec), (HEIGHT * d).toInt())

    override fun onDraw(canvas: Canvas) {
        val left = PAD * d
        val inner = width - 2 * left
        painter.text(canvas, if (asking) "Touch to stop" else "BLAST", left, PAD * d, 1.6f * d, if (asking) Palette.RED else Palette.GREY)
        painter.dot(canvas, width - left - 4 * d, PAD * d + 5.5f * d, 4 * d, Palette.RED)

        val middle = 66 * d
        val m = message
        val taps = rhythm
        when {
            m != null -> {
                val picture = icon
                val side = if (picture == null) 0f else ICON * d
                picture?.let { painter.icon(canvas, it, left, middle - side / 2, side / DotIcons.SIZE, Palette.WHITE) }
                val start = if (picture == null) 0f else side + 14 * d
                drawMessage(canvas, m, left + start, middle, inner - start)
            }
            taps != null -> painter.taps(canvas, taps, left, middle, minOf(3 * d, inner / columns(taps)), live = true)
            strength.isNotEmpty() -> drawStrength(canvas, left, middle, inner)
            else -> drawSteps(canvas, left, middle, inner)
        }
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

    /** Columns of dots, as high as the movement was strong; the newest is red. */
    private fun drawStrength(canvas: Canvas, left: Float, middle: Float, inner: Float) {
        val pitch = inner / STRIP
        val step = minOf(pitch, 5 * d)
        strength.forEachIndexed { i, high ->
            val color = if (i == strength.size - 1) Palette.RED else Palette.WHITE
            for (j in 0 until high.coerceAtLeast(1)) painter.dot(canvas, left + (i + 0.5f) * pitch, middle + (3 - j) * step, 1.7f * d, color)
        }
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
        val running = (message == null || asking) && timeoutMs > 0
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
        const val STRIP = 36
        const val ICON = 34
    }
}
