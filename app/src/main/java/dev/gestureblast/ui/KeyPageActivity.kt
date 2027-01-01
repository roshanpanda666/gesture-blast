package dev.gestureblast.ui

import android.view.KeyEvent
import dev.gestureblast.service.KeyTap
import dev.gestureblast.service.VolumeEvent
import dev.gestureblast.service.toVolumeEvent
import dev.gestureblast.service.volumeKey

/** A page that uses the volume keys itself: from the service if it is on, otherwise from Android. */
abstract class KeyPageActivity(title: String) : PageActivity(title) {
    private val listener: (VolumeEvent) -> Unit = ::onVolume

    abstract fun onVolume(e: VolumeEvent)

    override fun onResume() {
        super.onResume()
        KeyTap.listener = listener
    }

    override fun onPause() {
        // Another page may already have taken over.
        if (KeyTap.listener === listener) KeyTap.listener = null
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.volumeKey == null) return super.dispatchKeyEvent(event)
        event.toVolumeEvent()?.let(::onVolume)
        return true
    }
}
