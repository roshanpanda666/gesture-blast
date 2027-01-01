package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Notices that a finger came down on the screen, because typing shakes the phone just like tapping
 * its back does. It is one invisible pixel. Android tells it only that there was a touch, not where,
 * and the touch goes to the app below as always.
 */
class TouchGuard(private val service: AccessibilityService, private val onTouch: () -> Unit) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var view: View? = null

    @SuppressLint("ClickableViewAccessibility") // Nothing to click.
    fun show() {
        if (view != null) return
        val v = View(service).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) onTouch()
                false
            }
        }
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSPARENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "Gesture Blast touch guard"
        }
        runCatching { windows.addView(v, params) }.onSuccess { view = v }
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { windows.removeViewImmediate(v) }
    }
}
