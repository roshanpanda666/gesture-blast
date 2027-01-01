package dev.gestureblast.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import dev.gestureblast.ui.MiniWidgetView
import dev.gestureblast.ui.WidgetView
import dev.gestureblast.ui.dp

/**
 * The widget over other apps, next to the front camera. It takes no focus, and touches outside it
 * still reach the app below. A touch anywhere closes it, or stops the action it asks about.
 */
class WidgetWindow(private val service: AccessibilityService, private val onTouch: () -> Unit) {
    private val windows = service.getSystemService(WindowManager::class.java)
    var view: WidgetView? = null
        private set

    // There is nothing to click, and the camera stays where it is in right-to-left languages.
    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    fun show(): WidgetView? {
        hide()
        val place = place()
        val v = MiniWidgetView(service, place.align)
        v.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE || e.actionMasked == MotionEvent.ACTION_DOWN) onTouch()
            true
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = place.x
            y = place.y
            // Into the status bar and beside the camera.
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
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

    private class Place(val x: Int, val y: Int, val align: Float)

    /**
     * Left of the camera if that is at the top of the screen: on the Nothing Phone (2a), Android keeps
     * that spot free of icons. Below the camera if the screen is turned, as the camera is at a side then.
     */
    private fun place(): Place {
        val w = service.dp(MiniWidgetView.WIDTH)
        val h = service.dp(MiniWidgetView.HEIGHT)
        val gap = service.dp(3)
        val screen = windows.maximumWindowMetrics.bounds
        val camera = camera()
        return when {
            camera == null || camera.width() > screen.width() / 3 || camera.top > screen.height() / 2 ->
                Place((screen.width() - w) / 2, service.dp(6), 0.5f)
            camera.centerX() < w || camera.centerX() > screen.width() - w ->
                Place(camera.centerX() - w / 2, camera.bottom + gap, 0.5f)
            else -> Place(camera.left - gap - w, camera.centerY() - h / 2, 1f)
        }
    }

    /** Where the front camera is on the screen as it is turned now. */
    private fun camera(): Rect? {
        val cutout = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.cutout ?: return null
        // The path is the camera itself. The rectangles are what apps should keep clear, which can be beside it.
        val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) cutout.cutoutPath else null
        if (path != null && !path.isEmpty) {
            val exact = RectF()
            @Suppress("DEPRECATION") // The argument is ignored now, but the call without it is newer than Android 12.
            path.computeBounds(exact, true)
            return Rect().also(exact::roundOut)
        }
        return cutout.boundingRects.firstOrNull { !it.isEmpty }
    }
}
