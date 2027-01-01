package dev.gestureblast.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.content.res.ColorStateList
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import dev.gestureblast.core.DotIcons
import kotlin.math.abs
import kotlin.math.hypot

/** One of the [DotIcons]. */
class IconView(context: Context, private val icon: List<String>, private val pitchDp: Float, private val color: Int = Palette.WHITE) : View(context) {
    private val painter = DotPainter()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val side = context.dp(pitchDp * DotIcons.SIZE)
        setMeasuredDimension(side + paddingLeft + paddingRight, side + paddingTop + paddingBottom)
    }

    override fun onDraw(canvas: Canvas) {
        val pitch = (width - paddingLeft - paddingRight).toFloat() / DotIcons.SIZE
        painter.icon(canvas, icon, paddingLeft.toFloat(), paddingTop.toFloat(), pitch, color)
    }
}

/** An icon in a round spot, as at the start of a row. */
fun spot(c: Context, icon: List<String>, on: Boolean = true) = IconView(c, icon, 2f, if (on) Palette.WHITE else Palette.GREY).apply {
    background = box(c, Palette.DIM, 30)
    val p = c.dp(11)
    setPadding(p, p, p, p)
    alpha = if (on) 1f else 0.5f
}

/** An icon to press, for the top of a page. */
fun iconButton(c: Context, icon: List<String>, label: String, onClick: () -> Unit) = IconView(c, icon, 1.9f).apply {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    contentDescription = label
    background = RippleDrawable(ColorStateList.valueOf(Palette.GREY), box(c, Palette.CARD, 30), null)
    val p = c.dp(14)
    setPadding(p, p, p, p)
    accessibilityDelegate = ButtonRole
    setOnClickListener { onClick() }
}

/** A switch in black and white. */
fun toggle(c: Context, on: Boolean, label: String, onChange: (Boolean) -> Unit) = Switch(c).apply {
    fun states(checked: Drawable, other: Drawable) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_checked), checked)
        addState(intArrayOf(), other)
    }
    // A layer inset and not an InsetDrawable: a Switch would shrink its track by that one's insets.
    fun knob(color: Int) = LayerDrawable(arrayOf(box(c, color, 10).apply { setSize(c.dp(20), c.dp(20)) })).apply {
        val gap = c.dp(4)
        setLayerInset(0, gap, gap, gap, gap)
    }
    fun track(fill: Int, edge: Int) = box(c, fill, 14, edge).apply { setSize(c.dp(48), c.dp(28)) }
    trackDrawable = states(track(Palette.WHITE, Palette.WHITE), track(Color.BLACK, Palette.GREY))
    thumbDrawable = states(knob(Color.BLACK), knob(Palette.GREY))
    thumbTintList = null
    trackTintList = null
    background = null
    switchMinWidth = c.dp(48)
    minHeight = c.dp(48)
    isChecked = on
    contentDescription = label
    setOnCheckedChangeListener { _, now -> onChange(now) }
}

/** A square to choose: an icon over a name. The chosen one is white. */
fun tile(c: Context, icon: List<String>, name: String, chosen: Boolean, onClick: () -> Unit): View = object : LinearLayout(c) {
    override fun getAccessibilityClassName(): CharSequence = RadioButton::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = chosen
    }
}.apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER
    minimumHeight = c.dp(100)
    setPadding(c.dp(6), c.dp(14), c.dp(6), c.dp(12))
    background = RippleDrawable(ColorStateList.valueOf(Palette.GREY), box(c, if (chosen) Palette.WHITE else Palette.CARD, 20), null)
    addView(IconView(c, icon, 2.9f, if (chosen) Color.BLACK else Palette.WHITE))
    addView(text(c, name, 13f, if (chosen) Color.BLACK else Palette.GREY).apply {
        gravity = Gravity.CENTER
        setPadding(0, c.dp(10), 0, 0)
        maxLines = 2
    })
    contentDescription = name
    setOnClickListener { onClick() }
}

/** Puts [tiles] in rows of [columns], all of one width. */
fun LinearLayout.grid(tiles: List<View>, columns: Int = 3, topDp: Number = 12) {
    tiles.chunked(columns).forEachIndexed { r, line ->
        val row = LinearLayout(context)
        for (i in 0 until columns) {
            val v = line.getOrNull(i) ?: View(context)
            row.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = if (i == 0) 0 else context.dp(8)
            })
        }
        stack(row, if (r == 0) topDp else 8)
    }
}

/** A few choices in one pill, of which one is on. */
fun segments(c: Context, names: List<String>, chosen: Int, onChoose: (Int) -> Unit) = LinearLayout(c).apply {
    background = box(c, Palette.DIM, 24)
    setPadding(c.dp(4), c.dp(4), c.dp(4), c.dp(4))
    names.forEachIndexed { i, name ->
        beside(TextView(c).apply {
            text = name
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = c.dp(44)
            setTextColor(if (i == chosen) Color.BLACK else Palette.WHITE)
            background = RippleDrawable(ColorStateList.valueOf(Palette.GREY), box(c, if (i == chosen) Palette.WHITE else Color.TRANSPARENT, 22), box(c, Color.WHITE, 22))
            isSelected = i == chosen
            accessibilityDelegate = ButtonRole
            setOnClickListener { onChoose(i) }
        }, 1f)
    }
}

/** A small rounded note, such as "Any time". */
fun chip(c: Context, s: String, color: Int = Palette.GREY) = text(c, s, 11.5f, color).apply {
    background = box(c, Color.TRANSPARENT, 10, Palette.DIM)
    setPadding(c.dp(8), c.dp(2), c.dp(8), c.dp(2))
}

/** A field of dim dots with a slow wave going out from the middle, and an icon in the middle if there is one. */
class DotField(context: Context, private val heightDp: Int, private val icon: List<String>? = null) : View(context) {
    private val painter = DotPainter()
    private val d = resources.displayMetrics.density

    /** Whether the wave runs; it stands still if the user turned animations off. */
    var lively = true
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthSpec), (heightDp * d).toInt())

    override fun onDraw(canvas: Canvas) {
        val pitch = 9 * d
        val columns = (width / pitch).toInt()
        val rows = (height / pitch).toInt()
        val left = (width - (columns - 1) * pitch) / 2
        val top = (height - (rows - 1) * pitch) / 2
        val cx = width / 2f
        val cy = height / 2f
        val iconPitch = 5.2f * d
        val clear = if (icon == null) 0f else iconPitch * DotIcons.SIZE * 0.68f
        val moving = lively && ValueAnimator.areAnimatorsEnabled()
        val wave = if (moving) SystemClock.uptimeMillis() % WAVE_MS / WAVE_MS.toFloat() * (width * 0.75f) else -1000f
        for (j in 0 until rows) for (i in 0 until columns) {
            val x = left + i * pitch
            val y = top + j * pitch
            val far = hypot(x - cx, y - cy)
            if (far < clear) continue
            val near = (1 - abs(far - wave) / (26 * d)).coerceIn(0f, 1f)
            val v = (0x24 + near * 0x70).toInt()
            painter.dot(canvas, x, y, (1.3f + 0.9f * near) * d, Color.rgb(v, v, v))
        }
        if (icon != null) {
            val side = iconPitch * DotIcons.SIZE
            painter.icon(canvas, icon, cx - side / 2, cy - side / 2, iconPitch, Palette.WHITE)
        }
        if (moving) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val WAVE_MS = 3600L
        const val FRAME_MS = 33L
    }
}
