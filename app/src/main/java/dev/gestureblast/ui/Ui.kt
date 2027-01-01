package dev.gestureblast.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

object Palette {
    const val WHITE = Color.WHITE
    const val GREY = 0xFF9A9A9A.toInt()
    const val DIM = 0xFF333333.toInt()
    const val CARD = 0xFF141414.toInt()
    /** The one accent. */
    const val RED = 0xFFE5231B.toInt()
}

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).roundToInt()

fun box(c: Context, fill: Int, radiusDp: Number, stroke: Int? = null) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = c.dp(radiusDp).toFloat()
    stroke?.let { setStroke(c.dp(1), it) }
}

fun text(c: Context, s: CharSequence, sizeSp: Float = 15f, color: Int = Palette.WHITE) = TextView(c).apply {
    text = s
    textSize = sizeSp
    setTextColor(color)
    setLineSpacing(0f, 1.15f)
}

/** @param strong filled white, for the main thing to do on a screen */
fun button(c: Context, label: String, strong: Boolean = false, onClick: () -> Unit) = TextView(c).apply {
    text = label
    textSize = 14f
    typeface = Typeface.MONOSPACE
    gravity = Gravity.CENTER
    minHeight = c.dp(48)
    setPadding(c.dp(18), c.dp(10), c.dp(18), c.dp(10))
    setTextColor(if (strong) Color.BLACK else Palette.WHITE)
    val shape = box(c, if (strong) Palette.WHITE else Color.BLACK, 24, if (strong) null else Palette.GREY)
    background = RippleDrawable(ColorStateList.valueOf(Palette.GREY), shape, null)
    accessibilityDelegate = ButtonRole
    setOnClickListener { onClick() }
}

private object ButtonRole : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = android.widget.Button::class.java.name
    }
}

fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

fun row(c: Context) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }

fun card(c: Context) = column(c).apply {
    background = box(c, Palette.CARD, 18)
    setPadding(c.dp(16), c.dp(16), c.dp(16), c.dp(16))
}

/** Adds [v] below the others, [topDp] under the last one. */
fun LinearLayout.stack(v: View, topDp: Number = 12, width: Int = MATCH_PARENT) {
    addView(v, LinearLayout.LayoutParams(width, WRAP_CONTENT).apply { topMargin = context.dp(topDp) })
}

/** Adds [v] to a row, taking the free width if [weight] is set. */
fun LinearLayout.beside(v: View, weight: Float = 0f, startDp: Number = 0) {
    addView(v, LinearLayout.LayoutParams(if (weight > 0) 0 else WRAP_CONTENT, WRAP_CONTENT, weight)
        .apply { marginStart = context.dp(startDp) })
}

/** A black scrolling page with a dot-matrix title. [build] runs again on [refresh]. */
abstract class PageActivity(private val title: String) : Activity() {
    private lateinit var page: LinearLayout

    abstract fun build(page: LinearLayout)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = column(this).apply { setPadding(dp(20), dp(20), dp(20), dp(32)) }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(page)
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                insets
            }
        }
        setContentView(scroll)
    }

    protected fun refresh() {
        page.removeAllViews()
        page.addView(DotTextView(this, title, 3f).apply { isAccessibilityHeading = true },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        build(page)
    }
}
