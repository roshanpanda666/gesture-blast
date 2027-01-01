package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import dev.gestureblast.ui.WidgetView
import dev.gestureblast.ui.dp

/** The widget over other apps. It takes no focus, and touches outside it still reach the app below. */
class WidgetWindow(private val service: AccessibilityService, private val onOutside: () -> Unit) {
    private val windows = service.getSystemService(WindowManager::class.java)
    var view: WidgetView? = null
        private set

    @SuppressLint("ClickableViewAccessibility") // There is nothing to click.
    fun show(): WidgetView? {
        hide()
        val v = WidgetView(service)
        v.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE || (v.asking && e.actionMasked == MotionEvent.ACTION_DOWN)) onOutside()
            true
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = service.dp(64)
            title = "Gesture Blast"
        }
        return runCatching { windows.addView(v, params) }
            .onFailure { Log.w("GestureBlast", "could not show the widget", it) }
            .map { v.also { view = it } }
            .getOrNull()
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { windows.removeViewImmediate(v) }
    }
}
